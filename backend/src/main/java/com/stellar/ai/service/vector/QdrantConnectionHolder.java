package com.stellar.ai.service.vector;

import com.stellar.infra.AesTextCipher;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

/**
 * Qdrant 连接配置持有者：从 sys_setting 读配置（30s 本地缓存，改配置最迟 30s 生效），
 * 解密 API key；已确认存在的集合名缓存（进程内）减少 exists 查询。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QdrantConnectionHolder {

    public static final String KEY_PROVIDER = "rag_vector_provider";
    public static final String KEY_HOST = "rag_vector_qdrant_host";
    public static final String KEY_PORT = "rag_vector_qdrant_port";
    public static final String KEY_HTTPS = "rag_vector_qdrant_https";
    public static final String KEY_API_KEY = "rag_vector_qdrant_api_key";

    private final SysSettingService sysSettingService;

    private volatile long configLoadedAt;
    private volatile QdrantConfig cachedConfig;
    /** 进程内已确认存在的集合名（维度隔离命名，创建后不会消失）。 */
    private final Set<String> knownCollections = new CopyOnWriteArraySet<>();

    /** 外部源是否启用（provider=qdrant 且 host 非空）。 */
    public boolean externalEnabled() {
        return "qdrant".equalsIgnoreCase(sysSettingService.get(KEY_PROVIDER, "memory"))
                && StringUtils.hasText(sysSettingService.get(KEY_HOST, ""));
    }

    /** 当前连接配置（30s 缓存）；外部源未启用返回 null。 */
    public QdrantConfig currentConfig() {
        if (!externalEnabled()) {
            return null;
        }
        long now = System.nanoTime();
        if (cachedConfig != null && now - configLoadedAt < Duration.ofSeconds(30).toNanos()) {
            return cachedConfig;
        }
        synchronized (this) {
            if (cachedConfig != null && System.nanoTime() - configLoadedAt < Duration.ofSeconds(30).toNanos()) {
                return cachedConfig;
            }
            int port;
            try {
                port = Integer.parseInt(sysSettingService.get(KEY_PORT, "6333"));
            } catch (NumberFormatException e) {
                port = 6333;
            }
            String encryptedKey = sysSettingService.get(KEY_API_KEY, "");
            String apiKey = StringUtils.hasText(encryptedKey) ? AesTextCipher.decrypt(encryptedKey) : null;
            cachedConfig = new QdrantConfig(
                    sysSettingService.get(KEY_HOST, "").trim(), port,
                    "1".equals(sysSettingService.get(KEY_HTTPS, "0")), apiKey);
            configLoadedAt = System.nanoTime();
            log.info("[Qdrant] 加载连接配置 host={} port={} https={}",
                    cachedConfig.host(), cachedConfig.port(), cachedConfig.https());
            return cachedConfig;
        }
    }

    /** 配置变更后清空本地缓存（下次读取立即生效）与集合名缓存。 */
    public void invalidate() {
        synchronized (this) {
            cachedConfig = null;
            configLoadedAt = 0;
        }
        knownCollections.clear();
    }

    /** 外部源未启用时抛 IllegalStateException（内部调用契约：先判 externalEnabled）。 */
    public QdrantConfig requireConfig() {
        QdrantConfig cfg = currentConfig();
        if (cfg == null) {
            throw new IllegalStateException("Qdrant 未启用（provider != qdrant 或 host 为空）");
        }
        return cfg;
    }

    public boolean collectionKnown(String collection) {
        return knownCollections.contains(collection);
    }

    public void markCollection(String collection) {
        knownCollections.add(collection);
    }

    /** 已确认集合列表（诊断用）。 */
    public List<String> knownCollections() {
        return List.copyOf(knownCollections);
    }
}
