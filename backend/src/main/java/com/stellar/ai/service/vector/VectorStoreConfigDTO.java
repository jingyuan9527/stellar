package com.stellar.ai.service.vector;

import lombok.Data;

/**
 * 外部向量库配置（前端读写载体）。apiKey/token 只写不读：回显用 hasApiKey/hasToken 标记，
 * 防止密钥明文出后端（即使库存明文）。
 */
@Data
public class VectorStoreConfigDTO {

    /** 存储源：memory=内存余弦（默认）/ qdrant=外部 Qdrant / upstash=Upstash Vector */
    private String provider;

    // ===== Qdrant =====

    private String host;

    private Integer port;

    /** HTTPS 开关（公网部署开，内网可关） */
    private Boolean https;

    /** Qdrant API key 明文入参；空串=清除，null=保持不变 */
    private String apiKey;

    /** 回显：是否已配置 Qdrant API key */
    private Boolean hasApiKey;

    // ===== Upstash Vector =====

    /** Upstash 索引 REST URL，如 https://xxx.upstash.io */
    private String url;

    /** Upstash REST token 明文入参；空串=清除，null=保持不变 */
    private String token;

    /** 回显：是否已配置 Upstash token */
    private Boolean hasToken;
}