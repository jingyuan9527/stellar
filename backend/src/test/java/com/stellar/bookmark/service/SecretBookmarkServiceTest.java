package com.stellar.bookmark.service;

import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.mapper.BookmarkCategoryMapper;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.common.BusinessException;
import com.stellar.system.service.SysSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link SecretBookmarkService} 单测：三种访问模式的鉴权矩阵、防探测 404、
 * 防锁死校验（密码类模式切换/清除）、sid 与当前 token 绑定。
 */
@ExtendWith(MockitoExtension.class)
class SecretBookmarkServiceTest {

    private static final String KEY_TOKEN = "secret_bookmark.token";
    private static final String KEY_PASSWORD = "secret_bookmark.password";
    private static final String KEY_MODE = "secret_bookmark.mode";
    private static final String SID_PREFIX = "secret:sid:";

    private static final String TOKEN = "tok_abc123";
    private static final String SID = "sid_xyz789";

    @Mock
    private BookmarkMapper bookmarkMapper;
    @Mock
    private BookmarkCategoryMapper categoryMapper;
    @Mock
    private SysSettingService sysSettingService;
    @Mock
    private StringRedisTemplate stringRedisTemplate;
    @Mock
    private ValueOperations<String, String> valueOperations;
    @Mock
    private PasswordEncoder passwordEncoder;

    private SecretBookmarkService service;

    @BeforeEach
    void setUp() {
        service = new SecretBookmarkService(bookmarkMapper, categoryMapper, sysSettingService,
                stringRedisTemplate, passwordEncoder);
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        lenient().when(sysSettingService.get(KEY_TOKEN, null)).thenReturn(TOKEN);
    }

    // ===== 访问模式切换（防锁死）=====

    @Test
    void setMode_非法值拒绝() {
        BusinessException e = assertThrows(BusinessException.class, () -> service.setMode("magic"));
        assertEquals(400, e.getCode());
    }

    @Test
    void setMode_密码类模式未设密码拒绝() {
        when(sysSettingService.get(KEY_PASSWORD, null)).thenReturn("");
        BusinessException e = assertThrows(BusinessException.class, () -> service.setMode(SecretBookmarkService.MODE_PASSWORD));
        assertTrue(e.getMessage().contains("先设置访问密码"));
        verify(sysSettingService, never()).set(eq(KEY_MODE), anyString(), anyString());
    }

    @Test
    void setMode_已设密码切换成功并返回新配置() {
        when(sysSettingService.get(KEY_PASSWORD, null)).thenReturn("$2a$hash");
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN_PASSWORD);
        Map<String, Object> config = service.setMode(SecretBookmarkService.MODE_TOKEN_PASSWORD);
        verify(sysSettingService).set(eq(KEY_MODE), eq(SecretBookmarkService.MODE_TOKEN_PASSWORD), anyString());
        assertEquals(SecretBookmarkService.MODE_TOKEN_PASSWORD, config.get("mode"));
        assertTrue((Boolean) config.get("needPassword"));
    }

    @Test
    void setPassword_密码模式清除被拒() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_PASSWORD);
        BusinessException e = assertThrows(BusinessException.class, () -> service.setPassword(""));
        assertTrue(e.getMessage().contains("仅 token"));
    }

    @Test
    void setPassword_token模式清除允许() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        assertDoesNotThrow(() -> service.setPassword(""));
        verify(sysSettingService).set(eq(KEY_PASSWORD), eq(""), anyString());
    }

    // ===== needPassword：口径校验 =====

    @Test
    void needPassword_密码模式跳过token校验直接返回true() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_PASSWORD);
        // 固定入口无 token：传 null 也不应 404
        assertTrue(service.needPassword(null));
    }

    @Test
    void needPassword_token模式token错误404防探测() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        BusinessException e = assertThrows(BusinessException.class, () -> service.needPassword("wrong"));
        assertEquals(404, e.getCode());
    }

    @Test
    void needPassword_token密码模式需密码() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN_PASSWORD);
        assertTrue(service.needPassword(TOKEN));
    }

    // ===== auth：解锁发 sid =====

    @Test
    void auth_token模式成功发sid() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        SecretBookmarkService.AuthResult result = service.auth(TOKEN, null);
        assertNotNull(result.sid());
        verify(valueOperations).set(eq(SID_PREFIX + result.sid()), eq(TOKEN), any(Duration.class));
    }

    @Test
    void auth_密码模式密码错误404防探测() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_PASSWORD);
        when(sysSettingService.get(KEY_PASSWORD, null)).thenReturn("$2a$hash");
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(false);
        BusinessException e = assertThrows(BusinessException.class, () -> service.auth(null, "guess"));
        assertEquals(404, e.getCode());
    }

    @Test
    void auth_密码模式密码正确发sid() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_PASSWORD);
        when(sysSettingService.get(KEY_PASSWORD, null)).thenReturn("$2a$hash");
        when(passwordEncoder.matches("right", "$2a$hash")).thenReturn(true);
        SecretBookmarkService.AuthResult result = service.auth(null, "right");
        assertNotNull(result.sid());
        verify(valueOperations).set(startsWithSid(), eq(TOKEN), any(Duration.class));
    }

    @Test
    void auth_密码模式未设密码404() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_PASSWORD);
        when(sysSettingService.get(KEY_PASSWORD, null)).thenReturn("");
        BusinessException e = assertThrows(BusinessException.class, () -> service.auth(null, "any"));
        assertEquals(404, e.getCode());
    }

    // ===== items/lock：sid 绑定当前 token =====

    @Test
    void items_会话sid不存在404() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        when(valueOperations.get(SID_PREFIX + SID)).thenReturn(null);
        BusinessException e = assertThrows(BusinessException.class, () -> service.items(TOKEN, SID));
        assertEquals(404, e.getCode());
    }

    @Test
    void items_会话绑定旧token重置后失效() {
        // sid 存的是旧 token，与当前存储 token 不匹配：重置 token 后旧会话全模式失效
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN_PASSWORD);
        when(valueOperations.get(SID_PREFIX + SID)).thenReturn("old_token");
        BusinessException e = assertThrows(BusinessException.class, () -> service.items(TOKEN, SID));
        assertEquals(404, e.getCode());
        verify(bookmarkMapper, never()).selectList(any());
    }

    @Test
    void lock_会话有效则删除sid() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        when(valueOperations.get(SID_PREFIX + SID)).thenReturn(TOKEN);
        service.lock(TOKEN, SID);
        verify(stringRedisTemplate).delete(SID_PREFIX + SID);
    }

    @Test
    void lock_会话无效404且不误删() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        when(valueOperations.get(SID_PREFIX + SID)).thenReturn("other_token");
        BusinessException e = assertThrows(BusinessException.class, () -> service.lock(TOKEN, SID));
        assertEquals(404, e.getCode());
        verify(stringRedisTemplate, never()).delete(anyString());
    }

    // ===== config =====

    @Test
    void config_token为空自动生成并持久化() {
        when(sysSettingService.get(KEY_TOKEN, null)).thenReturn("");
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_TOKEN);
        Map<String, Object> config = service.config();
        verify(sysSettingService).set(eq(KEY_TOKEN), anyString(), anyString());
        assertEquals("/bookmarks/secret/" + config.get("token"), config.get("url"));
    }

    @Test
    void config_密码模式url为固定入口() {
        when(sysSettingService.get(KEY_MODE, SecretBookmarkService.MODE_TOKEN)).thenReturn(SecretBookmarkService.MODE_PASSWORD);
        Map<String, Object> config = service.config();
        assertEquals("/bookmarks/secret", config.get("url"));
    }

    private String startsWithSid() {
        return org.mockito.ArgumentMatchers.startsWith(SID_PREFIX);
    }
}
