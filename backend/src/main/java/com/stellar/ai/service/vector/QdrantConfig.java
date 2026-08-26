package com.stellar.ai.service.vector;

import java.util.regex.Pattern;

/**
 * Qdrant 连接配置（值对象）。apiKey 为解密后明文，仅在内存短暂存在，禁止日志输出。
 * <p>host 只允许主机名字符集（域名/IPv4/方括号 IPv6），禁路径/query/userinfo 字符——
 * baseUrl 由 host 直接拼接，不校验会被构造成任意 URL（SSRF）。
 * 注意刻意不用 SafeUrlValidator：自托管内网/本机是合法部署形态，私网地址放行是有意设计。
 */
public record QdrantConfig(String host, int port, boolean https, String apiKey) {

    /** 主机名合法字符：字母数字点横线（域名/IPv4）+ 方括号冒号（IPv6 字面量）。 */
    private static final Pattern HOST_PATTERN = Pattern.compile("^[0-9A-Za-z.\\[\\]:-]+$");

    public QdrantConfig {
        if (host == null || !HOST_PATTERN.matcher(host).matches()) {
            throw new IllegalArgumentException("Qdrant host 含非法字符（仅允许域名/IP）");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Qdrant 端口越界");
        }
    }

    public String baseUrl() {
        return (https ? "https" : "http") + "://" + host + ":" + port;
    }
}
