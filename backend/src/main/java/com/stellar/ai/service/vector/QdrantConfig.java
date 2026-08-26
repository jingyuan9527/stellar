package com.stellar.ai.service.vector;

/**
 * Qdrant 连接配置（值对象）。apiKey 为解密后明文，仅在内存短暂存在，禁止日志输出。
 */
public record QdrantConfig(String host, int port, boolean https, String apiKey) {

    public String baseUrl() {
        return (https ? "https" : "http") + "://" + host + ":" + port;
    }
}
