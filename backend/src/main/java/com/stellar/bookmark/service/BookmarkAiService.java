package com.stellar.bookmark.service;

import com.stellar.ai.service.AiAgentLoopService;
import com.stellar.ai.tool.WebPageFetchTool;
import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.infra.ExternalCallLogger;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 书签 AI 简介生成（独立 bean，避免 {@code @Async} 自调用失效）。
 * <p>复用 {@link AiAgentLoopService} + {@link WebPageFetchTool}（与备忘打标同管线），
 * 走既有 {@code sys_ai_usage} 计费；失败仅 summary 空，不阻塞书签主流程。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookmarkAiService {

    private final BookmarkMapper bookmarkMapper;
    private final AiAgentLoopService agentLoopService;
    private final WebPageFetchTool webPageFetchTool;
    private final ExternalCallLogger externalCallLogger;

    /** AI 简介 system 提示词：要求 20-60 字中文简介 */
    private static final String SUMMARY_SYSTEM_PROMPT =
            "若链接指向的网页内容影响简介判断，先调用 fetch_url 工具获取网页内容再生成简介；"
                    + "无法获取的链接基于已有信息生成。";

    /** 生成单条 AI 简介（同步，供批量/手动刷新用）。 */
    public String generateSummary(String url) {
        List<Map<String, String>> messages = List.of(
                Map.of("role", "system", "content", SUMMARY_SYSTEM_PROMPT),
                Map.of("role", "user", "content", buildSummaryPrompt(url)));
        long start = System.currentTimeMillis();
        String result = agentLoopService.runWithDegrade(messages,
                List.of(webPageFetchTool.definition()), webPageFetchTool::execute, null);
        externalCallLogger.success("书签AI简介", url, "url=" + url + ", resultLen=" + result.length(),
                System.currentTimeMillis() - start);
        return result == null ? null : result.trim();
    }

    /** 新增后异步生成 AI 简介（失败仅 summary 空，不阻塞保存）。 */
    @Async("aiTaskExecutor")
    public void generateSummaryAsync(Long id, String url) {
        try {
            String summary = generateSummary(url);
            if (!StringUtils.hasText(summary)) {
                log.warn("[书签] AI 简介为空 id={} url={}", id, url);
                return;
            }
            Bookmark bookmark = bookmarkMapper.selectById(id);
            if (bookmark == null) {
                return;
            }
            bookmark.setSummary(summary);
            bookmark.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.updateById(bookmark);
            log.info("[书签] AI 简介生成完成 id={} len={}", id, summary.length());
        } catch (Exception e) {
            log.warn("[书签] AI 简介生成失败（summary 空可手动刷新）id={} url={}: {}", id, url, e.getMessage());
        }
    }

    private String buildSummaryPrompt(String url) {
        return "请为以下网址生成一段 20-60 字的中文简介，概括网站内容与用途。\n"
                + "要求：\n- 只输出简介本身，不要编号、引号或多余文字\n"
                + "- 简洁准确，突出网站核心价值\n\n网址：\n" + url;
    }
}