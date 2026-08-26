package com.stellar.ai.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.stellar.ai.entity.AiKnowledgeBase;
import com.stellar.ai.entity.AiKnowledgeChunk;
import com.stellar.ai.mapper.AiKnowledgeBaseMapper;
import com.stellar.ai.mapper.AiKnowledgeChunkMapper;
import com.stellar.ai.service.vector.RagVectorGateway;
import com.stellar.common.BusinessException;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * {@link KbSearchService} 单测：稠密余弦排序与 topK 截断、BM25 关键词召回、降级分支。
 * 纯 Mockito 隔离 mapper/embeddingService，不启动 Spring。
 */
class KbSearchServiceTest {

    private AiKnowledgeBaseMapper kbMapper;
    private AiKnowledgeChunkMapper chunkMapper;
    private AiEmbeddingService embeddingService;
    private KbSearchService service;

    @BeforeAll
    static void registerTableInfo() {
        // LambdaQueryWrapper.select(...) 构建时需解析实体列，纯 Mockito 下手工补元数据
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), AiKnowledgeChunk.class);
    }

    @BeforeEach
    void setUp() {
        kbMapper = mock(AiKnowledgeBaseMapper.class);
        chunkMapper = mock(AiKnowledgeChunkMapper.class);
        embeddingService = mock(AiEmbeddingService.class);
        RagVectorGateway vectorGateway = mock(RagVectorGateway.class);
        // 外部向量源未接入场景：search 返回 null（网关契约=回退内存余弦）
        when(vectorGateway.search(any(), any(), any(), anyInt())).thenReturn(null);
        service = new KbSearchService(kbMapper, chunkMapper, embeddingService, vectorGateway);
    }

    private AiKnowledgeBase kb(Long id, Long modelId) {
        AiKnowledgeBase kb = new AiKnowledgeBase();
        kb.setId(id);
        kb.setEmbeddingModelId(modelId);
        return kb;
    }

    private AiKnowledgeChunk chunk(Long id, String text, String embedding) {
        AiKnowledgeChunk c = new AiKnowledgeChunk();
        c.setId(id);
        c.setChunkText(text);
        c.setSourceName("src");
        c.setEmbedding(embedding);
        return c;
    }

    @Test
    void search_按余弦相似度排序并受topK截断() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 10L));
        when(embeddingService.embed("q", 10L)).thenReturn(new float[]{1f, 0f, 0f});
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(100L, "A", "[1.0,0.0,0.0]"),
                chunk(101L, "B", "[0.0,1.0,0.0]"),
                chunk(102L, "C", null))); // 无向量，应被过滤

        List<KbSearchService.ScoredChunk> hits = service.searchDetailed(1L, "q", 2);

        assertEquals(List.of("A", "B"), hits.stream().map(KbSearchService.ScoredChunk::text).toList());
    }

    @Test
    void search_查询向量化失败_返回空() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 10L));
        when(embeddingService.embed(any(), any())).thenThrow(new RuntimeException("boom"));

        assertTrue(service.searchDetailed(1L, "q", 4).isEmpty());
    }

    @Test
    void search_无分块_返回空() {
        when(kbMapper.selectById(1L)).thenReturn(kb(1L, 10L));
        when(embeddingService.embed(any(), any())).thenReturn(new float[]{1f, 0f, 0f});
        when(chunkMapper.selectList(any())).thenReturn(List.of());

        assertTrue(service.searchDetailed(1L, "q", 4).isEmpty());
    }

    @Test
    void search_知识库不存在_抛异常() {
        when(kbMapper.selectById(99L)).thenReturn(null);
        assertThrows(BusinessException.class, () -> service.searchDetailed(99L, "q", 4));
    }

    @Test
    void searchDetailedWithVector_共享向量_混合维度跳过不匹配() {
        // RAG 管线共享 query 向量场景：不重复向量化；旧维度分块被跳过、可用维度保留
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(100L, "A", "[1.0,0.0,0.0]"),
                chunk(101L, "B", "[1.0,0.0,0.0,0.0]")));

        List<KbSearchService.ScoredChunk> hits =
                service.searchDetailedWithVector(kb(1L, 10L), new float[]{1f, 0f, 0f}, 4);

        assertEquals(1, hits.size());
        assertEquals("A", hits.get(0).text());
    }

    @Test
    void searchDetailedKeyword_BM25关键词召回() {
        when(chunkMapper.selectList(any())).thenReturn(List.of(
                chunk(100L, "部署图床方案：rclone 同步", "[1.0,0.0,0.0]"),
                chunk(101L, "购物清单", "[1.0,0.0,0.0]")));

        List<KbSearchService.ScoredChunk> hits =
                service.searchDetailedKeywordWith(kb(1L, 10L), "图床", 2);

        assertEquals(1, hits.size());
        assertEquals(100L, hits.get(0).chunkId());
    }
}
