package com.stellar.ai.service.rag;

import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.aggregator.ContentAggregator;
import dev.langchain4j.rag.query.Query;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * langchain4j {@link ContentAggregator} 实现：多源 {@link Content} 列表 RRF 融合 + 全局阈值过滤。
 * <p>为什么是 RRF 而非模型打分：检索管线多源（KB/备忘，各含稠密+BM25 通道）召回原生分数不可比，
 * 位次融合归一化更稳（与历史行为一致）；LLM 重排是独立于融合上层的编排步骤（RagSearchService）。
 * <p>阈值在融合结果上统一过滤：rank 融合分低于阈值即淘汰（rank1≈1/61≈0.016，阈值默认 0.03）。
 */
@Slf4j
public class RRFContentAggregator implements ContentAggregator {

    /** RRF 常数（1/(k+rank)：k 越大，排位之间的分数差越小） */
    public static final int RRF_K = 60;

    private final double scoreThreshold;

    public RRFContentAggregator(double scoreThreshold) {
        this.scoreThreshold = scoreThreshold;
    }

    /** 聚合入口：输入为 query→各 retriever 返回的列表集合，输出按 RRF 融合分降序 + 阈值过滤。 */
    @Override
    public List<Content> aggregate(Map<Query, Collection<List<Content>>> input) {
        List<List<Content>> lists = new ArrayList<>();
        for (Collection<List<Content>> collection : input.values()) {
            lists.addAll(collection);
        }
        List<List<RagHit>> hitLists = lists.stream().map(RagContentAdapter::toHits).toList();
        return RagContentAdapter.toContents(fuse(hitLists, scoreThreshold));
    }

    /**
     * RRF 跨源融合（等价历史 rrfFuse+thresholdFilter）：每个命中在各源列表的 rank（1 起）
     * → 融合分 Σ1/(k+rank)；跨源排序归一化，多源召回互不干扰。threshold≤0 不过滤。
     */
    public static List<RagHit> fuse(List<List<RagHit>> lists, double threshold) {
        Map<String, double[]> agg = new LinkedHashMap<>();
        for (List<RagHit> list : lists) {
            int rank = 1;
            for (RagHit hit : list) {
                String key = hit.source() + ":" + hit.sourceKey();
                double[] entry = agg.computeIfAbsent(key, k -> new double[2]);
                entry[0] += 1.0 / (RRF_K + rank);
                entry[1] = hit.score();
                rank++;
            }
        }
        List<Map.Entry<String, double[]>> entries = new ArrayList<>(agg.entrySet());
        entries.sort((a, b) -> Double.compare(b.getValue()[0], a.getValue()[0]));
        List<RagHit> fused = new ArrayList<>(entries.size());
        for (Map.Entry<String, double[]> e : entries) {
            if (threshold > 0 && e.getValue()[0] < threshold) {
                continue;
            }
            RagHit hit = findHit(lists, e.getKey());
            if (hit != null) {
                fused.add(new RagHit(hit.source(), hit.sourceKey(), hit.text(), hit.title(), hit.url(), e.getValue()[0]));
            }
        }
        return fused;
    }

    private static RagHit findHit(List<List<RagHit>> lists, String key) {
        for (List<RagHit> list : lists) {
            for (RagHit hit : list) {
                if ((hit.source() + ":" + hit.sourceKey()).equals(key)) {
                    return hit;
                }
            }
        }
        return null;
    }
}