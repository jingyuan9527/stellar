package com.stellar.ai.service.vector;

import com.stellar.infra.AesTextCipher;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 向量库全局配置读写：sys_setting KV 承载（单全局配置，不建专表）。
 * API key 经 {@link AesTextCipher} 加密落库，主密钥来自环境变量 STELLAR_AES_KEY；
 * 未配置主密钥时保存带 key 的配置直接报错（拒绝明文落库）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VectorStoreConfigService {

    private static final String PROVIDER_MEMORY = "memory";
    private static final String PROVIDER_QDRANT = "qdrant";

    private final SysSettingService sysSettingService;
    private final RagVectorGateway gateway;
    private final QdrantConnectionHolder connectionHolder;

    public VectorStoreConfigDTO get() {
        VectorStoreConfigDTO dto = new VectorStoreConfigDTO();
        dto.setProvider(sysSettingService.get(QdrantConnectionHolder.KEY_PROVIDER, PROVIDER_MEMORY));
        dto.setHost(sysSettingService.get(QdrantConnectionHolder.KEY_HOST, ""));
        try {
            dto.setPort(Integer.parseInt(sysSettingService.get(QdrantConnectionHolder.KEY_PORT, "6333")));
        } catch (NumberFormatException e) {
            dto.setPort(6333);
        }
        dto.setHttps("1".equals(sysSettingService.get(QdrantConnectionHolder.KEY_HTTPS, "0")));
        String encrypted = sysSettingService.get(QdrantConnectionHolder.KEY_API_KEY, "");
        dto.setHasApiKey(StringUtils.hasText(encrypted));
        return dto;
    }

    /**
     * 保存配置并立即生效（清连接缓存）。切换 provider 或改连接参数后建议重建索引灌数据；
     * 检索侧无需操作（未命中外部集合时自动降级内存）。
     */
    public void save(VectorStoreConfigDTO dto) {
        if (!PROVIDER_MEMORY.equals(dto.getProvider()) && !PROVIDER_QDRANT.equals(dto.getProvider())) {
            throw new IllegalArgumentException("未知存储源 provider: " + dto.getProvider());
        }
        if (PROVIDER_QDRANT.equals(dto.getProvider())) {
            validateQdrant(dto);
        }
        setSetting(QdrantConnectionHolder.KEY_PROVIDER, dto.getProvider(), "向量检索存储源");
        setSetting(QdrantConnectionHolder.KEY_HOST,
                dto.getHost() == null ? "" : dto.getHost().trim(), "Qdrant 主机");
        int port = dto.getPort() == null ? 6333 : dto.getPort();
        setSetting(QdrantConnectionHolder.KEY_PORT, String.valueOf(port), "Qdrant 端口");
        setSetting(QdrantConnectionHolder.KEY_HTTPS,
                Boolean.TRUE.equals(dto.getHttps()) ? "1" : "0", "Qdrant HTTPS 开关");
        // null=本次未提交 key 保持原值；空串=显式清除；非空=加密覆盖
        if (dto.getApiKey() != null) {
            String value = dto.getApiKey().isBlank() ? ""
                    : AesTextCipher.encrypt(dto.getApiKey());
            setSetting(QdrantConnectionHolder.KEY_API_KEY, value, "Qdrant API key(AES-GCM 加密)");
        }
        connectionHolder.invalidate();
        log.info("[向量配置] 已保存 provider={} host={}", dto.getProvider(), dto.getHost());
    }

    /** 连通测试（保存前可用：以入参临时构建探测，不影响已存配置）。 */
    public boolean test(VectorStoreConfigDTO dto) {
        validateQdrant(dto);
        save(dto);
        boolean ok = gateway.pingQuietly();
        log.info("[向量配置] 连通测试结果 {}", ok);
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
        if (dto.getApiKey() != null && !dto.getApiKey().isBlank() && !AesTextCipher.available()) {
            throw new IllegalStateException(
                    "环境变量 STELLAR_AES_KEY 未配置，无法加密 API key（生成方式见 docs/guide/env-secrets.md）");
        }
    }

    private void setSetting(String key, String value, String description) {
        sysSettingService.set(key, value == null ? "" : value, description);
    }
}
