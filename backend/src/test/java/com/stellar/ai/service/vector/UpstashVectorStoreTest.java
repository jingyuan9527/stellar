package com.stellar.ai.service.vector;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link UpstashVectorStore} 纯逻辑单测：metadata 过滤表达式生成与维度后缀解析
 * （REST 请求经 SharedHttpClient 静态客户端，不在此处做网络测试）。
 */
class UpstashVectorStoreTest {

    @Test
    void 过滤表达式_字符串加引号转义() {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("source_type", "kb");
        assertEquals("source_type = \"kb\"", UpstashVectorStore.filterExpression(filter));
    }

    @Test
    void 过滤表达式_数字裸写_布尔裸写() {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("source_key", 12L);
        filter.put("point_key", "kb:12");
        assertEquals("source_key = 12 AND point_key = \"kb:12\"",
                UpstashVectorStore.filterExpression(filter));
    }

    @Test
    void 过滤表达式_字符串内引号转义() {
        Map<String, Object> filter = Map.of("source_type", "kb\"x\\y");
        assertEquals("source_type = \"kb\\\"x\\\\y\"", UpstashVectorStore.filterExpression(filter));
    }

    @Test
    void 过滤表达式_空map返回空串() {
        assertEquals("", UpstashVectorStore.filterExpression(Map.of()));
    }

    @Test
    void 过滤表达式_多条件AND连接() {
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("source_type", "memos");
        filter.put("source_key", 0L);
        assertEquals("source_type = \"memos\" AND source_key = 0",
                UpstashVectorStore.filterExpression(filter));
    }

    @Test
    void listCollections_单索引返回伪集合名() {
        assertEquals(List.of("stellar_upstash"), new UpstashVectorStore(null, null).listCollections());
    }

    @Test
    void collectionExists_非法集合名返回false() {
        // 集合名无维度后缀：解析失败不抛异常，直接视为未就绪
        UpstashVectorStore store = new UpstashVectorStore(null, null);
        assertEquals(false, store.collectionExists("stellar_upstash"));
        assertEquals(false, store.collectionExists("stellar_kb_abc"));
    }

    @Test
    void upstash_config_url非法拒绝() {
        assertThrows(IllegalArgumentException.class, () -> new UpstashConfig("http://demo.upstash.io", null));
        assertThrows(IllegalArgumentException.class, () -> new UpstashConfig("https://evil.com", null));
        assertThrows(IllegalArgumentException.class, () -> new UpstashConfig("https://demo.upstash.io/upsert", null));
        assertThrows(IllegalArgumentException.class, () -> new UpstashConfig("https://user:pass@demo.upstash.io", null));
        assertThrows(IllegalArgumentException.class, () -> new UpstashConfig("", null));
    }

    @Test
    void upstash_config_url合法通过() {
        UpstashConfig cfg = new UpstashConfig("https://demo-abc123.upstash.io/", null);
        assertEquals("https://demo-abc123.upstash.io", cfg.baseUrl());
    }
}