package com.stellar.ai.service.vector;

import java.util.List;
import java.util.Map;

/**
 * 外部向量库端口：Qdrant / Upstash 等实现的统一缝。collection 按向量维度隔离（外部库维度建后固定，
 * 而系统多 embedding 模型维度不同），命名由实现方约定。
 * <p>调用方经 {@link RagVectorGateway} 使用本端口，网关负责降级与静默写；
 * 实现方法允许抛异常，由网关裁决吞或透传。
 */
public interface ExternalVectorStore {

    /** 实现方 provider 标识，与 sys_setting {@code rag_vector_provider} 取值一致。 */
    String providerId();

    /** 当前该 provider 是否已配置启用（网关据此路由，同一时刻至多一个 provider 启用）。 */
    boolean enabled();

    /** 连通性探测（配置页"测试连接"与运行前健康检查）。 */
    boolean ping();

    /** 集合是否已创建（网关判定"外部源是否就绪"：未建集合=数据未灌，读路径应回退内存）。 */
    boolean collectionExists(String collection);

    /**
     * 批量写入（upsert 语义）；collection 不存在时自动创建（COSINE 度量）。
     *
     * @param collection 集合名（按维度隔离）
     */
    void upsertBatch(String collection, List<VectorPoint> points);

    /** 按 payload 标量等值过滤删除（如整 KB/整来源/单点 point_key 清理）。 */
    void deleteByFilter(String collection, Map<String, Object> mustMatch);

    /** 全部集合名（跨维度清理时枚举用，删除时目标维度未知）。 */
    List<String> listCollections();

    /**
     * 相似度检索 top-k（带标量过滤）。
     */
    List<ScoredVectorPoint> search(String collection, float[] query, int topK,
                                   Map<String, Object> mustMatch);
}
