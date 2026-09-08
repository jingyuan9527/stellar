package com.stellar.ai.service.vector;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link RagVectorGateway} 单测：读降级语义（未启用/失败→null 回退内存）、写静默吞异常、
 * 标准字段注入与跨维度过滤删除、多 provider 路由（同一时刻仅一个 enabled）。
 */
class RagVectorGatewayTest {

    private ExternalVectorStore store;
    private RagVectorGateway gateway;

    @BeforeEach
    void setUp() {
        store = mock(ExternalVectorStore.class);
        when(store.enabled()).thenReturn(true);
        gateway = new RagVectorGateway(List.of(store));
    }

    private ScoredVectorPoint hit(String key, double score) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("text", "内容");
        return new ScoredVectorPoint(key, score, payload);
    }

    @Test
    void search_外部未启用返回null走内存回退() {
        when(store.enabled()).thenReturn(false);
        assertNull(gateway.search("kb", 1L, new float[]{1f}, 4));
        verify(store, never()).search(anyString(), any(), anyInt(), any());
    }

    @Test
    void search_集合未创建视为未就绪回退内存() {
        when(store.collectionExists(anyString())).thenReturn(false);
        assertNull(gateway.search("kb", 1L, new float[]{1f, 2f}, 4));
        verify(store, never()).search(anyString(), any(), anyInt(), any());
    }

    @Test
    void search_查询向量为空直接回退() {
        assertNull(gateway.search("kb", 1L, null, 4));
    }

    @Test
    void search_外部失败返回null不抛出() {
        when(store.collectionExists(anyString())).thenReturn(true);
        when(store.search(anyString(), any(), anyInt(), any()))
                .thenThrow(new RuntimeException("connection refused"));
        assertNull(gateway.search("kb", 1L, new float[]{1f, 2f}, 4));
    }

    @Test
    void search_命中按维度集合过滤来源() {
        when(store.collectionExists(anyString())).thenReturn(true);
        when(store.search(anyString(), any(), anyInt(), any()))
                .thenReturn(List.of(hit("kb:11", 0.9)));
        List<ScoredVectorPoint> hits = gateway.search("kb", 1L, new float[]{1f, 2f}, 4);
        assertEquals(1, hits.size());
        assertEquals("kb:11", hits.get(0).pointKey());
        // 集合名按维度隔离 + 过滤条件带 source_type/source_key
        verify(store).search(eq("stellar_kb_2"), any(), eq(4),
                eq(Map.of("source_type", "kb", "source_key", 1L)));
    }

    @Test
    void upsertBatchQuietly_注入标准payload并写入() {
        Map<String, Object> payload = new HashMap<>();
        payload.put("text", "A");
        gateway.upsertBatchQuietly("kb", 5L, List.of("kb:1"),
                List.of(new float[]{1f}), List.of(payload));
        @SuppressWarnings("unchecked")
        List<VectorPoint> points = argumentCaptor();
        assertEquals(1, points.size());
        assertEquals("kb:1", points.get(0).pointKey());
        assertEquals("kb", points.get(0).payload().get("source_type"));
        assertEquals(5L, points.get(0).payload().get("source_key"));
        assertEquals("A", points.get(0).payload().get("text"));
    }

    @SuppressWarnings("unchecked")
    private List<VectorPoint> argumentCaptor() {
        org.mockito.ArgumentCaptor<List<VectorPoint>> captor =
                org.mockito.ArgumentCaptor.forClass((Class) List.class);
        verify(store).upsertBatch(anyString(), captor.capture());
        return captor.getValue();
    }

    @Test
    void upsertBatchQuietly_外部未启用不写() {
        when(store.enabled()).thenReturn(false);
        gateway.upsertBatchQuietly("kb", 5L, List.of("kb:1"),
                List.of(new float[]{1f}), List.of(new HashMap<>()));
        verify(store, never()).upsertBatch(anyString(), anyList());
    }

    @Test
    void upsertBatchQuietly_写失败吞异常不影响主流程() {
        doThrow(new RuntimeException("boom")).when(store)
                .upsertBatch(anyString(), anyList());
        gateway.upsertBatchQuietly("kb", 5L, List.of("kb:1"),
                List.of(new float[]{1f}), List.of(new HashMap<>()));
        verify(store).upsertBatch(anyString(), anyList());
    }

    @Test
    void deleteByFilterQuietly_跨全部自有集合删除() {
        when(store.listCollections())
                .thenReturn(List.of("stellar_kb_1024", "stellar_memos_768", "other_app"));
        Map<String, Object> filter = Map.of("source_type", "kb", "source_key", 3L);
        gateway.deleteByFilterQuietly(filter);
        verify(store).deleteByFilter("stellar_kb_1024", filter);
        verify(store).deleteByFilter("stellar_memos_768", filter);
        verify(store, never()).deleteByFilter(eq("other_app"), any());
    }

    @Test
    void deletePointQuietly_单点按pointKey过滤() {
        when(store.listCollections()).thenReturn(List.of("stellar_kb_1024"));
        gateway.deletePointQuietly("kb:9");
        verify(store).deleteByFilter(eq("stellar_kb_1024"),
                eq(Map.of("point_key", "kb:9")));
    }

    @Test
    void 多provider仅路由到enabled的那个() {
        ExternalVectorStore other = mock(ExternalVectorStore.class);
        when(other.enabled()).thenReturn(false);
        when(store.listCollections()).thenReturn(List.of("stellar_kb_1024"));
        RagVectorGateway multi = new RagVectorGateway(List.of(other, store));
        multi.deletePointQuietly("kb:9");
        verify(store).deleteByFilter(eq("stellar_kb_1024"), eq(Map.of("point_key", "kb:9")));
        verify(other, never()).deleteByFilter(anyString(), any());
    }

    @Test
    void pingQuietly_未启用返回false() {
        when(store.enabled()).thenReturn(false);
        assertEquals(false, gateway.pingQuietly());
        verify(store, never()).ping();
    }

    @Test
    void upsertBatchQuietly_未启用时activeStore为null不抛() {
        when(store.enabled()).thenReturn(false);
        gateway.upsertBatchQuietly("kb", 5L, List.of("kb:1"),
                List.of(new float[]{1f}), List.of(new HashMap<>()));
        verify(store, never()).upsertBatch(anyString(), anyList());
    }
}