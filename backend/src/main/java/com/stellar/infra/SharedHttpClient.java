package com.stellar.infra;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 全站统一出站 {@link HttpClient}：所有上游 HTTP 调用（AI 各 service、TTS、Memos 客户端）共享，
 * 连接池与超时策略单点收口——调整全局出站超时或加代理/重试只改这里。
 * <p>禁自动重定向：外部 URL 场景（图片/视频下载、网页抓取）需逐跳过 {@link SafeUrlValidator} 校验，
 * 自动跟随会绕过校验打到内网；JDK HttpClient 默认即 NEVER，此处显式声明防回归。
 */
public final class SharedHttpClient {

    public static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private SharedHttpClient() {
    }
}
