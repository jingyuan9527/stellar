package com.stellar.infra;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.common.BusinessException;
import com.stellar.infra.SafeUrlValidator;
import com.stellar.infra.SharedHttpClient;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * AI 上游 HTTP 薄封装：收口 ai/tts 模块对 OpenAI 兼容端点的"构建请求 → 发送"样板
 * （与 memos 模块 {@code MemosApiClient} 同层级，封装粒度对齐）。
 * <p>出站客户端统一走 {@link SharedHttpClient}；状态码裁决与错误文案留在调用方——
 * 各上游有定制转译（如图片/视频的 friendlyError、连通测试的详情截断），强收会改用户可见文案。
 */
@Component
@RequiredArgsConstructor
public class AiUpstreamHttp {

    private final ObjectMapper objectMapper;

    /** POST JSON（Bearer 鉴权），返回原始响应。body 经 ObjectMapper 序列化。 */
    public HttpResponse<String> postJson(String url, String apiKey, Object body, Duration timeout)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(
                        objectMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();
        return SharedHttpClient.CLIENT.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /** GET（Bearer 鉴权；apiKey 为空则不带 Authorization 头），返回原始响应。 */
    public HttpResponse<String> get(String url, String apiKey, Duration timeout)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(timeout)
                .GET();
        if (apiKey != null && !apiKey.isBlank()) {
            builder.header("Authorization", "Bearer " + apiKey);
        }
        return SharedHttpClient.CLIENT.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    /**
     * 公网文件下载（生成图片/视频落库永久化）：URL 过 {@link SafeUrlValidator} 防 SSRF，
     * 非 200 或 Content-Length 超限关流抛错，响应体再经 readLimited 二次限量。
     */
    public byte[] downloadFile(String url, Duration timeout, long maxBytes, String purpose)
            throws IOException, InterruptedException {
        URI uri = SafeUrlValidator.validatePublicHttpUrl(url, purpose + "地址");
        HttpResponse<InputStream> resp = SharedHttpClient.CLIENT.send(
                HttpRequest.newBuilder().uri(uri).timeout(timeout).GET().build(),
                HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() != 200) {
            resp.body().close();
            throw new BusinessException(purpose + "失败: HTTP " + resp.statusCode());
        }
        long contentLength = resp.headers().firstValueAsLong("Content-Length").orElse(-1);
        if (contentLength > maxBytes) {
            resp.body().close();
            throw new BusinessException(purpose + "超过大小限制");
        }
        try (InputStream input = resp.body()) {
            return SafeUrlValidator.readLimited(input, maxBytes, purpose);
        }
    }
}
