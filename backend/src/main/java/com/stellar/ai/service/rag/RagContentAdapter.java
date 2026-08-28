package com.stellar.ai.service.rag;

import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.ContentMetadata;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * {@link RagHit} ↔ langchain4j {@link Content} 双向适配 + {@link ContentRetriever} 工厂。
 * <p>为什么保留 RagHit 为内部货币：上游（KB/备忘）与下游（system 注入）都直接消费 RagHit，
 * langchain4j RAG SPI 只在检索/融合边界介入；source/score 等自定字段经 TextSegment.Metadata
 * 与 ContentMetadata.SCORE 携带，避免给 langchain4j Content 语义捅私有字段。
 */
public final class RagContentAdapter {

    private RagContentAdapter() {
    }

    /** TextSegment 元数据键（存储 RRF 融合需要还原的归属/溯源字段）。 */
    public static final String META_SOURCE = "source";
    public static final String META_SOURCE_KEY = "source_key";
    public static final String META_TITLE = "title";
    public static final String META_URL = "url";

    public static Query toQuery(String text) {
        return Query.from(text);
    }

    public static List<Content> toContents(List<RagHit> hits) {
        List<Content> result = new ArrayList<>(hits.size());
        for (RagHit hit : hits) {
            result.add(toContent(hit));
        }
        return result;
    }

    public static Content toContent(RagHit hit) {
        Map<String, Object> meta = new HashMap<>(4);
        meta.put(META_SOURCE, hit.source());
        meta.put(META_SOURCE_KEY, hit.sourceKey());
        if (hit.title() != null) {
            meta.put(META_TITLE, hit.title());
        }
        if (hit.url() != null) {
            meta.put(META_URL, hit.url());
        }
        return Content.from(TextSegment.from(hit.text(), Metadata.from(meta)),
                Map.of(ContentMetadata.SCORE, hit.score()));
    }

    public static List<RagHit> toHits(List<Content> contents) {
        List<RagHit> result = new ArrayList<>(contents.size());
        for (Content content : contents) {
            result.add(toHit(content));
        }
        return result;
    }

    public static RagHit toHit(Content content) {
        TextSegment seg = content.textSegment();
        Map<String, Object> meta = seg.metadata().toMap();
        Object score = content.metadata().get(ContentMetadata.SCORE);
        return new RagHit(
                asString(meta, META_SOURCE),
                asString(meta, META_SOURCE_KEY),
                seg.text() == null ? "" : seg.text(),
                asString(meta, META_TITLE),
                asString(meta, META_URL),
                score instanceof Number n ? n.doubleValue() : 0.0);
    }

    /** 用 {@code 检索函数→ContentRetriever}：封装路径下的 list-RagHit 线性映射，避免为每源写实体类。 */
    public static ContentRetriever retriever(Function<Query, List<RagHit>> fetch) {
        return query -> toContents(fetch.apply(query));
    }

    private static String asString(Map<String, Object> meta, String key) {
        Object v = meta.get(key);
        return v == null ? "" : String.valueOf(v);
    }
}