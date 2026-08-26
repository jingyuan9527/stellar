package com.stellar.memos.service;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.stellar.ai.service.AiEmbeddingService;
import com.stellar.ai.service.vector.RagVectorGateway;
import com.stellar.common.BusinessException;
import com.stellar.memos.entity.MemosNote;
import com.stellar.memos.mapper.MemosNoteMapper;
import com.stellar.memos.vo.MemosJobResultVO;
import com.stellar.system.service.SysSettingService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicBoolean;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link MemosRagService} 单测：搜索余弦 top-k 排序 + 来源链接拼装、rebuild 批量向量化统计。
 * 纯 Mockito 隔离 mapper/embeddingService/sysSettingService。
 */
class MemosRagServiceTest {

    private MemosNoteMapper memosNoteMapper;
    private AiEmbeddingService embeddingService;
    private SysSettingService sysSettingService;
    private MemosRagService service;

    @BeforeAll
    static void registerTableInfo() {
        // LambdaQueryWrapper.select(...) 构建时需解析实体列，纯 Mockito 下手工补元数据
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), ""), MemosNote.class);
    }

    @BeforeEach
    void setUp() {
        memosNoteMapper = mock(MemosNoteMapper.class);
        embeddingService = mock(AiEmbeddingService.class);
        sysSettingService = mock(SysSettingService.class);
        RagVectorGateway vectorGateway = mock(RagVectorGateway.class);
        // 外部向量源未接入场景：search 返回 null（网关契约=回退内存余弦）
        when(vectorGateway.search(any(), any(), any(), anyInt())).thenReturn(null);
        service = new MemosRagService(memosNoteMapper, embeddingService, sysSettingService, vectorGateway);
        when(sysSettingService.get(MemosService.KEY_BASE_URL, "")).thenReturn("https://memo.booksy.cf");
    }

    private MemosNote note(Long id, String uid, String content, String emb) {
        MemosNote n = new MemosNote();
        n.setId(id);
        n.setUid(uid);
        n.setContent(content);
        n.setEmbedding(emb);
        return n;
    }

    @Test
    void search_余弦排序并拼装来源链接() {
        when(embeddingService.embed(eq("q"), eq(null))).thenReturn(new float[]{1f, 0f, 0f});
        when(memosNoteMapper.selectList(any()))
                .thenReturn(List.of(
                        note(1L, "u-a", "标题A\n正文A", "[1.0,0.0,0.0]"),
                        note(2L, "u-b", "标题B", "[0.6,0.8,0.0]"),
                        note(3L, "u-c", "无向量", null)));

        List<MemosRagService.MemoHit> hits = service.search("q", 2);

        assertEquals(2, hits.size());
        assertEquals("u-a", hits.get(0).uid());
        assertEquals("https://memo.booksy.cf/memos/u-a", hits.get(0).url());
        assertEquals("标题A", hits.get(0).title());
        assertEquals("u-b", hits.get(1).uid());
        assertTrue(hits.get(0).score() > hits.get(1).score());
    }

    @Test
    void search_混合维度_跳过不匹配保留可用向量() {
        // 修复点：部分笔记是旧模型维度（不匹配）时，跳过它们继续用匹配维度的笔记检索，不整体返回空
        when(embeddingService.embed(eq("q"), eq(null))).thenReturn(new float[]{1f, 0f, 0f});
        when(memosNoteMapper.selectList(any()))
                .thenReturn(List.of(
                        note(1L, "u-a", "内容A", "[1.0,0.0,0.0]"),
                        note(2L, "u-b", "旧维度内容B", "[1.0,0.0,0.0,0.0]")));

        List<MemosRagService.MemoHit> hits = service.search("q", 4);

        assertEquals(1, hits.size());
        assertEquals("u-a", hits.get(0).uid());
    }

    @Test
    void search_查询向量化失败_返回空() {
        when(embeddingService.embed(any(), any())).thenThrow(new RuntimeException("boom"));
        assertTrue(service.search("q", 4).isEmpty());
    }

    @Test
    void search_全部向量维度不一致_返回空而非垃圾结果() {
        // 修复点：默认 EMBEDDING 模型切换后旧向量维度全不匹配，应返回空提示重建，而非全 0 余弦的任意 top-k
        when(embeddingService.embed(eq("q"), eq(null))).thenReturn(new float[]{1f, 0f, 0f});
        when(memosNoteMapper.selectList(any()))
                .thenReturn(List.of(
                        note(1L, "u-a", "内容A", "[1.0,0.0,0.0,0.0]"),
                        note(2L, "u-b", "内容B", "[1.0,0.0,0.0,0.0]")));

        assertTrue(service.search("q", 4).isEmpty());
    }

    @Test
    void rebuildAll_批量向量化并回填() {
        MemosNote n1 = new MemosNote();
        n1.setId(1L);
        n1.setContent("n1");
        n1.setRemoteDeleted(0);
        MemosNote n2 = new MemosNote();
        n2.setId(2L);
        n2.setContent("n2");
        n2.setRemoteDeleted(0);
        when(memosNoteMapper.selectList(any())).thenReturn(List.of(n1, n2));
        when(embeddingService.embedBatch(any(), any())).thenReturn(List.of(new float[]{1f}, new float[]{2f}));

        MemosJobResultVO vo = service.rebuildAll();

        assertEquals(2, vo.getProcessed());
        assertEquals(2, vo.getSuccess());
        assertEquals(0, vo.getFailed());
        verify(memosNoteMapper).updateEmbedding(eq(1L), any());
    }

    @Test
    void rebuildAll_无存活笔记_返回0() {
        when(memosNoteMapper.selectList(any())).thenReturn(List.of());
        MemosJobResultVO vo = service.rebuildAll();
        assertEquals(0, vo.getProcessed());
        verify(embeddingService, never()).embedBatch(any(), any());
    }

    @Test
    void rebuildAll_并发中_拒绝后到者() {
        // 并发锁生效：已有重建在跑时直接抛异常（防连点重复向量化烧 token）
        ReflectionTestUtils.setField(service, "rebuildLock", new AtomicBoolean(true));
        assertThrows(BusinessException.class, () -> service.rebuildAll());
        verify(memosNoteMapper, never()).selectList(any());
    }

    @Test
    void searchKeyword_BM25精确词召回() {
        when(memosNoteMapper.selectList(any()))
                .thenReturn(List.of(
                        note(1L, "u-a", "部署图床方案：rclone 同步", "[1.0,0.0,0.0]"),
                        note(2L, "u-b", "购物清单", "[1.0,0.0,0.0]")));

        List<MemosRagService.MemoHit> hits = service.searchKeyword("图床", 2);

        // BM25 只命中含"图""床"的笔记 1，笔记 2 不召回
        assertEquals(1, hits.size());
        assertEquals("u-a", hits.get(0).uid());
        assertEquals("https://memo.booksy.cf/memos/u-a", hits.get(0).url());
    }

    @Test
    void embedNoteAsync_单条向量化并清缓存() {
        when(embeddingService.embed(eq("内容"), eq(null))).thenReturn(new float[]{1f, 2f});
        service.embedNoteAsync(9L, "内容");
        verify(memosNoteMapper).updateEmbedding(9L, "[1.0,2.0]");
    }

    @Test
    void embedNoteAsync_空内容_不调embedding() {
        service.embedNoteAsync(9L, "  ");
        verify(embeddingService, never()).embed(any(), any());
    }
}
