package com.stellar.bookmark.service;

import com.stellar.common.BusinessException;
import com.stellar.infra.SafeUrlValidator;
import com.stellar.infra.SharedHttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 链接有效性检测（纯 HTTP，不耗 AI）。
 * <p>独立 bean 供 {@link BookmarkService}（批量/全局检测）与 {@link BookmarkAiService}（新增异步健康检测）复用，
 * 避免自调用导致 {@code @Async} 失效带来的编排复杂度。
 * <p><b>判定策略（宽松）</b>：只要目标站点"有响应"就视为有效，反爬/鉴权/限流/方法不允许一律放行；
 * 仅 404/410（资源已消失）、持续 5xx（服务端故障）与网络不可达才判失效。
 * 手动跟随重定向（每跳重新过 SSRF 校验），避免 301 指向死链却判有效。
 */
@Slf4j
@Service
public class LinkCheckService {

    /** 单次请求超时（毫秒） */
    private static final int CHECK_TIMEOUT_MS = 10_000;

    /** 最大重定向跳数，超出即停止跟随 */
    private static final int MAX_REDIRECTS = 5;

    /** 明确表示资源已消失 */
    private static final int NOT_FOUND = 404;
    private static final int GONE = 410;

    private static final String USER_AGENT = "Mozilla/5.0 (compatible; StellarBot/1.0; +https://booksy.cf)";

    /**
     * 检测链接可达性。
     *
     * @return true 有效 / false 失效
     * @throws BusinessException URL 不合法或命中 SSRF 拦截（交由上层记为"异常"而非"失效"）
     */
    public boolean check(String url) {
        // 入口校验不吞：非法/私网地址属于数据问题，不应被误标为失效
        URI start = SafeUrlValidator.validatePublicHttpUrl(url, "书签检测");
        try {
            return probe(start);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("[书签] 链接检测失败 url={}: {}", url, e.getMessage());
            return false;
        }
    }

    /** HEAD 探活 + 手动跟随重定向；结论不确定时降级 GET 复核。 */
    private boolean probe(URI start) throws Exception {
        URI current = start;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            HttpResponse<Void> resp = sendWithRetry(current, "HEAD");
            int code = resp.statusCode();
            if (code / 100 == 2) {
                return true;
            }
            if (code / 100 == 3) {
                URI next = resolveRedirect(current, resp);
                if (next == null) {
                    // 3xx 无可用 Location：站点仍在响应，宽松放行
                    return true;
                }
                current = next;
                continue;
            }
            // 其余状态码（401/403/405/429/404/410/5xx/其他 4xx）一律 GET 复核后再定
            return recheckWithGet(current);
        }
        // 重定向跳数耗尽：链路全程有响应，宽松放行
        return true;
    }

    /**
     * GET 复核：HEAD 的结论不足以判断存活时使用。
     * 拿到 2xx/3xx、401/403/405/429 及其他 4xx 均视为存活（站点在，只是不让看）；
     * 仅 404/410 与 5xx 判失效。
     */
    private boolean recheckWithGet(URI uri) {
        try {
            int code = sendWithRetry(uri, "GET").statusCode();
            if (code == NOT_FOUND || code == GONE) {
                return false;
            }
            if (code / 100 == 5) {
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("[书签] GET 复核失败 uri={}: {}", uri, e.getMessage());
            return false;
        }
    }

    /** 解析重定向目标并重新过 SSRF 校验；不可达或不安全返回 null（停止跟随）。 */
    private URI resolveRedirect(URI base, HttpResponse<?> resp) {
        String location = resp.headers().firstValue("Location").orElse("");
        if (location.isBlank()) {
            return null;
        }
        try {
            return SafeUrlValidator.validatePublicHttpUrl(base.resolve(location).toString(), "书签检测跳转");
        } catch (BusinessException e) {
            log.warn("[书签] 重定向目标被拦截 base={} location={} : {}", base, location, e.getMessage());
            return null;
        }
    }

    /** 发送探测请求，网络抖动自动重试 1 次。 */
    private HttpResponse<Void> sendWithRetry(URI uri, String method) throws Exception {
        try {
            return send(uri, method);
        } catch (Exception first) {
            try {
                return send(uri, method);
            } catch (Exception second) {
                throw second;
            }
        }
    }

    private HttpResponse<Void> send(URI uri, String method) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(CHECK_TIMEOUT_MS))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "*/*");
        if ("HEAD".equals(method)) {
            builder.method("HEAD", HttpRequest.BodyPublishers.noBody());
        } else {
            builder.GET();
        }
        return SharedHttpClient.CLIENT.send(builder.build(), HttpResponse.BodyHandlers.discarding());
    }
}
