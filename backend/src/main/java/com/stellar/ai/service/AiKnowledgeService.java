package com.stellar.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.common.BusinessException;
import com.stellar.ai.dto.AiKnowledgeBaseDTO;
import com.stellar.ai.entity.AiKnowledgeBase;
import com.stellar.ai.entity.AiKnowledgeChunk;
import com.stellar.ai.mapper.AiKnowledgeBaseMapper;
import com.stellar.ai.mapper.AiKnowledgeChunkMapper;
import com.stellar.ai.service.rag.TextChunker;
import com.stellar.ai.service.vector.RagVectorGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AI 知识库管理（写路径）：KB CRUD、文档分块入库、向量化回填编排。
 * <p>分块算法见 {@link TextChunker}，检索与缓存（读路径）见 {@link KbSearchService}。
 * 向量化失败不阻断分块入库，仅该批向量留空（重建索引可补）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiKnowledgeService {

    private final AiKnowledgeBaseMapper kbMapper;
    private final AiKnowledgeChunkMapper chunkMapper;
    private final AiEmbeddingService embeddingService;
    private final PlatformTransactionManager transactionManager;
    private final KbSearchService searchService;
    private final RagVectorGateway vectorGateway;

    private static final int EMBED_BATCH = 32;

    // ===== 知识库 CRUD =====

    public List<AiKnowledgeBase> listAll() {
        return kbMapper.selectList(new LambdaQueryWrapper<AiKnowledgeBase>()
                .orderByDesc(AiKnowledgeBase::getUpdateTime));
    }

    public AiKnowledgeBase getKb(Long id) {
        AiKnowledgeBase kb = kbMapper.selectById(id);
        if (kb == null) {
            throw new BusinessException("知识库不存在");
        }
        return kb;
    }

    public void createKb(AiKnowledgeBaseDTO dto) {
        AiKnowledgeBase kb = new AiKnowledgeBase();
        kb.setName(dto.getName().trim());
        kb.setDescription(dto.getDescription());
        kb.setEmbeddingModelId(dto.getEmbeddingModelId());
        kb.setChunkCount(0);
        kb.setCreateTime(LocalDateTime.now());
        kb.setUpdateTime(LocalDateTime.now());
        kbMapper.insert(kb);
        log.info("[知识库] 新增 id={} name={}", kb.getId(), kb.getName());
    }

    public void updateKb(AiKnowledgeBaseDTO dto) {
        if (dto.getId() == null) {
            throw new BusinessException("知识库 id 不能为空");
        }
        AiKnowledgeBase kb = kbMapper.selectById(dto.getId());
        if (kb == null) {
            throw new BusinessException("知识库不存在");
        }
        kb.setName(dto.getName().trim());
        kb.setDescription(dto.getDescription());
        if (dto.getEmbeddingModelId() != null && !dto.getEmbeddingModelId().equals(kb.getEmbeddingModelId())) {
            // 换向量化模型：旧维度向量与新模型不兼容（cosine 维度不一致恒为 0，检索会静默返回垃圾），
            // 直接清空该 KB 全部分块向量，检索返回空（明确语义），重建索引后恢复。
            chunkMapper.clearEmbeddingByKbId(dto.getId());
            // 外部向量源同步清点（旧维度集合与新维度隔离，但清 PG 列后外部点已无业务归属）
            vectorGateway.deleteByFilterQuietly(Map.of(
                    RagVectorGateway.FIELD_SOURCE_TYPE, RagVectorGateway.SOURCE_KB,
                    RagVectorGateway.FIELD_SOURCE_KEY, dto.getId()));
            log.warn("[知识库] 切换 embedding 模型 {} -> {}，已清空全部分块向量，请重建索引",
                    kb.getEmbeddingModelId(), dto.getEmbeddingModelId());
            kb.setEmbeddingModelId(dto.getEmbeddingModelId());
        }
        kb.setUpdateTime(LocalDateTime.now());
        kbMapper.updateById(kb);
        searchService.invalidate(dto.getId());
        log.info("[知识库] 更新 id={} name={}", kb.getId(), kb.getName());
    }

    public void deleteKb(Long id) {
        chunkMapper.delete(new LambdaQueryWrapper<AiKnowledgeChunk>().eq(AiKnowledgeChunk::getKbId, id));
        kbMapper.deleteById(id);
        searchService.invalidate(id);
        // 外部向量源按 payload 过滤清点（静默，残留可 rebuild 兜底）
        vectorGateway.deleteByFilterQuietly(Map.of(
                RagVectorGateway.FIELD_SOURCE_TYPE, RagVectorGateway.SOURCE_KB,
                RagVectorGateway.FIELD_SOURCE_KEY, id));
        log.info("[知识库] 删除 id={} (含分块)", id);
    }

    // ===== 分块管理 =====

    public Page<AiKnowledgeChunk> pageChunks(Long kbId, int pageNum, int pageSize) {
        Page<AiKnowledgeChunk> page = new Page<>(pageNum, pageSize);
        return chunkMapper.selectPage(page, new LambdaQueryWrapper<AiKnowledgeChunk>()
                .eq(AiKnowledgeChunk::getKbId, kbId)
                .orderByAsc(AiKnowledgeChunk::getChunkIndex));
    }

    /** 该知识库全部文档来源名（分块管理页"更新文档"下拉用，DISTINCT 去重）。 */
    public List<String> listSources(Long kbId) {
        getKb(kbId);
        return chunkMapper.selectDistinctSources(kbId);
    }

    public void deleteChunk(Long id) {
        AiKnowledgeChunk chunk = chunkMapper.selectById(id);
        if (chunk == null) {
            return;
        }
        chunkMapper.deleteById(id);
        refreshChunkCount(chunk.getKbId());
        searchService.invalidate(chunk.getKbId());
        vectorGateway.deletePointQuietly("kb:" + id);
    }

    /**
     * 添加文档：分块 + 入库 + 向量化。
     */
    public int addDocument(Long kbId, String text, String sourceName) {
        AiKnowledgeBase kb = getKb(kbId);
        List<String> pieces = TextChunker.chunk(text);
        if (pieces.isEmpty()) {
            throw new BusinessException("文档分块为空");
        }
        // 分块入库放在独立事务，提交后再做外部向量化——避免长网络调用占用 DB 连接、拖住事务
        // 用 TransactionTemplate 编程式事务而非 @Transactional：insertChunks 是 private 自调用，
        // Spring AOP 代理无法拦截，注解不生效
        List<AiKnowledgeChunk> inserted = new TransactionTemplate(transactionManager)
                .execute(status -> insertChunks(kbId, pieces, sourceName));
        // 批量向量化回填 embedding 列（失败不阻断分块入库，仅日志告警）
        vectorizeChunks(kb, inserted);
        refreshChunkCount(kbId);
        searchService.invalidate(kbId);
        log.info("[知识库] 添加文档 kbId={} source={} chunks={}", kbId, sourceName, inserted.size());
        return inserted.size();
    }

    /**
     * 更新文档：按来源名替换全部旧分块（删旧 + 重新分块入库，同一事务），再向量化新分块。
     * 解决"改文档只能删了重加"的问题。
     */
    public int updateDocument(Long kbId, String sourceName, String text) {
        if (!StringUtils.hasText(sourceName)) {
            throw new BusinessException("来源名称不能为空");
        }
        AiKnowledgeBase kb = getKb(kbId);
        List<AiKnowledgeChunk> inserted = new TransactionTemplate(transactionManager)
                .execute(status -> {
                    chunkMapper.delete(new LambdaQueryWrapper<AiKnowledgeChunk>()
                            .eq(AiKnowledgeChunk::getKbId, kbId)
                            .eq(AiKnowledgeChunk::getSourceName, sourceName));
                    List<String> pieces = TextChunker.chunk(text);
                    if (pieces.isEmpty()) {
                        throw new BusinessException("文档分块为空");
                    }
                    return insertChunks(kbId, pieces, sourceName);
                });
        // 外部源旧点先删后写（同来源新分块即将 upsert，顺序反了会误删新点）
        vectorGateway.deleteByFilterQuietly(Map.of(
                RagVectorGateway.FIELD_SOURCE_TYPE, RagVectorGateway.SOURCE_KB,
                RagVectorGateway.FIELD_SOURCE_KEY, kbId,
                "source_name", sourceName));
        vectorizeChunks(kb, inserted);
        refreshChunkCount(kbId);
        searchService.invalidate(kbId);
        log.info("[知识库] 更新文档 kbId={} source={} chunks={}", kbId, sourceName, inserted.size());
        return inserted.size();
    }

    /**
     * 重建索引：对知识库所有分块重新向量化（模型变更或补未向量化的分块时用）。
     * <p>无原子性需求（向量化失败已 best-effort 捕获），不包裹事务，避免长网络调用占用 DB 连接。
     */
    public void rebuild(Long kbId) {
        if (!rebuildLock.compareAndSet(false, true)) {
            throw new BusinessException("重建索引进行中，请稍后再试");
        }
        try {
            AiKnowledgeBase kb = getKb(kbId);
            List<AiKnowledgeChunk> all = chunkMapper.selectList(
                    new LambdaQueryWrapper<AiKnowledgeChunk>().eq(AiKnowledgeChunk::getKbId, kbId));
            if (all.isEmpty()) {
                throw new BusinessException("知识库无分块");
            }
            vectorizeChunks(kb, all);
            searchService.invalidate(kbId);
            log.info("[知识库] 重建索引完成 kbId={} chunks={}", kbId, all.size());
        } finally {
            rebuildLock.set(false);
        }
    }

    // ===== 内部 =====

    /** 重建索引并发锁：连点/并发触发时拒绝后到者，避免重复向量化烧 token。 */
    private final AtomicBoolean rebuildLock = new AtomicBoolean(false);

    /**
     * 批量向量化并回填 embedding 列。按 EMBED_BATCH 分批调用，避免单次输入过长。
     */
    private void vectorizeChunks(AiKnowledgeBase kb, List<AiKnowledgeChunk> chunks) {
        Long modelId = kb.getEmbeddingModelId();
        for (int i = 0; i < chunks.size(); i += EMBED_BATCH) {
            int end = Math.min(i + EMBED_BATCH, chunks.size());
            List<AiKnowledgeChunk> sub = chunks.subList(i, end);
            List<String> texts = sub.stream().map(AiKnowledgeChunk::getChunkText).toList();
            List<float[]> vectors;
            try {
                vectors = embeddingService.embedBatch(texts, modelId);
            } catch (Exception e) {
                log.error("[知识库] 批量向量化失败 batch={}..{}: {}", i, end, e.getMessage(), e);
                continue;
            }
            for (int j = 0; j < sub.size() && j < vectors.size(); j++) {
                String literal = embeddingService.toVectorLiteral(vectors.get(j));
                chunkMapper.updateEmbedding(sub.get(j).getId(), literal);
            }
            // 外部向量源双写（静默 best-effort；PG 列已落库，失败 rebuild 可补）
            List<String> keys = new ArrayList<>(sub.size());
            List<Map<String, Object>> payloads = new ArrayList<>(sub.size());
            for (int j = 0; j < sub.size() && j < vectors.size(); j++) {
                AiKnowledgeChunk c = sub.get(j);
                keys.add("kb:" + c.getId());
                payloads.add(Map.of("text", c.getChunkText(),
                        "source_name", c.getSourceName() == null ? "" : c.getSourceName()));
            }
            vectorGateway.upsertBatchQuietly(RagVectorGateway.SOURCE_KB, kb.getId(),
                    keys,
                    vectors.subList(0, Math.min(vectors.size(), sub.size())),
                    payloads.subList(0, Math.min(vectors.size(), sub.size())));
        }
    }

    private void refreshChunkCount(Long kbId) {
        Long count = chunkMapper.selectCount(
                new LambdaQueryWrapper<AiKnowledgeChunk>().eq(AiKnowledgeChunk::getKbId, kbId));
        AiKnowledgeBase upd = new AiKnowledgeBase();
        upd.setId(kbId);
        upd.setChunkCount(count == null ? 0 : count.intValue());
        upd.setUpdateTime(LocalDateTime.now());
        kbMapper.updateById(upd);
    }

    /** 分块持久化（由调用方通过 TransactionTemplate 包裹，保证全成功或全回滚）。 */
    private List<AiKnowledgeChunk> insertChunks(Long kbId, List<String> pieces, String sourceName) {
        List<AiKnowledgeChunk> inserted = new ArrayList<>();
        int idx = 0;
        for (String piece : pieces) {
            AiKnowledgeChunk c = new AiKnowledgeChunk();
            c.setKbId(kbId);
            c.setChunkText(piece);
            c.setChunkIndex(idx++);
            c.setTokenCount(piece.length());
            c.setSourceName(sourceName);
            c.setCreateTime(LocalDateTime.now());
            chunkMapper.insert(c);
            inserted.add(c);
        }
        return inserted;
    }
}
