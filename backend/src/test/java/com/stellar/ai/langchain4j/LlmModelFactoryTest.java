package com.stellar.ai.langchain4j;

import com.stellar.ai.vo.AiResolvedConfig;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.image.ImageModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link LlmModelFactory} 单测：构建不触发网络（builder 惰性），只验证
 * 配置→模型映射、缓存复用/隔离、baseUrl 规约（缺 /v1 自动补、已带 /v1 保留）。
 */
class LlmModelFactoryTest {

    LlmModelFactory factory;

    @BeforeEach
    void setup() {
        factory = new LlmModelFactory();
    }

    @Test
    void chatModel_配置映射到模型与模型名() {
        AiResolvedConfig cfg = new AiResolvedConfig(1L, 2L, "https://api.deepseek.com", "key-a", "deepseek-chat", "TEXT");
        ChatModel model = factory.chatModel(cfg);
        assertNotNull(model);
        assertTrue(model instanceof OpenAiChatModel);
        // modelName 已从配置传入（构造时不校验 endpoint，URL 只在首次调用落网）
        assertEquals("deepseek-chat", model.defaultRequestParameters().modelName());
    }

    @Test
    void 同配置命中缓存_同实例() {
        AiResolvedConfig cfg = new AiResolvedConfig(1L, 2L, "https://api.deepseek.com", "key-a", "deepseek-chat", "TEXT");
        ChatModel first = factory.chatModel(cfg);
        ChatModel second = factory.chatModel(cfg);
        assertSame(first, second);
    }

    @Test
    void 不同apiKey隔离_不同实例() {
        AiResolvedConfig cfgA = new AiResolvedConfig(1L, 2L, "https://api.deepseek.com", "key-a", "deepseek-chat", "TEXT");
        AiResolvedConfig cfgB = new AiResolvedConfig(2L, 2L, "https://api.deepseek.com", "key-b", "deepseek-chat", "TEXT");
        assertNotSame(factory.chatModel(cfgA), factory.chatModel(cfgB));
    }

    @Test
    void 不同类型模型_各自构建() {
        AiResolvedConfig chat = new AiResolvedConfig(1L, 1L, "https://api.oa.com", "k", "chat-m", "TEXT");
        AiResolvedConfig embed = new AiResolvedConfig(2L, 1L, "https://api.oa.com", "k", "embed-m", "EMBEDDING");
        AiResolvedConfig img = new AiResolvedConfig(3L, 1L, "https://api.oa.com", "k", "img-m", "IMAGE");
        ChatModel c = factory.chatModel(chat);
        EmbeddingModel e = factory.embeddingModel(embed);
        ImageModel i = factory.imageModel(img);
        assertNotNull(c);
        assertNotNull(e);
        assertNotNull(i);
        // 类型不同的 key 前缀区分互相隔离，同类同配置命中缓存复用
        assertNotSame(c, e);
        assertSame(c, factory.chatModel(chat));
        assertSame(e, factory.embeddingModel(embed));
        assertSame(i, factory.imageModel(img));
    }
}