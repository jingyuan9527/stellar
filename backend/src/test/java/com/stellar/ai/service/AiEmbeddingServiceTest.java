package com.stellar.ai.service;

import com.stellar.ai.langchain4j.LlmModelFactory;
import com.stellar.ai.vo.AiResolvedConfig;
import com.stellar.common.BusinessException;
import com.stellar.infra.ExternalCallLogger;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * {@link AiEmbeddingService} 单测：真实 langchain4j 传输 + 本地 {@link HttpServer} 桩，
 * 覆盖 toVectorLiteral、空输入早退、批量 200 解析（保序）、单条委托、非 200 抛异常。
 */
class AiEmbeddingServiceTest {

    AiModelService aiModelService;
    ExternalCallLogger externalCallLogger;
    LlmModelFactory modelFactory;

    AiEmbeddingService service;

    private HttpServer server;
    private final AtomicInteger serverStatus = new AtomicInteger(200);
    private final AtomicReference<String> serverBody = new AtomicReference<>("{}");

    @BeforeEach
    void setup() throws Exception {
        aiModelService = mock(AiModelService.class);
        externalCallLogger = mock(ExternalCallLogger.class);
        modelFactory = new LlmModelFactory();
        service = new AiEmbeddingService(aiModelService, externalCallLogger, modelFactory);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = serverBody.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(serverStatus.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private AiResolvedConfig embeddingConfig() {
        return new AiResolvedConfig(1L, 2L, "http://127.0.0.1:" + server.getAddress().getPort(), "key", "emb-model", "EMBEDDING");
    }

    private void stub(int status, String body) {
        serverStatus.set(status);
        serverBody.set(body);
    }

    @Test
    void toVectorLiteral_正常拼接() {
        assertEquals("[1.0,2.0,3.0]", service.toVectorLiteral(new float[]{1.0f, 2.0f, 3.0f}));
    }

    @Test
    void embedBatch_空输入_早退不请求() {
        List<float[]> r = service.embedBatch(List.of(), 1L);
        assertTrue(r.isEmpty());
        verify(externalCallLogger, never()).success(any(), any(), any(), anyLong());
    }

    @Test
    void embedBatch_200_按index解析向量_保序() throws Exception {
        when(aiModelService.resolveConfig(anyLong())).thenReturn(embeddingConfig());
        stub(200, "{\"object\":\"list\",\"model\":\"emb-model\","
                + "\"data\":[{\"object\":\"embedding\",\"index\":0,\"embedding\":[0.1,0.2,0.3]},"
                + "{\"object\":\"embedding\",\"index\":1,\"embedding\":[0.4,0.5,0.6]}],"
                + "\"usage\":{\"prompt_tokens\":2,\"total_tokens\":2}}");

        List<float[]> r = service.embedBatch(List.of("hello", "world"), 1L);

        assertEquals(2, r.size());
        assertEquals(3, r.get(0).length);
        assertEquals(0.1f, r.get(0)[0]);
        assertEquals(0.4f, r.get(1)[0]);
    }

    @Test
    void embed_单条委托embedBatch() throws Exception {
        when(aiModelService.resolveDefaultConfig("EMBEDDING")).thenReturn(embeddingConfig());
        stub(200, "{\"object\":\"list\",\"model\":\"emb-model\","
                + "\"data\":[{\"object\":\"embedding\",\"index\":0,\"embedding\":[0.5]}],"
                + "\"usage\":{\"prompt_tokens\":1,\"total_tokens\":1}}");

        float[] v = service.embed("hi", null);
        assertEquals(1, v.length);
    }

    @Test
    void embedBatch_非200_抛BusinessException() throws Exception {
        when(aiModelService.resolveConfig(anyLong())).thenReturn(embeddingConfig());
        stub(500, "{\"error\":{\"message\":\"boom\"}}");
        assertThrows(BusinessException.class, () -> service.embedBatch(List.of("x"), 1L));
    }
}