package com.stellar.memos.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.infra.SafeUrlValidator;
import com.stellar.infra.ExternalCallLogger;
import com.stellar.ai.service.AiAgentLoopService;
import com.stellar.ai.tool.WebPageFetchTool;
import com.stellar.infra.SubjectUtils;
import com.stellar.memos.client.MemosApiClient;
import com.stellar.memos.entity.MemosNote;
import com.stellar.memos.mapper.MemosNoteMapper;
import com.stellar.memos.vo.MemosJobResultVO;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Memos 标签职责：AI 打标签（agent 循环 + fetch_url 工具降级）与待写回标签推回远端。
 * <p>从 {@link MemosService} 拆出（巨型类收敛）：打标签/写回自成闭环，
 * 与同步合并/冲突裁决无共享可变状态；配置常量同包共用 {@link MemosService}。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemosTagService {

    /** 默认提示词模板（sys_setting 为空时的兜底；配置页回显同源） */
    static final String DEFAULT_PROMPT =
            "你是笔记标签生成助手。为下面的笔记内容生成 2-5 个简洁准确的中文标签。\n"
                    + "要求：\n- 只输出标签本身，用顿号或逗号分隔，放在一行\n"
                    + "- 不要输出编号、解释或多余文字\n- 标签要精准概括笔记主题\n\n笔记内容：\n{{content}}";

    /**
     * 打标签 system 消息：告知 LLM 有 fetch_url 工具可用。
     * 用户自定义提示词模板（memo_tag_prompt）保持不动，避免破坏既有配置语义。
     */
    private static final String TAG_SYSTEM_PROMPT =
            "若笔记内容包含网页链接且链接内容影响标签判断，先调用 fetch_url 工具获取网页内容再打标签；"
                    + "无法获取的链接直接跳过，基于笔记已有内容打标签。";

    private final MemosNoteMapper memosNoteMapper;
    private final MemosApiClient memosApiClient;
    private final SysSettingService sysSettingService;
    private final AiAgentLoopService agentLoopService;
    private final WebPageFetchTool webPageFetchTool;
    private final ExternalCallLogger externalCallLogger;
    private final MemosTagCodec tagCodec;

    /**
     * 对勾选的笔记用 AI 打标签：新标签与现有标签合并落本地，随后自动写回远端
     * （content 末尾追加 #标签，已含的跳过）。写回失败置 tags_synced=0，可手动重试。
     *
     * @param modelId AI 模型 id（TEXT 类型），空则用后端 TEXT 默认模型
     */
    public MemosJobResultVO aiTag(List<Long> ids, Long modelId) {
        MemosService.CheckConfig cfg = loadConfig();
        String template = StringUtils.hasText(sysSettingService.get(MemosService.KEY_PROMPT, ""))
                ? sysSettingService.get(MemosService.KEY_PROMPT, "")
                : DEFAULT_PROMPT;
        // 当前 aiTag 运行在请求线程，主体可直接解析；预先解析再透传，未来若改为异步也不丢归属
        String subjectType = SubjectUtils.subjectType();
        String subjectId = SubjectUtils.subjectId();

        List<MemosNote> notes = memosNoteMapper.selectBatchIds(ids);
        log.info("[备忘同步] AI 打标签开始 selected={} found={} modelId={} subject={}:{}",
                ids.size(), notes.size(), modelId, subjectType, subjectId);

        MemosJobResultVO result = new MemosJobResultVO();
        result.setProcessed(notes.size());
        for (MemosNote note : notes) {
            if (note.getRemoteDeleted() != null && note.getRemoteDeleted() == 1) {
                result.setSkipped(result.getSkipped() + 1);
                log.debug("[备忘同步] 跳过远端已删笔记 uid={} id={}", note.getUid(), note.getId());
                continue;
            }
            try {
                List<String> newTags = tagWithAi(template, note, cfg, modelId, subjectType, subjectId);
                if (newTags.isEmpty()) {
                    result.setFailed(result.getFailed() + 1);
                    log.warn("[备忘同步] AI 标签为空 uid={} id={}", note.getUid(), note.getId());
                    continue;
                }
                Set<String> merged = MemosTagCodec.splitTags(note.getTags());
                merged.addAll(newTags);
                note.setTags(MemosTagCodec.joinTags(merged));
                note.setTagsSynced(0);
                note.setUpdateTime(LocalDateTime.now());
                memosNoteMapper.updateById(note);
                result.setSuccess(result.getSuccess() + 1);
                log.info("[备忘同步] AI 打标签成功 uid={} tags={}", note.getUid(), note.getTags());
                try {
                    pushTagsForNote(cfg, note);
                    result.setPushSuccess(result.getPushSuccess() + 1);
                } catch (Exception e) {
                    result.setPushFailed(result.getPushFailed() + 1);
                    log.error("[备忘同步] 标签自动写回失败 uid={} id={}: {}",
                            note.getUid(), note.getId(), e.getMessage(), e);
                }
            } catch (Exception e) {
                result.setFailed(result.getFailed() + 1);
                log.error("[备忘同步] AI 打标签失败 uid={} id={}: {}", note.getUid(), note.getId(), e.getMessage(), e);
            }
        }
        log.info("[备忘同步] AI 打标签完成 processed={} success={} skipped={} failed={} pushSuccess={} pushFailed={}",
                result.getProcessed(), result.getSuccess(), result.getSkipped(), result.getFailed(),
                result.getPushSuccess(), result.getPushFailed());
        return result;
    }

    /**
     * 单条笔记 AI 打标签：模板填充 → agent 循环（LLM 可调 fetch_url 抓取笔记内链接
     * 的网页内容后再打标，模型不支持 tools 自动降级纯文本）→ 解析标签列表。
     */
    private List<String> tagWithAi(String template, MemosNote note, MemosService.CheckConfig cfg, Long modelId,
                                    String subjectType, String subjectId) {
        String prompt = template.contains("{{content}}")
                ? template.replace("{{content}}", note.getContent() == null ? "" : note.getContent())
                : template + (template.endsWith("\n") ? "" : "\n") + (note.getContent() == null ? "" : note.getContent());
        String content = note.getContent() == null ? "" : note.getContent();
        List<Map<String, String>> messages = List.of(
                Map.of("role", "system", "content", TAG_SYSTEM_PROMPT),
                Map.of("role", "user", "content", prompt));
        long start = System.currentTimeMillis();
        String llmResult = agentLoopService.runWithDegrade(messages,
                List.of(webPageFetchTool.definition()), webPageFetchTool::execute, modelId,
                subjectType, subjectId);
        externalCallLogger.success("备忘同步AI打标签", cfg.baseUrl(),
                "uid=" + note.getUid() + ", contentLen=" + content.length() + ", modelId=" + modelId,
                System.currentTimeMillis() - start);
        return tagCodec.parseTagsFromText(llmResult);
    }

    /**
     * 把本地待写回（tags_synced=0）且远端存活的标签写回远端（content 末尾追加 #标签）。
     */
    public MemosJobResultVO pushTags() {
        MemosService.CheckConfig cfg = loadConfig();
        List<MemosNote> notes = memosNoteMapper.selectList(new LambdaQueryWrapper<MemosNote>()
                .eq(MemosNote::getRemoteDeleted, 0)
                .eq(MemosNote::getTagsSynced, 0));
        log.info("[备忘同步] 标签写回开始 count={}", notes.size());

        MemosJobResultVO result = new MemosJobResultVO();
        result.setProcessed(notes.size());
        for (MemosNote note : notes) {
            try {
                boolean wroteContent = pushTagsForNote(cfg, note);
                if (wroteContent) {
                    result.setSuccess(result.getSuccess() + 1);
                } else {
                    result.setSkipped(result.getSkipped() + 1);
                }
            } catch (Exception e) {
                result.setFailed(result.getFailed() + 1);
                log.error("[备忘同步] 标签写回失败 uid={} id={}: {}", note.getUid(), note.getId(), e.getMessage(), e);
            }
        }
        log.info("[备忘同步] 标签写回完成 processed={} success={} skipped={} failed={}",
                result.getProcessed(), result.getSuccess(), result.getSkipped(), result.getFailed());
        return result;
    }

    /**
     * 单条标签写回远端：content 已含全部 #标签 → 置已同步返回 false；否则在 content 末尾
     * 追加缺失标签并调 UpdateMemo，成功返回 true。失败抛异常（由调用方统计并保留待写回）。
     */
    private boolean pushTagsForNote(MemosService.CheckConfig cfg, MemosNote note) {
        List<String> tags = MemosTagCodec.splitTags(note.getTags()).stream().toList();
        // 已在 content 中的 #标签不重复追加
        Set<String> presentInContent = MemosTagCodec.collectTagsInContent(note.getContent());
        List<String> toPush = tags.stream().filter(t -> !presentInContent.contains(t)).toList();
        if (toPush.isEmpty()) {
            // 无新增内容标签：远端已含，视为已同步
            note.setTagsSynced(1);
            note.setUpdateTime(LocalDateTime.now());
            memosNoteMapper.updateById(note);
            return false;
        }
        String newContent = MemosTagCodec.buildContentWithTags(note.getContent(), toPush);
        memosApiClient.updateContent(cfg.baseUrl(), cfg.token(), note.getUid(), newContent);
        note.setTagsSynced(1);
        note.setUpdateTime(LocalDateTime.now());
        memosNoteMapper.updateById(note);
        log.info("[备忘同步] 标签写回成功 uid={} tags={}", note.getUid(), toPush);
        return true;
    }

    /** 读取配置并校验：域名与 Token 必须已配置，域名经安全校验（与 MemosService 同口径）。 */
    private MemosService.CheckConfig loadConfig() {
        String baseUrl = sysSettingService.get(MemosService.KEY_BASE_URL, "");
        String token = sysSettingService.get(MemosService.KEY_TOKEN, "");
        if (!StringUtils.hasText(baseUrl) || !StringUtils.hasText(token)) {
            throw new BusinessException("请先在「备忘同步」页配置 Memos 域名与 Token");
        }
        String normalized = SafeUrlValidator.normalizePublicBaseUrl(baseUrl, "Memos 域名");
        return new MemosService.CheckConfig(normalized, token.trim());
    }
}
