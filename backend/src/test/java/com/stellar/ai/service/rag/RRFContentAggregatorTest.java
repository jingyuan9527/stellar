package com.stellar.ai.service.rag;

import dev.langchain4j.rag.content.aggregator.ContentAggregator;
import dev.langchain4j.rag.query.Query;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link RRFContentAggregator} 单测：跨源融合排序、阈值过滤、双源同资料叠分、跨轮复用。
 */
class RRFContentAggregatorTest {

    private RagHit kbChunk(long id) {
        return new RagHit("kb", String.valueOf(id), "kb-text-" + id, "src", null, 0.8);
    }

    private RagHit memosNote(long id) {
        return new RagHit("memos", String.valueOf(id), "memo-text-" + id, "t", "https://m/x", 0.9);
    }

    @Test
    void aggregate_跨源RRF排序_同资料双通道叠分() {
        // 模拟 KB 稠密 [kb1, kb2] + KB 关键词 [kb1, kb3] + 备忘 [memos1]
        List<dev.langchain4j.rag.content.Content> kbDense = RagContentAdapter.toContents(List.of(kbChunk(1), kbChunk(2)));
        List<dev.langchain4j.rag.content.Content> kbKeyword = RagContentAdapter.toContents(List.of(kbChunk(1), kbChunk(3)));
        List<dev.langchain4j.rag.content.Content> memos = RagContentAdapter.toContents(List.of(memosNote(1)));

        Query q = RagContentAdapter.toQuery("q");
        RRFContentAggregator agg = new RRFContentAggregator(0);
        List<dev.langchain4j.rag.content.Content> fused = agg.aggregate(
                Map.<Query, Collection<List<dev.langchain4j.rag.content.Content>>>of(q, List.of(kbDense, kbKeyword, memos)));

        List<RagHit> hits = RagContentAdapter.toHits(fused);
        assertEquals(4, hits.size());
        // kb1: 两通道均 rank1 → 2/61，双源叠分最高
        assertEquals("kb", hits.get(0).source());
        assertEquals("1", hits.get(0).sourceKey());
        assertEquals(2.0 / 61.0, hits.get(0).score(), 1e-9);
    }

    @Test
    void aggregate_阈值过滤底分命中() {
        List<dev.langchain4j.rag.content.Content> one = RagContentAdapter.toContents(List.of(kbChunk(1)));
        Query q = RagContentAdapter.toQuery("q");
        RRFContentAggregator agg = new RRFContentAggregator(0.03);
        // 单源 rank1 融合分 1/61≈0.0164 < 0.03 → 全滤
        List<dev.langchain4j.rag.content.Content> fused = agg.aggregate(
                Map.<Query, Collection<List<dev.langchain4j.rag.content.Content>>>of(q, List.of(one)));
        assertTrue(fused.isEmpty());
    }

    @Test
    void fuse_跨轮重融合_叠加命中分数() {
        // 上轮 [a,b]，本轮 [b,c]：b 双轮命中叠分领先
        List<RagHit> prev = List.of(kbChunk(1), kbChunk(2));
        List<RagHit> fresh = List.of(kbChunk(2), kbChunk(3));
        List<RagHit> fused = RRFContentAggregator.fuse(List.of(prev, fresh), 0);
        assertEquals("2", fused.get(0).sourceKey()); // b: 1/61(prev rank1) + 1/61(fresh rank1) = 2/61
    }

    @Test
    void fuse_阈值非正_不过滤() {
        List<RagHit> one = List.of(kbChunk(1));
        assertEquals(1, RRFContentAggregator.fuse(List.of(one), 0).size());
        assertEquals(1, RRFContentAggregator.fuse(List.of(one), -1).size());
    }
}