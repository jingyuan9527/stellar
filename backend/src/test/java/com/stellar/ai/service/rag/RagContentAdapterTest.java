package com.stellar.ai.service.rag;

import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link RagContentAdapter} 单测：Content↔RagHit 往返不丢字段（source/sourceKey/title/url/score），
 * retriever 工厂按查询文本分发。
 */
class RagContentAdapterTest {

    private RagHit sample() {
        return new RagHit("memos", "7", "备忘正文", "标题", "https://m/7", 0.42);
    }

    @Test
    void toContent往返_字段无损() {
        RagHit hit = sample();
        Content content = RagContentAdapter.toContent(hit);
        RagHit back = RagContentAdapter.toHit(content);
        assertEquals(hit.source(), back.source());
        assertEquals(hit.sourceKey(), back.sourceKey());
        assertEquals(hit.text(), back.text());
        assertEquals(hit.title(), back.title());
        assertEquals(hit.url(), back.url());
        assertEquals(hit.score(), back.score(), 1e-9);
    }

    @Test
    void toHits批量_保序() {
        List<RagHit> hits = List.of(sample(), new RagHit("kb", "9", "x", null, null, 0.1));
        List<dev.langchain4j.rag.content.Content> contents = RagContentAdapter.toContents(hits);
        List<RagHit> back = RagContentAdapter.toHits(contents);
        assertEquals(2, back.size());
        assertEquals("kb", back.get(1).source());
        // title/url 可空回退空串
        assertEquals("", back.get(1).title());
    }

    @Test
    void retriever工厂_收到查询文本并返回Content() {
        ContentRetriever retriever = RagContentAdapter.retriever(
                q -> q.text().equals("hello") ? List.of(sample()) : List.of());
        List<Content> contents = retriever.retrieve(new Query("hello"));
        assertEquals(1, contents.size());
        assertEquals("备忘正文", contents.get(0).textSegment().text());
    }
}