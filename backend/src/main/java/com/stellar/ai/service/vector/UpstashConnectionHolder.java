package com.stellar.ai.service.vector;

import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Duration;

/**
 * Upstash Vector 连接配置持有者：从 sys_setting 读配置（30s 本地缓存，改配置最迟 30s 生效）。
 * token 库存明文（与 Qdrant / AI 供应商同口径），进程内存短暂存在，禁止日志输出。
 * <p>同时缓存一次 /info 探测结果（{@link IndexInfo}：维度/相似度函数/索引类型），
 * 供存储实现做"集合就绪"判定，避免每次检索前打一个探活请求。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UpstashConnectionHolder {

    /** 全局存储源 provider 键（与 Qdrant 共用同一个键，取值 memory/qdrant/upstash）。 */
    public static final String KEY_PROVIDER = QdrantConnectionHolder.KEY_PROVIDER;
    public static final String KEY_URL = "rag_vector_upstash_url";
    public static final String KEY_TOKEN = "rag_vector_upstash_token";

    private final SysSettingService sysSettingService;

    private volatile long configLoadedAt;
    private volatile UpstashConfig cachedConfig;
    private volatile long infoLoadedAt;
    private volatile IndexInfo cachedInfo;

    /** /info 探测结果：维度建后固定，用于判定"该维度集合是否就绪"。 */
    public record IndexInfo(int dimension, String similarityFunction, String indexType) {
    }

    /** 外部源是否启用（provider=upstash 且 url 非空）。 */
    public boolean externalEnabled() {
        return "upstash".equalsIgnoreCase(sysSettingService.get(KEY_PROVIDER, "memory"))
                && StringUtils.hasText(sysSettingService.get(KEY_URL, ""));
    }

    /** 当前连接配置（30s 缓存）；外部源未启用返回 null。 */
    public UpstashConfig currentConfig() {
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
            String token = sysSettingService.get(KEY_TOKEN, "");
            cachedConfig = new UpstashConfig(
                    sysSettingService.get(KEY_URL, "").trim(),
                    StringUtils.hasText(token) ? token : null);
            configLoadedAt = System.nanoTime();
            log.info("[Upstash] 加载连接配置 host={}",
                    cachedConfig.baseUrl().replaceFirst("^https?://", ""));
            return cachedConfig;
        }
    }

    /** 配置变更后清空本地缓存（下次读取立即生效）与 /info 缓存。 */
    public void invalidate() {
        synchronized (this) {
            cachedConfig = null;
            configLoadedAt = 0;
            cachedInfo = null;
            infoLoadedAt = 0;
        }
    }

    /** 外部源未启用时抛 IllegalStateException（内部调用契约：先判 externalEnabled）。 */
    public UpstashConfig requireConfig() {
        UpstashConfig cfg = currentConfig();
        if (cfg == null) {
            throw new IllegalStateException("Upstash 未启用（provider != upstash 或 url 为空）");
        }
        return cfg;
    }

    /** 缓存一次 /info 探测结果（30s 有效期；维度固定，短暂滞后可接受）。 */
    public void cacheIndexInfo(IndexInfo info) {
        synchronized (this) {
            cachedInfo = info;
            infoLoadedAt = System.nanoTime();
        }
    }

    /** 缓存的 /info 结果；未缓存或过期返回 null（调用方重新探测）。 */
    public IndexInfo currentIndexInfo() {
        if (cachedInfo == null || System.nanoTime() - infoLoadedAt >= Duration.ofSeconds(30).toNanos()) {
            return null;
        }
        return cachedInfo;
    }
}