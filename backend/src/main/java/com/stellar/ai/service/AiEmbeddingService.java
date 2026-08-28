package com.stellar.ai.service;

import com.stellar.ai.langchain4j.LlmModelFactory;
import com.stellar.ai.vo.AiResolvedConfig;
import com.stellar.common.BusinessException;
import com.stellar.infra.ExternalCallLogger;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 向量化服务：按 EMBEDDING 类型模型解析配置，走 langchain4j {@link EmbeddingModel}（OpenAI 兼容 /v1/embeddings）。
 * <p>支持单条与批量。失败抛 BusinessException，由调用方决定降级（如跳过向量化）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiEmbeddingService {

    private final AiModelService aiModelService;
    private final ExternalCallLogger externalCallLogger;
    private final LlmModelFactory modelFactory;

    /**
     * 单条文本向量化。modelId 为空用 EMBEDDING 默认模型。
     */
    public float[] embed(String text, Long modelId) {
        return embedBatch(List.of(text), modelId).get(0);
    }

    /**
     * 批量文本向量化。input 为字符串列表，返回与输入等长的向量列表。
     */
    public List<float[]> embedBatch(List<String> texts, Long modelId) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        AiResolvedConfig cfg = modelId != null
                ? aiModelService.resolveConfig(modelId)
                : aiModelService.resolveDefaultConfig("EMBEDDING");
        String url = displayEmbedUrl(cfg);
        long start = System.currentTimeMillis();
        String callParams = "model=" + cfg.model() + ", providerId=" + cfg.providerId() + ", count=" + texts.size();

        try {
            log.info("[Embedding] 请求 model={} count={} providerId={}", cfg.model(), texts.size(), cfg.providerId());
            EmbeddingModel model = modelFactory.embeddingModel(cfg);
            // 批量：embedAll 一次调用返回等长列表（langchain4j 保持请求顺序）
            List<Embedding> vectors = model.embedAll(texts.stream().map(TextSegment::from).toList()).content();
            List<float[]> result = vectors.stream().map(Embedding::vector).toList();
            externalCallLogger.success("Embedding", url, callParams + ", resultCount=" + result.size()
                    + ", dim=" + (result.isEmpty() ? 0 : result.get(0).length),
                    System.currentTimeMillis() - start);
            log.info("[Embedding] 响应 count={} dim={}", result.size(),
                    result.isEmpty() ? 0 : result.get(0).length);
            return result;
        } catch (BusinessException e) {
            externalCallLogger.failure("Embedding", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            throw e;
        } catch (Exception e) {
            externalCallLogger.failure("Embedding", url, callParams, e.getMessage(),
                    System.currentTimeMillis() - start);
            log.error("[Embedding] 调用失败: {}", e.getMessage(), e);
            throw new BusinessException("向量化调用失败: " + e.getMessage());
        }
    }

    /**
     * 向量转 JSON 数组文本 '[v1,v2,...]'，用于 SQL 绑定。委托 {@link VectorOps}。
     */
    public String toVectorLiteral(float[] vec) {
        return VectorOps.toVectorLiteral(vec);
    }

    /** 日志用嵌入 URL（进 langchain4j 后由模型自行拼路径，此处仅保留外部观察上下文）。 */
    private static String displayEmbedUrl(AiResolvedConfig cfg) {
        String base = cfg.endpoint() == null ? "" : cfg.endpoint().replaceAll("/+$", "");
        base = base.endsWith("/v1") ? base : base + "/v1";
        return base + "/embeddings";
    }
}