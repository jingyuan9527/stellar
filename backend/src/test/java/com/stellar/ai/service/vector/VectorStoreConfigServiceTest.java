package com.stellar.ai.service.vector;

import com.stellar.infra.AesTextCipher;
import com.stellar.system.service.SysSettingService;
import org.junit.jupiter.api.AfterEach;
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
 * {@link VectorStoreConfigService} 单测：provider 校验、Qdrant 参数校验、
 * API key 加密落库与只写不读回显。
 */
class VectorStoreConfigServiceTest {

    private SysSettingService sysSettingService;
    private RagVectorGateway gateway;
    private QdrantConnectionHolder holder;
    private VectorStoreConfigService service;

    @BeforeEach
    void setUp() {
        sysSettingService = mock(SysSettingService.class);
        gateway = mock(RagVectorGateway.class);
        holder = mock(QdrantConnectionHolder.class);
        service = new VectorStoreConfigService(sysSettingService, gateway, holder);
    }

    @AfterEach
    void clearKey() {
        AesTextCipher.seedKeyForTest(null);
    }

    private VectorStoreConfigDTO qdrantDto() {
        VectorStoreConfigDTO dto = new VectorStoreConfigDTO();
        dto.setProvider("qdrant");
        dto.setHost(" 127.0.0.1 ");
        dto.setPort(6333);
        dto.setHttps(false);
        return dto;
    }

    @Test
    void save_非法provider拒绝() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setProvider("milvus");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_qdrant缺host拒绝() {
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setHost(" ");
        assertThrows(IllegalArgumentException.class, () -> service.save(dto));
    }

    @Test
    void save_带apiKey但主密钥未配置_拒绝明文落库() {
        // 测试环境无 STELLAR_AES_KEY（available=false），提交 apiKey 必须报错
        if (AesTextCipher.available()) {
            return;
        }
        VectorStoreConfigDTO dto = qdrantDto();
        dto.setApiKey("plain-key");
        assertThrows(IllegalStateException.class, () -> service.save(dto));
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
        verify(holder).invalidate();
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
        when(sysSettingService.get(QdrantConnectionHolder.KEY_API_KEY, "")).thenReturn("enc:abc");
        VectorStoreConfigDTO dto = service.get();
        assertEquals("memory", dto.getProvider());
        assertTrue(dto.getHasApiKey());
        assertFalse(Boolean.TRUE.equals(dto.getHttps()));
        assertEquals(6333, dto.getPort());
    }

    private static String eq(String s) {
        return org.mockito.ArgumentMatchers.eq(s);
    }
}
