package com.stellar.bookmark.service;

import com.stellar.ai.service.AiAgentLoopService;
import com.stellar.ai.tool.WebPageFetchTool;
import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.infra.ExternalCallLogger;
import com.stellar.infra.SafeUrlValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 书签异步后置任务（独立 bean，避免 {@code @Async} 自调用失效）。
 * <p>新增后自动「健康检测 + AI 简介生成」，状态实时落库供管理页轮询展示；
 * AI 简介走 {@link AiAgentLoopService} + {@link WebPageFetchTool}（与备忘打标同管线），
 * 走既有 {@code sys_ai_usage} 计费；任意一步失败仅状态置失败，不阻塞书签主流程。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookmarkAiService {

    private final BookmarkMapper bookmarkMapper;
    private final LinkCheckService linkCheckService;
    private final AiAgentLoopService agentLoopService;
    private final WebPageFetchTool webPageFetchTool;
    private final ExternalCallLogger externalCallLogger;

    /** AI 简介 system 提示词：要求 20-60 字中文简介 */
    private static final String SUMMARY_SYSTEM_PROMPT =
            "若链接指向的网页内容影响简介判断，先调用 fetch_url 工具获取网页内容再生成简介；"
                    + "无法获取的链接基于已有信息生成。";

    /** 抓取标题超时（毫秒） */
    private static final int FETCH_TIMEOUT_MS = 10_000;
    /** 抓取标题响应体上限 2MB */
    private static final int FETCH_MAX_BODY = 2 * 1024 * 1024;

    /** 新增后置任务：健康检测必做；AI 简介按 skipAiSummary 跳过（均异步）。 */
    @Async("aiTaskExecutor")
    public void postCreateAsync(Long id, String url, boolean skipAiSummary,
                                String subjectType, String subjectId) {
        doCheck(id, url);
        if (!skipAiSummary) {
            doSummary(id, url, subjectType, subjectId);
        }
    }

    /** 批量新增后置任务：逐条抓标题（空则补）+ 健康检测 + AI 简介。单线程串行，避免并发外部请求打满池。 */
    @Async("aiTaskExecutor")
    public void postCreateBatchAsync(List<Long> ids, boolean skipAiSummary,
                                     String subjectType, String subjectId) {
        for (Long id : ids) {
            Bookmark bookmark = bookmarkMapper.selectById(id);
            if (bookmark == null) {
                continue;
            }
            if (!StringUtils.hasText(bookmark.getTitle())) {
                try {
                    bookmark.setTitle(fetchTitle(bookmark.getUrl()));
                    bookmark.setUpdateTime(LocalDateTime.now());
                    bookmarkMapper.updateById(bookmark);
                } catch (Exception e) {
                    log.warn("[书签] 批量新增抓标题失败 id={} url={}: {}", id, bookmark.getUrl(), e.getMessage());
                }
            }
            doCheck(id, bookmark.getUrl());
            if (!skipAiSummary) {
                doSummary(id, bookmark.getUrl(), subjectType, subjectId);
            }
        }
        log.info("[书签] 批量新增后置任务完成 count={} skipAiSummary={}", ids.size(), skipAiSummary);
    }

    /** URL 变更后的异步复检（仅健康检测，编辑保存不阻塞）。 */
    @Async("aiTaskExecutor")
    public void checkStatusAsync(Long id, String url) {
        doCheck(id, url);
    }

    /** 链接健康检测：结果 + 检测状态落库。 */
    private void doCheck(Long id, String url) {
        try {
            Bookmark bookmark = bookmarkMapper.selectById(id);
            if (bookmark == null) {
                return;
            }
            boolean valid = linkCheckService.check(url);
            bookmark.setIsValid(valid ? 1 : 0);
            bookmark.setCheckStatus(2);
            bookmark.setValidCheckedAt(LocalDateTime.now());
            bookmark.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.updateById(bookmark);
            log.info("[书签] 健康检测完成 id={} url={} valid={}", id, url, valid);
        } catch (Exception e) {
            log.warn("[书签] 健康检测失败 id={} url={}: {}", id, url, e.getMessage(), e);
            // 回退为"未检测"，避免永久停留在检测中导致前端无限轮询
            Bookmark fallback = bookmarkMapper.selectById(id);
            if (fallback != null) {
                fallback.setCheckStatus(0);
                fallback.setUpdateTime(LocalDateTime.now());
                bookmarkMapper.updateById(fallback);
            }
        }
    }

    /** AI 简介生成：结果 + 生成状态落库（3=失败可手动重试）。 */
    private void doSummary(Long id, String url, String subjectType, String subjectId) {
        try {
            String summary = generateSummary(url, subjectType, subjectId);
            Bookmark bookmark = bookmarkMapper.selectById(id);
            if (bookmark == null) {
                return;
            }
            if (!StringUtils.hasText(summary)) {
                bookmark.setSummaryStatus(3);
                bookmark.setUpdateTime(LocalDateTime.now());
                bookmarkMapper.updateById(bookmark);
                log.warn("[书签] AI 简介为空 id={} url={}", id, url);
                return;
            }
            bookmark.setSummary(summary);
            bookmark.setSummaryStatus(2);
            bookmark.setUpdateTime(LocalDateTime.now());
            bookmarkMapper.updateById(bookmark);
            log.info("[书签] AI 简介生成完成 id={} len={}", id, summary.length());
        } catch (Exception e) {
            try {
                Bookmark bookmark = bookmarkMapper.selectById(id);
                if (bookmark != null) {
                    bookmark.setSummaryStatus(3);
                    bookmark.setUpdateTime(LocalDateTime.now());
                    bookmarkMapper.updateById(bookmark);
                }
            } catch (Exception ignore) {
                // 落库失败不再处理，仅告警
            }
            log.warn("[书签] AI 简介生成失败（状态已置失败可手动重试）id={} url={}: {}", id, url, e.getMessage(), e);
        }
    }

    /** 生成单条 AI 简介（同步，供批量/手动刷新用，自动按当前上下文解析主体）。 */
    public String generateSummary(String url) {
        return generateSummary(url, null, null);
    }

    /**
     * 生成单条 AI 简介（异步线程版）：subjectType/subjectId 由调用方在主线程解析后传入，
     * 保证异步任务的 token 用量归属到真实操作人（见 docs/guide/gotchas.md「异步线程无 web 上下文」）；
     * 传 null 则在 chat 层降级为 ip:unknown。
     */
    public String generateSummary(String url, String subjectType, String subjectId) {
        List<Map<String, String>> messages = List.of(
                Map.of("role", "system", "content", SUMMARY_SYSTEM_PROMPT),
                Map.of("role", "user", "content", buildSummaryPrompt(url)));
        long start = System.currentTimeMillis();
        String result = agentLoopService.runWithDegrade(messages,
                List.of(webPageFetchTool.definition()), webPageFetchTool::execute, null,
                subjectType, subjectId);
        externalCallLogger.success("书签AI简介", url, "url=" + url + ", resultLen=" + result.length(),
                System.currentTimeMillis() - start);
        return result == null ? null : result.trim();
    }

    private String buildSummaryPrompt(String url) {
        return "请为以下网址生成一段 20-60 字的中文简介，概括网站内容与用途。\n"
                + "要求：\n- 只输出简介本身，不要编号、引号或多余文字\n"
                + "- 简洁准确，突出网站核心价值\n\n网址：\n" + url;
    }

    /** 抓取网页标题（jsoup + SafeUrlValidator 防 SSRF，失败抛异常由调用方处理）。 */
    private String fetchTitle(String url) throws Exception {
        URI uri = SafeUrlValidator.validatePublicHttpUrl(url, "书签抓取");
        Document doc = Jsoup.connect(uri.toString())
                .followRedirects(false)
                .timeout(FETCH_TIMEOUT_MS)
                .maxBodySize(FETCH_MAX_BODY)
                .userAgent("Mozilla/5.0 (compatible; StellarBot/1.0; +https://booksy.cf)")
                .execute()
                .parse();
        String title = doc.title() == null ? "" : doc.title().trim();
        return title.isEmpty() ? null : title;
    }
}