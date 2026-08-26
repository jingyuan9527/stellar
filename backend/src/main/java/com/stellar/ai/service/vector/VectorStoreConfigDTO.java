package com.stellar.ai.service.vector;

import lombok.Data;

/**
 * 外部向量库配置（前端读写载体）。apiKey 只写不读：回显用 {@link #hasApiKey} 标记，
 * 防止密文（即使已加密）出后端。
 */
@Data
public class VectorStoreConfigDTO {

    /** 存储源：memory=内存余弦（默认）/ qdrant=外部 Qdrant */
    private String provider;

    private String host;

    private Integer port;

    /** HTTPS 开关（公网部署开，内网可关） */
    private Boolean https;

    /** API key 明文入参；空串=清除，null=保持不变 */
    private String apiKey;

    /** 回显：是否已配置 API key */
    private Boolean hasApiKey;
}
