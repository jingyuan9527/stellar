package com.stellar.ai.langchain4j;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.stellar.ai.service.AiChatService;
import com.stellar.ai.vo.AiResolvedConfig;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.model.openai.OpenAiImageModel;
import dev.langchain4j.model.openai.OpenAiStreamingChatModel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * langchain4j 模型工厂：把 DB 驱动的 {@link AiResolvedConfig} 动态构建并缓存 langchain4j 模型实例。
 * <p>为什么动态构建而不是 Spring Bean：仓库多供应商多模型配置是运行期 DB 数据（sys_ai_provider/model），
 * 同一 endpoint 可被多次换 key/model，Bean 静态绑定无法覆盖。langchain4j OpenAI 模块 builder 支持
 * 运行时 baseUrl/apiKey/modelName 覆盖，本类收敛该桥接并防重复构建（每配置一个 HTTP 客户端实例，
 * 必须缓存复用，否则泄漏连接/线程）。
 * <p>langchain4j 自带 JDK HttpClient，独立于 {@code infra.SharedHttpClient}——统一出站规范例外，见
 * docs/architecture/backend.md。超时/重试对齐手写版语义：单次发送不自动重试（maxRetries=0），
 * 避免静默重试改变计费与耗时表现。
 */
@Slf4j
@Component
public class LlmModelFactory {

    /** 令牌缓存：命中 key 复用同一模型实例；超时淘汰，配置更新后最长 1h 内生效。 */
    private final Cache<String, Object> modelCache = Caffeine.newBuilder()
            .maximumSize(64)
            .expireAfterAccess(1, TimeUnit.HOURS)
            .build();

    private static final Duration CHAT_TIMEOUT = Duration.ofMinutes(5);
    private static final Duration EMBEDDING_TIMEOUT = Duration.ofMinutes(2);
    private static final Duration IMAGE_TIMEOUT = Duration.ofMinutes(3);

    /** 文本聊天模型（非流式）。 */
    public ChatModel chatModel(AiResolvedConfig cfg) {
        return (ChatModel) getOrBuild("chat", cfg, () ->
                OpenAiChatModel.builder()
                        .baseUrl(langchainBaseUrl(cfg.endpoint()))
                        .apiKey(cfg.apiKey())
                        .modelName(cfg.model())
                        .timeout(CHAT_TIMEOUT)
                        .maxRetries(0)
                        .build());
    }

    /** 流式聊天模型（SSE 分片经 StreamingChatResponseHandler 回调）。 */
    public StreamingChatModel streamingModel(AiResolvedConfig cfg) {
        return (StreamingChatModel) getOrBuild("stream", cfg, () ->
                OpenAiStreamingChatModel.builder()
                        .baseUrl(langchainBaseUrl(cfg.endpoint()))
                        .apiKey(cfg.apiKey())
                        .modelName(cfg.model())
                        .timeout(CHAT_TIMEOUT)
                        .build());
    }

    /** 向量化模型。 */
    public EmbeddingModel embeddingModel(AiResolvedConfig cfg) {
        return (EmbeddingModel) getOrBuild("embed", cfg, () ->
                OpenAiEmbeddingModel.builder()
                        .baseUrl(langchainBaseUrl(cfg.endpoint()))
                        .apiKey(cfg.apiKey())
                        .modelName(cfg.model())
                        .timeout(EMBEDDING_TIMEOUT)
                        .maxRetries(0)
                        .build());
    }

    /** 图片生成模型。 */
    public ImageModel imageModel(AiResolvedConfig cfg) {
        return (ImageModel) getOrBuild("image", cfg, () ->
                OpenAiImageModel.builder()
                        .baseUrl(langchainBaseUrl(cfg.endpoint()))
                        .apiKey(cfg.apiKey())
                        .modelName(cfg.model())
                        .timeout(IMAGE_TIMEOUT)
                        .maxRetries(0)
                        .build());
    }

    /** 缓存命中即返回，未命中按 supplier 构建（Caffeine 按 key 原子取，并发不重复构建）。 */
    private Object getOrBuild(String kind, AiResolvedConfig cfg, Supplier<Object> factory) {
        return modelCache.get(buildKey(kind, cfg), k -> factory.get());
    }

    /**
     * 缓存键：类型|endpoint|model|apiKey 哈希。为什么 hash apiKey：缓存键不进日志，
     * 但防御性避免任何可能的上抛/调试路径泄露原始 Key。SHA-256 前 12 hex 冲突可忽略。
     */
    private String buildKey(String kind, AiResolvedConfig cfg) {
        String apiKey = cfg.apiKey() == null ? "" : cfg.apiKey();
        return kind + "|" + safe(cfg.endpoint()) + "|" + safe(cfg.model()) + "|" + sha256(apiKey);
    }

    /**
     * 现 endpoint 为 supplier 基础地址（手写客户端在其后拼 /v1/chat/completions），
     * langchain4j baseUrl 要求已含 /v1 前缀：缺则补、有则原样（兼容已配 /v1 的旧值）。
     */
    private static String langchainBaseUrl(String endpoint) {
        String base = endpoint == null ? "" : endpoint.trim().replaceAll("/+$", "");
        return base.endsWith("/v1") ? base : base + "/v1";
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(s.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 12);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
}