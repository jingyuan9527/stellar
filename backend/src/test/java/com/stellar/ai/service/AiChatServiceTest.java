package com.stellar.ai.service;

import cn.dev33.satoken.stp.StpUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.ai.dto.ChatRequest;
import com.stellar.ai.langchain4j.LlmModelFactory;
import com.stellar.ai.vo.AiResolvedConfig;
import com.stellar.common.BusinessException;
import com.stellar.infra.ExternalCallLogger;
import com.sun.net.httpserver.HttpServer;
import com.stellar.test.ReflectUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * AiChatService 单元测试：确定性同步路径与纯逻辑 helper。
 * <p>传输走真实 langchain4j（{@link LlmModelFactory}）+ 本地 {@link HttpServer} 桩，
 * 不依赖 mock HTTP；覆盖 chatCompletion（成功-usage / 成功-估算 / 非200 / 按 modelId 委托）、
 * currentSubject、resolveConfig 三分支、displayChatUrl、truncate、isClientDisconnect、估算。
 * parseUsage 已迁 {@link com.stellar.ai.langchain4j.AiToolMapperTest}。
 */
class AiChatServiceTest {

    private AiModelService aiModelService;
    private ObjectMapper objectMapper;
    private SysAiUsageService sysAiUsageService;
    private AiTaskService aiTaskService;
    private AiChatToolService aiChatToolService;
    private ExternalCallLogger externalCallLogger;
    private AiUsageRecorder aiUsageRecorder;
    private LlmModelFactory modelFactory;
    private AiChatService service;

    private HttpServer server;
    private final AtomicInteger serverStatus = new AtomicInteger(200);
    private final AtomicReference<String> serverBody = new AtomicReference<>("{}");

    @BeforeEach
    void setUp() throws Exception {
        aiModelService = mock(AiModelService.class);
        objectMapper = new ObjectMapper();
        sysAiUsageService = mock(SysAiUsageService.class);
        aiTaskService = mock(AiTaskService.class);
        aiChatToolService = mock(AiChatToolService.class);
        externalCallLogger = mock(ExternalCallLogger.class);
        aiUsageRecorder = new AiUsageRecorder(sysAiUsageService, aiTaskService);
        modelFactory = new LlmModelFactory();
        service = new AiChatService(aiModelService, objectMapper, aiUsageRecorder,
                aiChatToolService, externalCallLogger, modelFactory);

        // 本地 HTTP 桩：langchain4j 真实走 JDK HttpClient 到这里，路径 /v1/chat/completions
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

    /** 指向本地桩的 TEXT 配置。 */
    private AiResolvedConfig localConfig(Long modelId, Long providerId, String model) {
        return new AiResolvedConfig(modelId, providerId, "http://127.0.0.1:" + server.getAddress().getPort(),
                "k", model, "TEXT");
    }

    private void stub(int status, String body) {
        serverStatus.set(status);
        serverBody.set(body);
    }

    // ===== 同步非流式 chatCompletion =====

    @Test
    void chatCompletion_成功_返回内容并记usage() throws Exception {
        AiResolvedConfig cfg = localConfig(null, 9L, "gpt-4");
        when(aiModelService.resolveDefaultConfig("TEXT")).thenReturn(cfg);
        stub(200, "{\"id\":\"c\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"gpt-4\","
                + "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"你好\"},"
                + "\"finish_reason\":\"stop\"}],"
                + "\"usage\":{\"prompt_tokens\":1,\"completion_tokens\":2,\"total_tokens\":3}}");

        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(() -> StpUtil.getLoginIdAsString()).thenReturn("42");

            String result = service.chatCompletion("hello");

            assertEquals("你好", result);
            ArgumentCaptor<String> sourceCap = ArgumentCaptor.forClass(String.class);
            verify(sysAiUsageService).record(eq("account"), eq("42"), eq(9L), eq("gpt-4"), eq("TEXT"),
                    anyInt(), anyInt(), anyInt(), sourceCap.capture());
            assertEquals("usage", sourceCap.getValue());
        }
    }

    @Test
    void chatCompletion_无usage_走估算() throws Exception {
        AiResolvedConfig cfg = localConfig(null, 9L, "gpt-4");
        when(aiModelService.resolveDefaultConfig("TEXT")).thenReturn(cfg);
        // 无 usage → 走 estimateTokens 兜底
        stub(200, "{\"id\":\"c\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"gpt-4\","
                + "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"你好\"},"
                + "\"finish_reason\":\"stop\"}]}");

        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(() -> StpUtil.getLoginIdAsString()).thenReturn("42");

            String result = service.chatCompletion("hello world");

            assertEquals("你好", result);
            ArgumentCaptor<Integer> totalCap = ArgumentCaptor.forClass(Integer.class);
            ArgumentCaptor<String> sourceCap = ArgumentCaptor.forClass(String.class);
            verify(sysAiUsageService).record(eq("account"), eq("42"), eq(9L), eq("gpt-4"), eq("TEXT"),
                    anyInt(), anyInt(), totalCap.capture(), sourceCap.capture());
            assertEquals("estimate", sourceCap.getValue());
            // prompt "hello world" 拉丁→ceil(10/4)=3；result "你好" CJK→ceil(2/1.5)=2；total=5
            assertEquals(5, totalCap.getValue().intValue());
        }
    }

    @Test
    void chatCompletion_非200_抛BusinessException_不落历史() throws Exception {
        AiResolvedConfig cfg = localConfig(null, 9L, "gpt-4");
        when(aiModelService.resolveDefaultConfig("TEXT")).thenReturn(cfg);
        stub(500, "{\"error\":{\"message\":\"boom\"}}");

        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(() -> StpUtil.getLoginIdAsString()).thenReturn("42");

            assertThrows(BusinessException.class, () -> service.chatCompletion("hi"));
            verify(aiTaskService, never()).record(any());
        }
    }

    @Test
    void chatCompletion_带modelId_委托resolveConfig() throws Exception {
        AiResolvedConfig cfg = localConfig(7L, 2L, "gpt-4o");
        when(aiModelService.resolveConfig(7L)).thenReturn(cfg);
        stub(200, "{\"id\":\"c\",\"object\":\"chat.completion\",\"created\":1,\"model\":\"gpt-4o\","
                + "\"choices\":[{\"index\":0,\"message\":{\"role\":\"assistant\",\"content\":\"ok\"},"
                + "\"finish_reason\":\"stop\"}]}");

        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(() -> StpUtil.getLoginIdAsString()).thenReturn("1");

            String result = service.chatCompletion(7L, "prompt");

            assertEquals("ok", result);
            verify(aiModelService).resolveConfig(7L);
        }
    }

    // ===== currentSubject =====

    @Test
    void currentSubject_登录态_返回account主体() throws Exception {
        try (var stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::isLogin).thenReturn(true);
            stp.when(() -> StpUtil.getLoginIdAsString()).thenReturn("42");

            Object subject = invoke("currentSubject", new Class[]{});
            Method typeM = subject.getClass().getMethod("type");
            Method idM = subject.getClass().getMethod("id");
            assertEquals("account", typeM.invoke(subject));
            assertEquals("42", idM.invoke(subject));
        }
    }

    // ===== resolveConfig 三分支 =====

    @Test
    void resolveConfig_自带key齐全_返回临时配置() throws Exception {
        InetAddress publicIp = InetAddress.getByAddress("example.com", new byte[]{8, 8, 8, 8});
        try (var inet = mockStatic(InetAddress.class)) {
            inet.when(() -> InetAddress.getAllByName("example.com"))
                    .thenReturn(new InetAddress[]{publicIp});

            ChatRequest req = new ChatRequest();
            req.setEndpoint("https://example.com/");
            req.setApiKey("k");
            req.setModel("my-model");

            AiResolvedConfig cfg = (AiResolvedConfig) invoke("resolveConfig",
                    new Class[]{ChatRequest.class}, req);
            assertNull(cfg.providerId());
            assertEquals("TEXT", cfg.modelType());
            assertEquals("my-model", cfg.model());
            assertEquals("https://example.com", cfg.endpoint());
        }
    }

    @Test
    void resolveConfig_仅modelId_委托resolveConfig() throws Exception {
        AiResolvedConfig expected = new AiResolvedConfig(5L, 2L, "https://p.com", "k", "m", "TEXT");
        when(aiModelService.resolveConfig(5L)).thenReturn(expected);

        ChatRequest req = new ChatRequest();
        req.setModelId(5L);

        assertSame(expected, invoke("resolveConfig", new Class[]{ChatRequest.class}, req));
        verify(aiModelService).resolveConfig(5L);
    }

    @Test
    void resolveConfig_均无_委托默认TEXT() throws Exception {
        AiResolvedConfig def = new AiResolvedConfig(null, 9L, "https://d.com", "k", "gpt", "TEXT");
        when(aiModelService.resolveDefaultConfig("TEXT")).thenReturn(def);

        ChatRequest req = new ChatRequest();

        assertSame(def, invoke("resolveConfig", new Class[]{ChatRequest.class}, req));
        verify(aiModelService).resolveDefaultConfig("TEXT");
    }

    // ===== displayChatUrl（旧 OpenAiHttpChatClient.chatCompletionsUrl 对应物）=====

    @Test
    void displayChatUrl_去尾斜杠拼v1路径() throws Exception {
        Method m = AiChatService.class.getDeclaredMethod("displayChatUrl", AiResolvedConfig.class);
        m.setAccessible(true);
        AiResolvedConfig cfg = new AiResolvedConfig(1L, 1L, "https://api.openai.com/", "k", "gpt", "TEXT");
        assertEquals("https://api.openai.com/v1/chat/completions", m.invoke(null, cfg));

        AiResolvedConfig withV1 = new AiResolvedConfig(2L, 1L, "https://x.com/v1", "k", "m", "TEXT");
        assertEquals("https://x.com/v1/chat/completions", m.invoke(null, withV1));
    }

    // ===== estimateTokens（AiUsageRecorder）=====

    @Test
    void estimateTokens_空文本返回0() {
        assertEquals(0, aiUsageRecorder.estimateTokens(null));
        assertEquals(0, aiUsageRecorder.estimateTokens(""));
    }

    @Test
    void estimateTokens_纯CJK按15字符每token() {
        // 4 CJK → ceil(4/1.5 + 0)=3
        assertEquals(3, aiUsageRecorder.estimateTokens("你好世界"));
    }

    @Test
    void estimateTokens_混合中英() {
        // "hi你好": cjk=2→2/1.5=1.333, latin=2→2/4=0.5, 先求和再 ceil(1.833)=2
        assertEquals(2, aiUsageRecorder.estimateTokens("hi你好"));
    }

    // ===== truncate (static) =====

    @Test
    void truncate_null返回空串() throws Exception {
        Method m = AiChatService.class.getDeclaredMethod("truncate", String.class, int.class);
        m.setAccessible(true);
        assertEquals("", m.invoke(null, (String) null, 200));
    }

    @Test
    void truncate_超长截断加省略号() throws Exception {
        Method m = AiChatService.class.getDeclaredMethod("truncate", String.class, int.class);
        m.setAccessible(true);
        String longStr = "x".repeat(250);
        Object r = m.invoke(null, longStr, 200);
        assertTrue(((String) r).endsWith("..."));
        assertEquals(203, ((String) r).length());
    }

    // ===== isClientDisconnect =====

    @Test
    void isClientDisconnect_各类断开识别() throws Exception {
        assertFalse((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class}, (Object) null));
        assertTrue((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class}, new IOException("Broken pipe")));
        assertTrue((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class}, new IOException("Connection reset")));
        assertTrue((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class}, new IOException("Async request not usable")));
        assertTrue((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class},
                new IOException("Responsebodyemitter has already completed")));
        // 嵌套 cause
        assertTrue((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class},
                new RuntimeException(new IOException("Connection reset"))));
        assertFalse((Boolean) invoke("isClientDisconnect", new Class[]{Throwable.class}, new RuntimeException("ok")));
    }

    // ===== recordTokenUsageForMessages（AiUsageRecorder）=====

    @Test
    void recordTokenUsageForMessages_委托记录usage() {
        AiResolvedConfig cfg = new AiResolvedConfig(1L, 3L, "e", "k", "m", "TEXT");
        List<Map<String, Object>> msgs = List.of(Map.of("role", "user", "content", "你好abc"));

        aiUsageRecorder.recordTokenUsageForMessages(cfg, "m", msgs, "结果", true,
                new int[]{1, 2, 3}, "account", "1");

        verify(sysAiUsageService).record(eq("account"), eq("1"), eq(3L), eq("m"), eq("TEXT"),
                anyInt(), anyInt(), anyInt(), eq("usage"));
    }

    // ===== helpers =====

    private Object invoke(String method, Class<?>[] types, Object... args) throws Exception {
        Method m = AiChatService.class.getDeclaredMethod(method, types);
        m.setAccessible(true);
        return m.invoke(service, args);
    }
}