package com.stellar.bookmark.service;

import com.stellar.infra.SafeUrlValidator;
import com.stellar.infra.SharedHttpClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * 链接有效性检测（纯 HTTP，不耗 AI）。
 * <p>独立 bean 供 {@link BookmarkService}（批量/全局检测）与 {@link BookmarkAiService}（新增异步健康检测）复用，
 * 避免自调用导致 {@code @Async} 失效带来的编排复杂度。
 */
@Slf4j
@Service
public class LinkCheckService {

    /** 检测超时（毫秒） */
    private static final int CHECK_TIMEOUT_MS = 10_000;

    /** HEAD→GET 降级：2xx/3xx 正常，其余/超时/DNS 失效。 */
    public boolean check(String url) {
        URI uri = SafeUrlValidator.validatePublicHttpUrl(url, "书签检测");
        HttpClient client = SharedHttpClient.CLIENT;
        try {
            HttpRequest head = HttpRequest.newBuilder(uri)
                    .method("HEAD", HttpRequest.BodyPublishers.noBody())
                    .timeout(Duration.ofMillis(CHECK_TIMEOUT_MS))
                    .header("User-Agent", "Mozilla/5.0 (compatible; StellarBot/1.0; +https://booksy.cf)")
                    .build();
            HttpResponse<Void> resp = client.send(head, HttpResponse.BodyHandlers.discarding());
            if (resp.statusCode() / 100 == 2 || resp.statusCode() / 100 == 3) {
                return true;
            }
            // HEAD 被拒（405 等）降级 GET
            if (resp.statusCode() == 405 || resp.statusCode() == 403) {
                HttpRequest get = HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofMillis(CHECK_TIMEOUT_MS))
                        .header("User-Agent", "Mozilla/5.0 (compatible; StellarBot/1.0; +https://booksy.cf)")
                        .build();
                HttpResponse<Void> getResp = client.send(get, HttpResponse.BodyHandlers.discarding());
                return getResp.statusCode() / 100 == 2 || getResp.statusCode() / 100 == 3;
            }
            return false;
        } catch (Exception e) {
            log.warn("[书签] 链接检测失败 url={}: {}", url, e.getMessage());
            return false;
        }
    }
}