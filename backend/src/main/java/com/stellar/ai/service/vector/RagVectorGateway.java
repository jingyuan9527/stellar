package com.stellar.ai.service.vector;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 外部向量库网关：RAG 各源（知识库/备忘）与外部向量实现之间的唯一缝。
 * <p>读语义：外部命中返回结果列表（可为空列表=外部确认无数据）；未启用或调用失败返回 null，
 * 调用方回退内存余弦路径（双写保证 PG 列数据仍全量可用，降级无损）。
 * <p>写语义：静默 best-effort（吞异常告警），绝不阻断主流程——外部库故障不影响文档入库/向量化。
 * <p>collection 按维度隔离命名 {@code stellar_{sourceType}_{dim}}（Qdrant 维度建后固定，
 * 系统多 embedding 模型维度不同的防御）；删除时维度未知，按 payload 过滤跨全部本系统集合执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagVectorGateway {

    private static final String COLLECTION_PREFIX = "stellar_";
    public static final String SOURCE_KB = "kb";
    public static final String SOURCE_MEMOS = "memos";

    public static final String FIELD_SOURCE_TYPE = "source_type";
    public static final String FIELD_SOURCE_KEY = "source_key";
    public static final String FIELD_POINT_KEY = "point_key";

    private final QdrantConnectionHolder connection;
    private final ExternalVectorStore store;

    /**
     * 稠密检索。返回 null 表示走内存回退；非 null 为外部检索结果（score 已由 Qdrant COSINE 归一）。
     * <p>外部源"未就绪"（目标维度集合尚未创建=数据未灌过）同样返回 null 回退内存——
     * 切换到外部源后无需立即重建索引，灌数据前检索零感知。
     */
    public List<ScoredVectorPoint> search(String sourceType, Long sourceKey, float[] query, int topK) {
        if (query == null || !connection.externalEnabled()) {
            return null;
        }
        try {
            String collection = collectionName(sourceType, query.length);
            if (!store.collectionExists(collection)) {
                return null;
            }
            Map<String, Object> filter = new HashMap<>();
            filter.put(FIELD_SOURCE_TYPE, sourceType);
            filter.put(FIELD_SOURCE_KEY, sourceKey);
            List<ScoredVectorPoint> hits = store.search(collection, query, topK, filter);
            if (log.isDebugEnabled()) {
                log.debug("[向量网关] 外部检索 source={}/{} topK={} 命中={}", sourceType, sourceKey, topK,
                        hits.size());
            }
            return hits;
        } catch (Exception e) {
            log.warn("[向量网关] 外部检索失败，降级内存余弦 source={}/{}: {}", sourceType, sourceKey,
                    e.getMessage());
            return null;
        }
    }

    /**
     * 批量写入（静默）：payload 自动补 source_type/source_key 标准字段；
     * pointKey 形如 "kb:12"/"note:3"（Qdrant 侧派生确定性 UUID 作点 ID）。
     */
    public void upsertBatchQuietly(String sourceType, long sourceKey,
                                   List<String> pointKeys, List<float[]> vectors,
                                   List<Map<String, Object>> payloads) {
        if (!connection.externalEnabled() || vectors == null || vectors.isEmpty()) {
            return;
        }
        try {
            List<VectorPoint> points = new ArrayList<>(vectors.size());
            for (int i = 0; i < vectors.size(); i++) {
                float[] vector = vectors.get(i);
                if (vector == null || vector.length == 0) {
                    continue;
                }
                Map<String, Object> payload = payloads.get(i) == null
                        ? new HashMap<>() : new HashMap<>(payloads.get(i));
                payload.put(FIELD_SOURCE_TYPE, sourceType);
                payload.put(FIELD_SOURCE_KEY, sourceKey);
                points.add(new VectorPoint(pointKeys.get(i), vector, payload));
            }
            if (points.isEmpty()) {
                return;
            }
            int dim = points.get(0).vector().length;
            store.upsertBatch(collectionName(sourceType, dim), points);
            log.info("[向量网关] 外部写入完成 source={}/{} points={} dim={}",
                    sourceType, sourceKey, points.size(), dim);
        } catch (Exception e) {
            log.warn("[向量网关] 外部写入失败（PG 列已落库，rebuild 可补齐）source={}/{}: {}",
                    sourceType, sourceKey, e.getMessage());
        }
    }

    /**
     * 按 payload 等值过滤删除（静默）：枚举本系统全部集合并逐一删除（维度未知，跨维度兜底）。
     */
    public void deleteByFilterQuietly(Map<String, Object> mustMatch) {
        if (!connection.externalEnabled()) {
            return;
        }
        try {
            List<String> collections = ownCollections();
            for (String collection : collections) {
                store.deleteByFilter(collection, mustMatch);
            }
            log.info("[向量网关] 外部过滤删除完成 collections={} filter={}", collections.size(), mustMatch);
        } catch (Exception e) {
            log.warn("[向量网关] 外部删除失败（残留点不影响正确性，rebuild 全量覆盖可清）: {}", e.getMessage());
        }
    }

    /** 单点删除便捷封装（如删单个分块）。 */
    public void deletePointQuietly(String pointKey) {
        deleteByFilterQuietly(Map.of(FIELD_POINT_KEY, pointKey));
    }

    /** 配置页连通性测试。 */
    public boolean pingQuietly() {
        try {
            return connection.externalEnabled() && store.ping();
        } catch (Exception e) {
            log.warn("[向量网关] 连通测试失败: {}", e.getMessage());
            return false;
        }
    }

    /** 本系统前缀的全部集合名。 */
    private List<String> ownCollections() {
        return store.listCollections().stream()
                .filter(name -> name.startsWith(COLLECTION_PREFIX))
                .toList();
    }

    private String collectionName(String sourceType, int dim) {
        return COLLECTION_PREFIX + sourceType + "_" + dim;
    }
}
