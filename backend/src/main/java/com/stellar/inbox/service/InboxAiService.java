package com.stellar.inbox.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.ai.service.AiAgentLoopService;
import com.stellar.ai.tool.WebPageFetchTool;
import com.stellar.ai.vo.ToolResult;
import com.stellar.inbox.entity.InboxNote;
import com.stellar.inbox.mapper.InboxNoteMapper;
import com.stellar.infra.ExternalCallLogger;
import com.stellar.memos.service.MemosTagCodec;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 收集箱异步 AI 整理（独立 bean，避免 {@code @Async} 自调用失效）。
 * <p>丢入后经 agent 循环整理：双工具（fetch_url 抓网页 + submit_inbox_note 结构化提交），
 * 模型不支持 tools 自动降级纯文本；走既有 {@code sys_ai_usage} 计费。
 * 三级兜底：捕获 submit arguments → Jackson 反序列化结构化字段；
 * 未捕获但有最终文本 → 整体作整理正文（标题/目的/标签留空，站长手工补）；
 * 两者皆空 → 状态置失败可手动重试。任意失败不阻塞收集箱主流程。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InboxAiService {

    /** LLM 提交整理结果的 function tool 名 */
    private static final String SUBMIT_TOOL_NAME = "submit_inbox_note";

    /** 标签数量上限（与 MemosTagCodec.parseTagsFromText 同口径） */
    private static final int MAX_TAGS = 8;

    /** 整理 system 提示词：先抓链接内容，完成整理后必须调 submit_inbox_note 提交结构化结果 */
    private static final String ORGANIZE_SYSTEM_PROMPT =
            "你是收集箱笔记整理助手。若待整理内容中包含网页链接（URL）且需要了解链接的具体内容，"
                    + "先调用 fetch_url 工具获取网页内容再整理；无法获取的链接基于已有信息整理。"
                    + "完成整理后，必须调用 " + SUBMIT_TOOL_NAME + " 工具提交结构化结果。";

    private final InboxNoteMapper inboxNoteMapper;
    private final AiAgentLoopService agentLoopService;
    private final WebPageFetchTool webPageFetchTool;
    private final ExternalCallLogger externalCallLogger;
    private final ObjectMapper objectMapper;

    /** 结构化整理结果（submit_inbox_note 参数） */
    public record Organized(String title, String intent, List<String> tags, String content) {
    }

    /**
     * 异步整理单条收集箱笔记：agent 循环（可多轮 fetch_url）→ 捕获 submit 结果 → 三级兜底落库。
     * <p>subjectType/subjectId 由调用方在主线程解析后传入，保证异步任务 token 用量归属真实操作人。
     */
    @Async("aiTaskExecutor")
    public void organizeAsync(Long id, String subjectType, String subjectId) {
        InboxNote note = inboxNoteMapper.selectById(id);
        if (note == null) {
            return;
        }
        try {
            doOrganize(note, subjectType, subjectId);
        } catch (Exception e) {
            log.warn("[收集箱] AI 整理失败（状态已置失败可手动重试）id={}: {}", id, e.getMessage(), e);
            markFailed(id, "AI 整理失败: " + truncate(e.getMessage()));
        }
    }

    private void doOrganize(InboxNote note, String subjectType, String subjectId) {
        String contentType = InboxService.deriveContentType(note.getRawContent());
        List<Map<String, String>> messages = List.of(
                Map.of("role", "system", "content", ORGANIZE_SYSTEM_PROMPT),
                Map.of("role", "user", "content", buildOrganizePrompt(contentType, note.getRawContent())));

        // submit 捕获：LLM 调 submit_inbox_note 时记录 arguments，返回告知可结束；其余工具交 fetch_url
        String[] captured = {null};
        AiAgentLoopService.AgentToolExecutor executor = toolCall -> {
            String name = toolCall.path("function").path("name").asText("");
            if (SUBMIT_TOOL_NAME.equals(name)) {
                captured[0] = toolCall.path("function").path("arguments").asText("");
                return new ToolResult(toolCall.path("id").asText(""),
                        "整理结果已记录，任务完成，请直接给出简短结束语。", null, null);
            }
            return webPageFetchTool.execute(toolCall);
        };

        long start = System.currentTimeMillis();
        String finalText = agentLoopService.runWithDegrade(messages,
                List.of(webPageFetchTool.definition(), submitToolDefinition()),
                executor, note.getModelId(), subjectType, subjectId);
        externalCallLogger.success("收集箱AI整理", "inbox:" + note.getId(),
                "contentType=" + contentType + ", rawLen=" + note.getRawContent().length()
                        + ", captured=" + (captured[0] != null),
                System.currentTimeMillis() - start);

        applyResult(note.getId(), captured[0], finalText);
    }

    /** 三级兜底落库：捕获 arguments → 最终文本 → 失败。 */
    private void applyResult(Long id, String capturedArgs, String finalText) {
        InboxNote note = inboxNoteMapper.selectById(id);
        if (note == null) {
            return;
        }
        // 兜底 1：结构化 submit 结果
        if (StringUtils.hasText(capturedArgs)) {
            try {
                Organized organized = objectMapper.readValue(capturedArgs, Organized.class);
                note.setTitle(truncateTo(organized.title(), 200));
                note.setIntent(truncateTo(organized.intent(), 500));
                List<String> tags = organized.tags() == null ? List.of()
                        : organized.tags().stream().map(MemosTagCodec::sanitizeTag)
                                .filter(StringUtils::hasText).distinct().limit(MAX_TAGS).toList();
                note.setTags(MemosTagCodec.joinTags(tags));
                if (StringUtils.hasText(organized.content())) {
                    note.setOrganizedContent(organized.content());
                    note.setStatus(InboxNote.STATUS_REVIEW);
                    note.setErrorMsg(null);
                    note.setUpdateTime(LocalDateTime.now());
                    inboxNoteMapper.updateById(note);
                    log.info("[收集箱] AI 整理完成(结构化) id={} title={} tags={}", id, note.getTitle(), note.getTags());
                    return;
                }
                // content 为空但其余字段有效：保留字段，正文走兜底 2
                if (StringUtils.hasText(finalText)) {
                    note.setOrganizedContent(finalText);
                }
                note.setStatus(StringUtils.hasText(note.getOrganizedContent())
                        ? InboxNote.STATUS_REVIEW : InboxNote.STATUS_FAILED);
                if (note.getStatus() == InboxNote.STATUS_FAILED) {
                    note.setErrorMsg("AI 整理结果为空");
                } else {
                    note.setErrorMsg(null);
                }
                note.setUpdateTime(LocalDateTime.now());
                inboxNoteMapper.updateById(note);
                return;
            } catch (Exception e) {
                log.warn("[收集箱] submit 结果 JSON 解析失败 id={}，降级用最终文本: {}", id, e.getMessage());
                // 落入兜底 2
            }
        }
        // 兜底 2：最终文本整体作整理正文（标题/目的/标签留空，站长审核时手工补）
        if (StringUtils.hasText(finalText)) {
            note.setOrganizedContent(finalText);
            note.setStatus(InboxNote.STATUS_REVIEW);
            note.setErrorMsg(null);
            note.setUpdateTime(LocalDateTime.now());
            inboxNoteMapper.updateById(note);
            log.info("[收集箱] AI 整理完成(纯文本兜底) id={} len={}", id, finalText.length());
            return;
        }
        // 兜底 3：无任何产出
        markFailed(id, "AI 整理结果为空");
    }

    /** 状态置失败（可手动重试），防御式落库（落库异常仅告警）。 */
    private void markFailed(Long id, String errorMsg) {
        try {
            InboxNote note = inboxNoteMapper.selectById(id);
            if (note != null) {
                note.setStatus(InboxNote.STATUS_FAILED);
                note.setErrorMsg(truncate(errorMsg));
                note.setUpdateTime(LocalDateTime.now());
                inboxNoteMapper.updateById(note);
            }
        } catch (Exception ignore) {
            // 落库失败不再处理，仅告警
            log.warn("[收集箱] 失败状态落库异常 id={}", id);
        }
    }

    private String buildOrganizePrompt(String contentType, String rawContent) {
        return "请整理以下收集箱内容。\n"
                + "内容类型：" + contentType + "（后端预判，供参考）\n"
                + "原始内容：\n" + rawContent + "\n\n"
                + "要求：整理成一篇可长期保存的结构化笔记。先判断这条笔记的目的（我为什么会存它、"
                + "之后想拿它做什么），如内容含链接且需要了解详情，先调用 fetch_url 抓取；"
                + "最后调用 " + SUBMIT_TOOL_NAME + " 提交结果（标题/目的/标签/整理正文）。";
    }

    /** submit_inbox_note 工具定义：OpenAI 兼容 JSON Schema，参数即结构化整理结果。 */
    private Map<String, Object> submitToolDefinition() {
        return Map.of(
                "type", "function",
                "function", Map.of(
                        "name", SUBMIT_TOOL_NAME,
                        "description", "提交收集箱笔记的结构化整理结果，整理完成后必须调用本工具。",
                        "parameters", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "title", Map.of("type", "string",
                                                "description", "笔记标题，50字以内"),
                                        "intent", Map.of("type", "string",
                                                "description", "这条笔记的目的/用途：为什么会存它、之后想拿它做什么，一句话100字以内"),
                                        "tags", Map.of("type", "array",
                                                "description", "2-5个标签，中文优先，不带#前缀",
                                                "items", Map.of("type", "string")),
                                        "content", Map.of("type", "string",
                                                "description", "整理后的笔记正文，Markdown：以一级标题开头，先一段目的说明，再分小节提炼要点；链接类内容附来源摘要。可直接作为最终笔记发布")
                                ),
                                "required", List.of("title", "intent", "tags", "content")
                        )
                )
        );
    }

    private static String truncate(String msg) {
        if (msg == null) {
            return null;
        }
        return msg.length() > 1000 ? msg.substring(0, 1000) : msg;
    }

    private static String truncateTo(String v, int max) {
        if (v == null) {
            return null;
        }
        v = v.trim();
        return v.length() > max ? v.substring(0, max) : v;
    }
}
