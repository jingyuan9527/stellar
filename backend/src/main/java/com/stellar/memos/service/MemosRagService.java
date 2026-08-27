package com.stellar.memos.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.ai.service.AiEmbeddingService;
import com.stellar.ai.service.VectorOps;
import com.stellar.ai.service.rag.Bm25Index;
import com.stellar.ai.service.rag.RagIndexCache;
import com.stellar.ai.service.vector.RagVectorGateway;
import com.stellar.ai.service.vector.ScoredVectorPoint;
import com.stellar.common.BusinessException;
import com.stellar.infra.CacheInvalidationEvent;
import com.stellar.infra.CacheInvalidationMessage;
import com.stellar.infra.CacheInvalidationPublisher;
import com.stellar.memos.entity.MemosNote;
import com.stellar.memos.mapper.MemosNoteMapper;
import com.stellar.memos.vo.MemosJobResultVO;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 备忘笔记 RAG：把备份笔记向量化，聊天时按 IP 无关（仅登录）检索注入问答。
 * <p>向量以 JSON 数组文本存 {@code memos_note.embedding} 列，纯 Java 内存余弦检索（无 pgvector 依赖）。
 * 检索缓存复用 {@link RagIndexCache}（与知识库检索同构）。
 * 增量：新写/改内容由 {@link MemosService} 挂钩 {@link #embedNoteAsync} 异步向量化，失败不阻断同步主流程；
 * 兜底：{@link #rebuildAll} 全量重建索引（前端备忘同步页或接口触发）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemosRagService {

    private final MemosNoteMapper memosNoteMapper;
    private final AiEmbeddingService embeddingService;
    private final SysSettingService sysSettingService;
    private final RagVectorGateway vectorGateway;

    private static final int EMBED_BATCH = 32;
    private static final String KEY_BASE_URL = MemosService.KEY_BASE_URL;
    /** 上次全量重建时间（sys_setting），供前端展示 RAG 索引构建状态 */
    private static final String KEY_LAST_REBUILD = "memos_rag_last_rebuild";
    /** 笔记缓存固定单键（全量列表，无分区缓存）。 */
    private static final String CACHE_KEY = "notes";

    /**
     * 笔记检索缓存（单键：全量列表，笔记量小几百条全量驻留内存毫秒级余弦）。
     */
    private final RagIndexCache<String, CachedNote> indexCache =
            new RagIndexCache<>(1, Duration.ofMinutes(30), CachedNote::content);

    /**
     * 多实例缓存失效广播（可选注入：单测直接 new 时为 null，跳过广播）。
     */
    @Autowired(required = false)
    private CacheInvalidationPublisher cacheInvalidationPublisher;

    /** 全量重建并发锁：连点/并发触发时拒绝后到者，避免重复向量化烧 token。 */
    private final AtomicBoolean rebuildLock = new AtomicBoolean(false);

    /** 检索命中条目（供聊天注入与引用溯源）。 */
    public record MemoHit(long id, String uid, String content, String title, String url, double score) {
    }

    /**
     * 笔记内容变更后异步向量化（由 MemosService 在 insert/merge 后调用，不阻塞同步主流程）。
     * 内部自行吞异常：向量化失败只告警，语义检索暂时查不到该条。
     */
    @Async("aiTaskExecutor")
    public void embedNoteAsync(Long noteId, String content) {
        try {
            if (noteId == null || !StringUtils.hasText(content)) {
                invalidateCache();
                return;
            }
            float[] vector = embeddingService.embed(content, null);
            memosNoteMapper.updateEmbedding(noteId, VectorOps.toVectorLiteral(vector));
            upsertExternalQuietly(noteId, content, vector);
            invalidateCache();
            log.info("[备忘RAG] 单条向量化完成 noteId={} dim={}", noteId, vector.length);
        } catch (Exception e) {
            log.warn("[备忘RAG] 单条向量化失败（跳过，rebuild 兜底）noteId={}: {}", noteId, e.getMessage());
        }
    }

    /**
     * 全量重建索引：对存活笔记批量向量化回填 embedding 列。
     * 返回处理统计（processed/success/failed），失败仅告警并计数，不阻断整体。
     */
    public MemosJobResultVO rebuildAll() {
        if (!rebuildLock.compareAndSet(false, true)) {
            throw new BusinessException("重建索引进行中，请稍后再试");
        }
        try {
            List<MemosNote> notes = memosNoteMapper.selectList(new LambdaQueryWrapper<MemosNote>()
                    .eq(MemosNote::getRemoteDeleted, 0));
            if (notes.isEmpty()) {
                log.warn("[备忘RAG] 重建索引：无存活笔记");
                return emptyResult();
            }
            long start = System.currentTimeMillis();
            int success = 0, failed = 0;
            for (int i = 0; i < notes.size(); i += EMBED_BATCH) {
                int end = Math.min(i + EMBED_BATCH, notes.size());
                List<MemosNote> sub = notes.subList(i, end);
                List<String> texts = sub.stream().map(n -> n.getContent() == null ? "" : n.getContent()).toList();
                try {
                    List<float[]> vectors = embeddingService.embedBatch(texts, null);
                    for (int j = 0; j < sub.size() && j < vectors.size(); j++) {
                        memosNoteMapper.updateEmbedding(sub.get(j).getId(),
                                VectorOps.toVectorLiteral(vectors.get(j)));
                    }
                    upsertExternalBatchQuietly(sub, vectors);
                    success += sub.size();
                } catch (Exception e) {
                    failed += sub.size();
                    log.error("[备忘RAG] 批量向量化失败 batch={}..{}: {}", i, end, e.getMessage(), e);
                }
            }
            invalidateCache();
            // 仅在有成功批次时刷新重建时间——全败时 embedding 全空，状态页不应假显示"已重建"
            if (success > 0) {
                sysSettingService.set(KEY_LAST_REBUILD, LocalDateTime.now().toString(),
                        "备忘RAG上次全量重建时间");
            }
            log.info("[备忘RAG] 重建索引完成 total={} success={} failed={} 耗时={}ms",
                    notes.size(), success, failed, System.currentTimeMillis() - start);
            MemosJobResultVO vo = new MemosJobResultVO();
            vo.setProcessed(notes.size());
            vo.setSuccess(success);
            vo.setFailed(failed);
            if (success == 0) {
                // 全部批次失败：embedding 仍为空，抛出明确错误而非静默"成功"
                throw new BusinessException("重建索引失败：全部批次向量化失败，请检查 embedding 服务配置");
            }
            return vo;
        } finally {
            rebuildLock.set(false);
        }
    }

    /**
     * RAG 索引状态（前端展示"是否已构建"）：存活笔记总数/已向量化数/待向量化数/上次全量重建时间。
     * <p>已向量化=remote_deleted=0 且 embedding 非空；待向量化=增量失败或新笔记未赶上，可重建索引补齐。
     */
    public Map<String, Object> status() {
        Map<String, Object> map = new LinkedHashMap<>();
        Long total = memosNoteMapper.selectCount(new LambdaQueryWrapper<MemosNote>()
                .eq(MemosNote::getRemoteDeleted, 0));
        Long embedded = memosNoteMapper.selectCount(new LambdaQueryWrapper<MemosNote>()
                .eq(MemosNote::getRemoteDeleted, 0)
                .isNotNull(MemosNote::getEmbedding));
        map.put("total", total == null ? 0L : total);
        map.put("embedded", embedded == null ? 0L : embedded);
        map.put("pending", (total == null ? 0L : total) - (embedded == null ? 0L : embedded));
        map.put("lastRebuildAt", sysSettingService.get(KEY_LAST_REBUILD, ""));
        return map;
    }

    private MemosJobResultVO emptyResult() {
        MemosJobResultVO vo = new MemosJobResultVO();
        vo.setProcessed(0);
        vo.setSuccess(0);
        vo.setFailed(0);
        return vo;
    }

    /**
     * 语义检索生存笔记 top-k（内存余弦）。查询向量化失败或无向量数据返回空列表（RAG 跳过）。
     */
    public List<MemoHit> search(String query, int topK) {
        float[] qvec;
        try {
            qvec = embeddingService.embed(query, null);
        } catch (Exception e) {
            log.warn("[备忘RAG] 查询向量化失败，RAG 跳过: {}", e.getMessage());
            return List.of();
        }
        return searchWithVector(qvec, topK);
    }

    /**
     * 检索主体（供 RAG 管线共享 query 向量时调用：qvec 必须用默认 EMBEDDING 模型计算，
     * 避免 KB 与备忘双源对同一 query 重复向量化）。qvec 为 null 返回空。
     */
    public List<MemoHit> searchWithVector(float[] qvec, int topK) {
        if (qvec == null) {
            return List.of();
        }
        List<CachedNote> notes = getCachedNotes();
        if (notes.isEmpty()) {
            return List.of();
        }
        String baseUrl = StringUtils.hasText(sysSettingService.get(KEY_BASE_URL, ""))
                ? sysSettingService.get(KEY_BASE_URL, "") : null;
        int k = topK > 0 ? topK : 4;
        // 外部向量源优先（网关返回 null=未启用/失败 → 回退内存余弦；双写保证降级无损）。
        // 外部点只存 ID 标量，命中后经内存缓存富化 uid/content/url（缓存未命中视为已删，跳过）
        List<ScoredVectorPoint> external = vectorGateway.search(
                RagVectorGateway.SOURCE_MEMOS, 0L, qvec, k);
        if (external != null) {
            Map<Long, CachedNote> byId = new LinkedHashMap<>();
            for (CachedNote n : notes) {
                byId.put(n.id(), n);
            }
            List<MemoHit> hits = new ArrayList<>(external.size());
            for (ScoredVectorPoint p : external) {
                long noteId = parseIdFromKey(p.pointKey());
                CachedNote n = noteId < 0 ? null : byId.get(noteId);
                if (n == null) {
                    continue;
                }
                String url = baseUrl == null ? null : baseUrl + "/memos/" + n.uid();
                hits.add(new MemoHit(n.id(), n.uid(), n.content(), firstLine(n.content()), url,
                        p.score()));
            }
            return hits;
        }
        // 维度防御语义见 VectorOps.topKCosine：跳过不匹配维度保留可用向量，全部不匹配才返回空（提示重建索引）
        VectorOps.TopK top = VectorOps.topKCosine(qvec, notes.stream().map(CachedNote::vector).toList(), k);
        if (top.indices().length == 0) {
            if (top.dimSkipped() > 0) {
                log.warn("[备忘RAG] 全部笔记向量维度不一致 查询维度={}，请重建索引（换默认 EMBEDDING 模型后旧向量已失效）",
                        qvec.length);
            }
            return List.of();
        }
        if (top.dimSkipped() > 0) {
            log.warn("[备忘RAG] 跳过 {} 条维度不匹配笔记 查询维度={}，建议重建索引", top.dimSkipped(), qvec.length);
        }
        List<MemoHit> result = new ArrayList<>(top.indices().length);
        for (int i = 0; i < top.indices().length; i++) {
            CachedNote n = notes.get(top.indices()[i]);
            // Memos web 链接：前端路由为 /memos/{uid}（name 后缀），旧 /m/ 前缀已废弃（SPA 404）
            String url = baseUrl == null ? null : baseUrl + "/memos/" + n.uid();
            result.add(new MemoHit(n.id(), n.uid(), n.content(), firstLine(n.content()), url, top.scores()[i]));
        }
        return result;
    }

    /**
     * 关键词检索（BM25 倒排，零依赖）：专有名词/标签/编号精确词召回，
     * 与 {@link #search} 的稠密向量经 RRF 融合组成混合检索（见 RagSearchService）。
     */
    public List<MemoHit> searchKeyword(String query, int topK) {
        List<CachedNote> notes = getCachedNotes();
        if (notes.isEmpty()) {
            return List.of();
        }
        Bm25Index idx = indexCache.bm25Index(CACHE_KEY, notes);
        List<Bm25Index.Score> scores = idx.search(query, topK > 0 ? topK : 4);
        if (scores.isEmpty()) {
            return List.of();
        }
        String baseUrl = StringUtils.hasText(sysSettingService.get(KEY_BASE_URL, ""))
                ? sysSettingService.get(KEY_BASE_URL, "") : null;
        List<MemoHit> result = new ArrayList<>(scores.size());
        for (Bm25Index.Score s : scores) {
            CachedNote n = notes.get(s.docIndex());
            String url = baseUrl == null ? null : baseUrl + "/memos/" + n.uid();
            result.add(new MemoHit(n.id(), n.uid(), n.content(), firstLine(n.content()), url, s.score()));
        }
        return result;
    }

    /** 笔记数据变更（标记删除等不影响内容但需从检索剔除）时由 MemosService 调用清缓存，并广播各实例。 */
    public void invalidateCache() {
        indexCache.invalidate(CACHE_KEY);
        publishInvalidation(CacheInvalidationMessage.SCOPE_MEMOS, null);
    }

    private void publishInvalidation(String scope, String key) {
        if (cacheInvalidationPublisher != null) {
            cacheInvalidationPublisher.publish(scope, key);
        }
    }

    /** 其他实例数据变更广播 → 本实例清空检索缓存（多实例一致性）。 */
    @EventListener
    public void onCacheInvalidation(CacheInvalidationEvent event) {
        if (!CacheInvalidationMessage.SCOPE_MEMOS.equals(event.scope())) {
            return;
        }
        indexCache.invalidate(CACHE_KEY);
        log.debug("[备忘RAG] 收到远端缓存失效，清空检索缓存");
    }

    // ===== 内部 =====

    /** 外部向量源单条写入（静默 best-effort；payload 带 uid/content 供检索还原命中）。 */
    private void upsertExternalQuietly(Long noteId, String content, float[] vector) {
        vectorGateway.upsertBatchQuietly(RagVectorGateway.SOURCE_MEMOS, 0L,
                List.of("note:" + noteId), List.of(vector),
                List.of(Map.of("note_id", noteId)));
    }

    private void upsertExternalBatchQuietly(List<MemosNote> notes, List<float[]> vectors) {
        List<String> keys = new ArrayList<>(notes.size());
        List<Map<String, Object>> payloads = new ArrayList<>(notes.size());
        for (MemosNote n : notes) {
            keys.add("note:" + n.getId());
            payloads.add(Map.of("note_id", n.getId()));
        }
        vectorGateway.upsertBatchQuietly(RagVectorGateway.SOURCE_MEMOS, 0L, keys, vectors, payloads);
    }

    /** 笔记远端删除后从外部源剔除（静默；残留点不影响正确性，rebuild 全量覆盖可清）。 */
    public void removeNoteExternal(Long noteId) {
        vectorGateway.deletePointQuietly("note:" + noteId);
    }

    /** 外部点键 "note:5" → 业务 ID（非法返回 -1，调用方跳过）。 */
    private static long parseIdFromKey(String pointKey) {
        try {
            return Long.parseLong(pointKey.substring(pointKey.indexOf(':') + 1));
        } catch (Exception e) {
            log.warn("[备忘RAG] 外部命中 pointKey 非法: {}", pointKey);
            return -1;
        }
    }

    private List<CachedNote> getCachedNotes() {
        // 单飞加载：并发仅一次查库
        return indexCache.get(CACHE_KEY, k -> loadNotes());
    }

    /** 全量加载存活笔记（含未向量化 vector=null）：BM25 关键词通道不依赖向量，与稠密通道互补。 */
    private List<CachedNote> loadNotes() {
        List<MemosNote> rows = memosNoteMapper.selectList(new LambdaQueryWrapper<MemosNote>()
                .select(MemosNote::getId, MemosNote::getUid, MemosNote::getContent, MemosNote::getEmbedding)
                .eq(MemosNote::getRemoteDeleted, 0));
        List<CachedNote> loaded = new ArrayList<>(rows.size());
        for (MemosNote row : rows) {
            if (row.getId() == null) {
                continue;
            }
            float[] vector = VectorOps.parseVector(row.getEmbedding());
            loaded.add(new CachedNote(row.getId(), row.getUid(), row.getContent(),
                    vector == null || vector.length == 0 ? null : vector));
        }
        return loaded;
    }

    /** 取内容首行（最长 40 字）作笔记标题；空则用 uid 兜底。 */
    private String firstLine(String content) {
        if (!StringUtils.hasText(content)) {
            return null;
        }
        String line = content.split("\n", 2)[0].trim();
        return line.length() > 40 ? line.substring(0, 40) + "…" : line;
    }

    private record CachedNote(long id, String uid, String content, float[] vector) {
    }
}
