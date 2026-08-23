package com.stellar.ai.service.rag;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;

import java.time.Duration;
import java.util.List;
import java.util.function.Function;

/**
 * RAG 双通道检索缓存骨架：稠密向量条目缓存 + BM25 倒排索引缓存，同源同序（docIndex 对齐条目列表下标）。
 * <p>{@code get(k, loader)} 原子单飞加载（并发仅一次查库、不持锁），加载时同步构建 BM25 索引；
 * {@code invalidate} 同时清两套缓存。知识库分块与备忘笔记两个检索源共用，
 * 第三个知识源接入时复用本骨架即可获得一致的缓存/失效语义。
 */
public class RagIndexCache<K, T> {

    private final Cache<K, List<T>> dataCache;
    private final Cache<K, Bm25Index> bm25Cache;
    private final Function<T, String> textFn;

    /**
     * @param maxEntries 最大缓存条目数（按 key 计），带驱逐防 OOM
     * @param ttl        条目过期时长
     * @param textFn     从条目提取 BM25 分词文本的函数
     */
    public RagIndexCache(int maxEntries, Duration ttl, Function<T, String> textFn) {
        this.textFn = textFn;
        this.dataCache = Caffeine.newBuilder().maximumSize(maxEntries).expireAfterWrite(ttl).build();
        this.bm25Cache = Caffeine.newBuilder().maximumSize(maxEntries).expireAfterWrite(ttl).build();
    }

    /** 原子单飞加载全量条目，并同步构建 BM25 索引（与条目列表同序）。 */
    public List<T> get(K key, Function<K, List<T>> loader) {
        return dataCache.get(key, k -> {
            List<T> items = loader.apply(k);
            bm25Cache.put(k, Bm25Index.build(items.stream().map(textFn).toList()));
            return List.copyOf(items);
        });
    }

    /** BM25 关键词检索用索引：随 {@link #get} 加载已就绪，缓存被逐出后按当前条目重建。 */
    public Bm25Index bm25Index(K key, List<T> items) {
        return bm25Cache.get(key, k -> Bm25Index.build(items.stream().map(textFn).toList()));
    }

    /** 数据变更后失效该 key 的向量与 BM25 两套缓存（仅本地；跨实例广播由调用方决定时机）。 */
    public void invalidate(K key) {
        dataCache.invalidate(key);
        bm25Cache.invalidate(key);
    }
}
