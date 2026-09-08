package com.stellar.ai.service.vector;

import com.stellar.system.service.SysSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link VectorStoreConfigService} 单测：provider 校验、Qdrant/Upstash 连接参数校验、
 * 密钥明文落库（与 AI 供应商同口径）与只写不读回显、双 holder 缓存失效。
 */
class VectorStoreConfigServiceTest {

    private SysSettingService sysSettingService;
    private RagVectorGateway gateway;
    private QdrantConnectionHolder qdrantHolder;
    private UpstashConnectionHolder upstashHolder;
    private VectorStoreConfigService service;

    @BeforeEach
    void setUp() {
        sysSettingService = mock(SysSettingService.class);
        gateway = mock(RagVectorGateway.class);
        qdrantHolder = mock(QdrantConnectionHolder.class);
        upstashHolder = mock(UpstashConnectionHolder.class);
        service = new VectorStoreConfigService(sysSettingService, gateway, qdrantHolder, upstashHolder);
    }

    private VectorStoreConfigDTO qdrantDto() {
        VectorStoreConfigDTO dto = new VectorStoreConfigDTO();
        dto.setProvider("qdrant");
        dto.setHost(" 127.0.0.1 ");
        dto.setPort(6333);
        dto.setHttps(false);
        return dto;
    }

    private VectorStoreConfigDTO upstashDto() {
        VectorStoreConfigDTO dto = new VectorStoreConfigDTO();
        dto.setProvider("upstash");
        dto.setUrl(" https://demo-abc123.upstash.io ");
        return dto;
    }

    @Test
    void save_非法provider拒绝() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setProvider("milvus");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_nullProvider拒绝() {
        assertThrows(IllegalArgumentException.class, () -> service.save(new VectorStoreConfigDTO()));
    }

    @Test
    void save_qdrant缺host拒绝() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setHost(" ");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_host含URL注入字符拒绝() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setHost("evil.com/..");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_upstash缺url拒绝() {
        VectorStoreConfigDTO dto = upstashDto();
        dto.setUrl(" ");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_upstash非upstash域名拒绝() {
        VectorStoreConfigDTO dto = upstashDto();
        dto.setUrl("https://evil.example.com");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_upstash带路径query拒绝() {
        VectorStoreConfigDTO dto = upstashDto();
        dto.setUrl("https://demo-abc123.upstash.io/upsert?x=1");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_带apiKey明文落库_无需环境变量() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setApiKey("plain-key");
        service.save(dto);
        verify(sysSettingService).set(eq(QdrantConnectionHolder.KEY_API_KEY), eq("plain-key"), anyString());
    }

    @Test
    void save_upstash带token明文落库() {
        VectorStoreConfigDTO dto = upstashDto();
        dto.setToken("rest-token");
        service.save(dto);
        verify(sysSettingService).set(eq(UpstashConnectionHolder.KEY_TOKEN), eq("rest-token"), anyString());
        verify(sysSettingService).set(eq(UpstashConnectionHolder.KEY_URL), eq("https://demo-abc123.upstash.io"), anyString());
    }

    @Test
    void save_upstash空串token显式清除() {
        VectorStoreConfigDTO dto = upstashDto();
        dto.setToken("");
        service.save(dto);
        verify(sysSettingService).set(eq(UpstashConnectionHolder.KEY_TOKEN), eq(""), anyString());
    }

    @Test
    void save_合法配置逐项落key并清连接缓存() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setApiKey(null);
        service.save(dto);
        verify(sysSettingService).set(eq(QdrantConnectionHolder.KEY_PROVIDER), eq("qdrant"), anyString());
        verify(sysSettingService).set(eq(QdrantConnectionHolder.KEY_HOST), eq("127.0.0.1"), anyString());
        verify(sysSettingService).set(eq(QdrantConnectionHolder.KEY_PORT), eq("6333"), anyString());
        verify(sysSettingService).set(eq(QdrantConnectionHolder.KEY_HTTPS), eq("0"), anyString());
        // null=未提交 key，不落 api key 设置
        verify(sysSettingService, never()).set(contains("api_key"), anyString(), anyString());
        verify(qdrantHolder).invalidate();
        verify(upstashHolder).invalidate();
    }

    @Test
    void save_空串apiKey显式清除() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setApiKey("");
        service.save(dto);
        verify(sysSettingService).set(eq(QdrantConnectionHolder.KEY_API_KEY), eq(""), anyString());
    }

    @Test
    void get_默认内存源且不回显密钥() {
        when(sysSettingService.get(QdrantConnectionHolder.KEY_PROVIDER, "memory")).thenReturn("memory");
        when(sysSettingService.get(QdrantConnectionHolder.KEY_HOST, "")).thenReturn("");
        when(sysSettingService.get(QdrantConnectionHolder.KEY_PORT, "6333")).thenReturn("6333");
        when(sysSettingService.get(QdrantConnectionHolder.KEY_HTTPS, "0")).thenReturn("0");
        when(sysSettingService.get(QdrantConnectionHolder.KEY_API_KEY, "")).thenReturn("stored-key");
        VectorStoreConfigDTO dto = service.get();
        assertEquals("memory", dto.getProvider());
        assertTrue(dto.getHasApiKey());
        assertFalse(Boolean.TRUE.equals(dto.getHttps()));
        assertEquals(6333, dto.getPort());
    }

    @Test
    void get_upstash回显url与token标记() {
        when(sysSettingService.get(QdrantConnectionHolder.KEY_PROVIDER, "memory")).thenReturn("upstash");
        when(sysSettingService.get(UpstashConnectionHolder.KEY_URL, "")).thenReturn("https://demo-abc123.upstash.io");
        when(sysSettingService.get(UpstashConnectionHolder.KEY_TOKEN, "")).thenReturn("stored-token");
        VectorStoreConfigDTO dto = service.get();
        assertEquals("upstash", dto.getProvider());
        assertEquals("https://demo-abc123.upstash.io", dto.getUrl());
        assertTrue(dto.getHasToken());
    }

    private static String eq(String s) {
        return org.mockito.ArgumentMatchers.eq(s);
    }
}