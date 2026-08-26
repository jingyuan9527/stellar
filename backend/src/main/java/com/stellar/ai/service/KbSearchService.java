package com.stellar.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.ai.entity.AiKnowledgeBase;
import com.stellar.ai.entity.AiKnowledgeChunk;
import com.stellar.ai.mapper.AiKnowledgeBaseMapper;
import com.stellar.ai.mapper.AiKnowledgeChunkMapper;
import com.stellar.ai.service.rag.Bm25Index;
import com.stellar.ai.service.rag.RagIndexCache;
import com.stellar.ai.service.vector.RagVectorGateway;
import com.stellar.ai.service.vector.ScoredVectorPoint;
import com.stellar.common.BusinessException;
import com.stellar.infra.CacheInvalidationEvent;
import com.stellar.infra.CacheInvalidationMessage;
import com.stellar.infra.CacheInvalidationPublisher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 知识库检索（读路径）：全量分块加载、稠密余弦 top-k、BM25 关键词检索、双缓存失效广播。
 * <p>写路径（KB CRUD/文档向量化）见 {@link AiKnowledgeService}；RAG 管线经 KbRetriever 调用本类。
 * 缓存骨架复用 {@link RagIndexCache}（与 MemosRagService 同构）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KbSearchService {

    private final AiKnowledgeBaseMapper kbMapper;
    private final AiKnowledgeChunkMapper chunkMapper;
    private final AiEmbeddingService embeddingService;
    private final RagVectorGateway vectorGateway;

    private static final int DEFAULT_TOP_K = 4;
    private static final int VECTOR_CACHE_MAX_KB = 16;
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);

    /**
     * 分块检索缓存：稠密向量 + BM25 同源同序，单飞加载，带驱逐防 OOM。
     */
    private final RagIndexCache<Long, CachedChunk> indexCache =
            new RagIndexCache<>(VECTOR_CACHE_MAX_KB, CACHE_TTL, CachedChunk::text);

    /**
     * 多实例缓存失效广播（可选注入：单测直接 new 时为 null，跳过广播）。
     */
    @Autowired(required = false)
    private CacheInvalidationPublisher cacheInvalidationPublisher;

    // ===== 检索 =====

    /**
     * 语义检索：查询文本按该 KB 绑定的 embedding 模型向量化后，内存余弦相似度 top-k。
     * 返回分块详情（含 chunkId/sourceName/score）供 RAG 管线使用。
     */
    public List<ScoredChunk> searchDetailed(Long kbId, String query, int topK) {
        AiKnowledgeBase kb = getKb(kbId);
        float[] qvec;
        try {
            qvec = embeddingService.embed(query, kb.getEmbeddingModelId());
        } catch (Exception e) {
            log.warn("[知识库] 查询向量化失败，RAG 跳过: {}", e.getMessage());
            return List.of();
        }
        return searchDetailedWithVector(kb, qvec, topK);
    }

    /**
     * 稠密检索主体（供 RAG 管线共享 query 向量时调用：调用方保证 qvec 已用本 KB 的 embedding 模型计算，
     * 避免 KB 与备忘双源对同一 query 重复向量化）。kb/qvec 为 null 返回空（调用方已降级）。
     */
    public List<ScoredChunk> searchDetailedWithVector(AiKnowledgeBase kb, float[] qvec, int topK) {
        if (kb == null || qvec == null) {
            return List.of();
        }
        int k = topK > 0 ? topK : DEFAULT_TOP_K;
        // 外部向量源优先（网关返回 null=未启用/失败 → 回退内存余弦；双写保证降级无损）
        List<ScoredVectorPoint> external = vectorGateway.search(
                RagVectorGateway.SOURCE_KB, kb.getId(), qvec, k);
        if (external != null) {
            List<ScoredChunk> hits = new ArrayList<>(external.size());
            for (ScoredVectorPoint p : external) {
                Long chunkId = chunkIdFromKey(p.pointKey());
                if (chunkId == null) {
                    continue;
                }
                Map<String, Object> payload = p.payload();
                hits.add(new ScoredChunk(chunkId,
                        String.valueOf(payload.getOrDefault("text", "")),
                        (String) payload.get("source_name"), p.score()));
            }
            return hits;
        }
        List<CachedChunk> chunks = getCachedChunks(kb.getId());
        if (chunks.isEmpty()) {
            return List.of();
        }
        // 维度防御语义见 VectorOps.topKCosine：跳过不匹配维度保留可用向量，全部不匹配才返回空（提示重建索引）
        VectorOps.TopK top = VectorOps.topKCosine(qvec, chunks.stream().map(CachedChunk::vector).toList(), k);
        if (top.indices().length == 0) {
            if (top.dimSkipped() > 0) {
                log.warn("[知识库] 全部分块向量维度不一致 kbId={} 查询维度={}，请重建索引（切模型后旧向量已失效）",
                        kb.getId(), qvec.length);
            }
            return List.of();
        }
        if (top.dimSkipped() > 0) {
            log.warn("[知识库] 跳过 {} 条维度不匹配分块 kbId={} 查询维度={}，建议重建索引",
                    top.dimSkipped(), kb.getId(), qvec.length);
        }
        List<ScoredChunk> result = new ArrayList<>(top.indices().length);
        for (int i = 0; i < top.indices().length; i++) {
            CachedChunk c = chunks.get(top.indices()[i]);
            result.add(new ScoredChunk(c.id(), c.text(), c.sourceName(), top.scores()[i]));
        }
        return result;
    }

    /**
     * BM25 主体（供 RAG 管线传入已解析的 KB，避免每轮重复存在性查询）。kb 为 null 返回空。
     * 关键词通道专攻精确词/编号/标签召回，与稠密通道经 RRF 融合组成混合检索（见 RagSearchService）。
     */
    public List<ScoredChunk> searchDetailedKeywordWith(AiKnowledgeBase kb, String query, int topK) {
        if (kb == null) {
            return List.of();
        }
        List<CachedChunk> chunks = getCachedChunks(kb.getId());
        if (chunks.isEmpty()) {
            return List.of();
        }
        Bm25Index index = indexCache.bm25Index(kb.getId(), chunks);
        List<Bm25Index.Score> scores = index.search(query, topK > 0 ? topK : DEFAULT_TOP_K);
        List<ScoredChunk> result = new ArrayList<>(scores.size());
        for (Bm25Index.Score s : scores) {
            CachedChunk c = chunks.get(s.docIndex());
            result.add(new ScoredChunk(c.id(), c.text(), c.sourceName(), s.score()));
        }
        return result;
    }

    // ===== 缓存失效 =====

    /** 数据变更（增删改文档/重建/切模型）后失效检索缓存：事务内则提交后执行，并广播各实例。 */
    public void invalidate(Long kbId) {
        Runnable invalidate = () -> {
            indexCache.invalidate(kbId);
            publishInvalidation(CacheInvalidationMessage.SCOPE_KB, String.valueOf(kbId));
        };
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidate.run();
                }
            });
            return;
        }
        invalidate.run();
    }

    private void publishInvalidation(String scope, String key) {
        if (cacheInvalidationPublisher != null) {
            cacheInvalidationPublisher.publish(scope, key);
        }
    }

    /** 其他实例数据变更广播 → 本实例失效对应 KB 缓存（多实例一致性）。 */
    @EventListener
    public void onCacheInvalidation(CacheInvalidationEvent event) {
        if (!CacheInvalidationMessage.SCOPE_KB.equals(event.scope())) {
            return;
        }
        try {
            Long kbId = Long.valueOf(event.key());
            indexCache.invalidate(kbId);
            log.debug("[知识库] 收到远端缓存失效 kbId={}", event.key());
        } catch (Exception e) {
            log.warn("[知识库] 远端缓存失效处理失败 key={}: {}", event.key(), e.getMessage());
        }
    }

    // ===== 内部 =====

    private AiKnowledgeBase getKb(Long id) {
        AiKnowledgeBase kb = kbMapper.selectById(id);
        if (kb == null) {
            throw new BusinessException("知识库不存在");
        }
        return kb;
    }

    private List<CachedChunk> getCachedChunks(Long kbId) {
        // 单飞加载：并发仅一次查库，不同 kb 并发
        return indexCache.get(kbId, this::loadChunksFromDb);
    }

    /** 全量加载分块（含未向量化分块 vector=null）：BM25 关键词通道不依赖向量，与稠密通道互补。 */
    private List<CachedChunk> loadChunksFromDb(Long kbId) {
        // embedding 列 select=false 不在默认查询列，wrapper 显式指定加载
        List<AiKnowledgeChunk> rows = chunkMapper.selectList(new LambdaQueryWrapper<AiKnowledgeChunk>()
                .select(AiKnowledgeChunk::getId, AiKnowledgeChunk::getChunkText,
                        AiKnowledgeChunk::getSourceName, AiKnowledgeChunk::getEmbedding)
                .eq(AiKnowledgeChunk::getKbId, kbId));
        List<CachedChunk> loaded = new ArrayList<>(rows.size());
        for (AiKnowledgeChunk row : rows) {
            if (row.getId() == null) {
                continue;
            }
            float[] vector = VectorOps.parseVector(row.getEmbedding());
            loaded.add(new CachedChunk(row.getId(), row.getChunkText(),
                    row.getSourceName(), vector == null || vector.length == 0 ? null : vector));
        }
        return loaded;
    }

    /** 检索结果详情（含 chunkId/sourceName/score），供 RAG 管线使用。 */
    public record ScoredChunk(Long chunkId, String text, String sourceName, double score) {}

    /** 外部点键 "kb:12" → 业务分块 ID（解析失败返回 null，调用方跳过）。 */
    private static Long chunkIdFromKey(String pointKey) {
        try {
            return Long.valueOf(pointKey.substring(pointKey.indexOf(':') + 1));
        } catch (Exception e) {
            log.warn("[知识库] 外部命中 pointKey 非法: {}", pointKey);
            return null;
        }
    }

    private record CachedChunk(long id, String text, String sourceName, float[] vector) {}
}
