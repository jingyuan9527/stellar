package com.stellar.ai.service.vector;

import java.net.URI;
import java.util.regex.Pattern;

/**
 * Upstash Vector 连接配置（值对象）。token 为明文，仅内存短暂存在，禁止日志输出。
 * <p>upstash 为公网托管服务，URL 直接进 baseUrl 拼接（/upsert /query /info），
 * 必须强校验：https + 主机为 *.upstash.io + 禁路径/query/userinfo，防 URL 注入（SSRF）。
 * 注意这是刻意对官方域名的白名单限制——upstash 无自托管形态，私网地址不应放行（与 Qdrant 相反）。
 */
public record UpstashConfig(String url, String token) {

    /** upstash 索引主机名：{index-id 串}.upstash.io，字母数字与连字符。 */
    private static final Pattern HOST_PATTERN = Pattern.compile("^[0-9A-Za-z-]+\\.upstash\\.io$");

    public UpstashConfig {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("Upstash URL 不能为空");
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("Upstash URL 非法: " + e.getMessage());
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new IllegalArgumentException("Upstash 必须使用 https");
        }
        String host = uri.getHost();
        if (host == null || !HOST_PATTERN.matcher(host).matches()) {
            throw new IllegalArgumentException("Upstash 主机必须为 <id>.upstash.io 域名");
        }
        // 禁路径/query/userinfo：baseUrl 直接拼端点，任何可注入段都挡在保存入口
        if (uri.getRawPath() != null && !uri.getRawPath().isBlank() && !"/".equals(uri.getRawPath())) {
            throw new IllegalArgumentException("Upstash URL 不允许带路径");
        }
        if (uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Upstash URL 不允许带 query/fragment/userinfo");
        }
    }

    public String baseUrl() {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}