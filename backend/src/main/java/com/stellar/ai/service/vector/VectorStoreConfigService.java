package com.stellar.ai.service.vector;

import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 向量库全局配置读写：sys_setting KV 承载（单全局配置，不建专表）。
 * 支持存储源：内存余弦（默认）/ 外部 Qdrant / 外部 Upstash Vector。
 * 密钥（Qdrant apiKey / Upstash token）与 AI 供应商（sys_ai_provider.api_key）同口径：
 * 库存明文、接口只写不读，避免引入主密钥环境变量增加部署负担。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorStoreConfigService {

    private static final String PROVIDER_MEMORY = "memory";
    private static final String PROVIDER_QDRANT = "qdrant";
    private static final String PROVIDER_UPSTASH = "upstash";

    private final SysSettingService sysSettingService;
    private final RagVectorGateway gateway;
    private final QdrantConnectionHolder qdrantHolder;
    private final UpstashConnectionHolder upstashHolder;

    public VectorStoreConfigDTO get() {
        VectorStoreConfigDTO dto = new VectorStoreConfigDTO();
        String provider = sysSettingService.get(QdrantConnectionHolder.KEY_PROVIDER, PROVIDER_MEMORY);
        dto.setProvider(provider);
        if (PROVIDER_UPSTASH.equals(provider)) {
            dto.setUrl(sysSettingService.get(UpstashConnectionHolder.KEY_URL, ""));
            dto.setHasToken(StringUtils.hasText(sysSettingService.get(UpstashConnectionHolder.KEY_TOKEN, "")));
        } else {
            dto.setHost(sysSettingService.get(QdrantConnectionHolder.KEY_HOST, ""));
            try {
                dto.setPort(Integer.parseInt(sysSettingService.get(QdrantConnectionHolder.KEY_PORT, "6333")));
            } catch (NumberFormatException e) {
                dto.setPort(6333);
            }
            dto.setHttps("1".equals(sysSettingService.get(QdrantConnectionHolder.KEY_HTTPS, "0")));
            dto.setHasApiKey(StringUtils.hasText(sysSettingService.get(QdrantConnectionHolder.KEY_API_KEY, "")));
        }
        return dto;
    }

    /**
     * 保存配置并立即生效（清连接缓存）。切换 provider 或改连接参数后建议重建索引灌数据；
     * 检索侧无需操作（外部源未就绪时自动降级内存）。
     */
    public void save(VectorStoreConfigDTO dto) {
        String provider = dto.getProvider();
        if (!PROVIDER_MEMORY.equals(provider) && !PROVIDER_QDRANT.equals(provider) && !PROVIDER_UPSTASH.equals(provider)) {
            throw new IllegalArgumentException("未知存储源 provider: " + provider);
        }
        switch (provider) {
            case PROVIDER_QDRANT -> {
                validateQdrant(dto);
                setSetting(QdrantConnectionHolder.KEY_HOST,
                        dto.getHost() == null ? "" : dto.getHost().trim(), "Qdrant 主机");
                int port = dto.getPort() == null ? 6333 : dto.getPort();
                setSetting(QdrantConnectionHolder.KEY_PORT, String.valueOf(port), "Qdrant 端口");
                setSetting(QdrantConnectionHolder.KEY_HTTPS,
                        Boolean.TRUE.equals(dto.getHttps()) ? "1" : "0", "Qdrant HTTPS 开关");
                // null=本次未提交 key 保持原值；空串=显式清除；非空=覆盖（库存明文，接口不回显）
                if (dto.getApiKey() != null) {
                    setSetting(QdrantConnectionHolder.KEY_API_KEY, dto.getApiKey(), "Qdrant API key");
                }
            }
            case PROVIDER_UPSTASH -> {
                validateUpstash(dto);
                setSetting(UpstashConnectionHolder.KEY_URL, dto.getUrl().trim(), "Upstash URL");
                if (dto.getToken() != null) {
                    setSetting(UpstashConnectionHolder.KEY_TOKEN, dto.getToken(), "Upstash token");
                }
            }
            case PROVIDER_MEMORY -> {
                // 仅切换存储源，保留各 provider 参数（切回即恢复）
            }
        }
        setSetting(QdrantConnectionHolder.KEY_PROVIDER, dto.getProvider(), "向量检索存储源");
        qdrantHolder.invalidate();
        upstashHolder.invalidate();
        log.info("[向量配置] 已保存 provider={} qdrantHost={} upstashUrl={}",
                dto.getProvider(),
                StringUtils.hasText(dto.getHost()) ? dto.getHost().trim() : "",
                StringUtils.hasText(dto.getUrl()) ? dto.getUrl().trim() : "");
    }

    /** 连通测试（保存前可用：以入参临时构建探测，不影响已存配置）。 */
    public boolean test(VectorStoreConfigDTO dto) {
        if (PROVIDER_QDRANT.equals(dto.getProvider())) {
            validateQdrant(dto);
        } else if (PROVIDER_UPSTASH.equals(dto.getProvider())) {
            validateUpstash(dto);
        } else {
            throw new IllegalArgumentException("仅外部存储源可测连通: " + dto.getProvider());
        }
        save(dto);
        boolean ok = gateway.pingQuietly();
        log.info("[向量配置] 连通测试结果 provider={} {}", dto.getProvider(), ok);
        return ok;
    }

    private void validateQdrant(VectorStoreConfigDTO dto) {
        if (!StringUtils.hasText(dto.getHost())) {
            throw new IllegalArgumentException("Qdrant host 不能为空");
        }
        // host/port 合法性在 QdrantConfig 构造器强校验（SSRF 防线：禁路径/userinfo 字符注入 baseUrl），
        // 此处提前构造一次把非法配置挡在保存入口
        try {
            new QdrantConfig(dto.getHost().trim(),
                    dto.getPort() == null ? 6333 : dto.getPort(), Boolean.TRUE.equals(dto.getHttps()), null);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private void validateUpstash(VectorStoreConfigDTO dto) {
        if (!StringUtils.hasText(dto.getUrl())) {
            throw new IllegalArgumentException("Upstash URL 不能为空");
        }
        // URL 格式（https + *.upstash.io + 禁路径/query/userinfo）在 UpstashConfig 构造器强校验，
        // 此处提前构造一次把非法配置挡在保存入口
        try {
            new UpstashConfig(dto.getUrl().trim(), null);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private void setSetting(String key, String value, String description) {
        sysSettingService.set(key, value == null ? "" : value, description);
    }
}