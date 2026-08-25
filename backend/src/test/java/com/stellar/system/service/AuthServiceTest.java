package com.stellar.system.service;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.stellar.common.BusinessException;
import com.stellar.common.SecurityConstants;
import com.stellar.infra.EmailGateway;
import com.stellar.system.dto.LoginRequest;
import com.stellar.system.dto.LoginResult;
import com.stellar.system.dto.PwdResetByCodeRequest;
import com.stellar.system.dto.RegisterRequest;
import com.stellar.system.entity.SysUser;
import com.stellar.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * {@link AuthService} 单测：登录的三种失败分支（用户不存在/密码错/禁用）、成功登录拿 token、
 * 爆破防护（IP 尝试窗口超限 / 账号失败锁定 / 失败计数 / 成功清空计数）、登出、
 * 注册（开关/重名/成功）、邮箱验证码找回密码（发码冷却/验码失败/重置成功）。
 * 登录态用 MockedStatic 模拟 StpUtil；Redis 用 mock StringRedisTemplate。
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    SysUserMapper sysUserMapper;
    @Mock
    PasswordEncoder passwordEncoder;
    @Mock
    StringRedisTemplate stringRedisTemplate;
    @Mock
    ValueOperations<String, String> valueOps;
    @Mock
    HttpServletRequest httpRequest;
    @Mock
    EmailGateway emailGateway;
    @Mock
    SysSettingService settingService;

    AuthService service;

    @BeforeEach
    void setup() {
        // lenient：logout 等个别用例不使用这两个 stub，避免 UnnecessaryStubbing
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(httpRequest.getRemoteAddr()).thenReturn("1.2.3.4");
        // WebUtils：X-Forwarded-For / X-Real-IP 为 null（mock 默认），走 getRemoteAddr
        service = new AuthService(sysUserMapper, passwordEncoder, stringRedisTemplate,
                emailGateway, settingService);
    }

    private SysUser user(Long id, String username, String password, Integer status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setPassword(password);
        u.setStatus(status);
        return u;
    }

    private LoginRequest req(String username, String password) {
        LoginRequest r = new LoginRequest();
        r.setUsername(username);
        r.setPassword(password);
        return r;
    }

    @Test
    void login_用户不存在_抛并记录失败() {
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(null);

        assertThrows(BusinessException.class, () -> service.login(req("nobody", "x"), httpRequest));
        verify(valueOps).increment(AuthService.LOGIN_FAIL_PREFIX + "nobody");
    }

    @Test
    void login_密码不匹配_抛并记录失败() {
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(user(1L, "admin", "hash", 1));
        when(passwordEncoder.matches("wrong", "hash")).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.login(req("admin", "wrong"), httpRequest));
        verify(valueOps).increment(AuthService.LOGIN_FAIL_PREFIX + "admin");
    }

    @Test
    void login_账号禁用_抛且不计数() {
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(user(1L, "admin", "hash", 0));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        BusinessException e = assertThrows(BusinessException.class, () -> service.login(req("admin", "p"), httpRequest));
        assertEquals("账号已被禁用", e.getMessage());
        verify(valueOps, never()).increment(AuthService.LOGIN_FAIL_PREFIX + "admin");
    }

    @Test
    void login_IP尝试超阈值_抛频繁() {
        when(valueOps.increment(AuthService.LOGIN_ATTEMPT_PREFIX + "1.2.3.4")).thenReturn(11L);

        BusinessException e = assertThrows(BusinessException.class, () -> service.login(req("admin", "p"), httpRequest));
        assertTrue(e.getMessage().contains("过于频繁"));
        verify(sysUserMapper, never()).selectOne(any(Wrapper.class));
    }

    @Test
    void login_失败计数达阈值_锁定抛() {
        when(valueOps.get(AuthService.LOGIN_FAIL_PREFIX + "admin")).thenReturn("5");

        BusinessException e = assertThrows(BusinessException.class, () -> service.login(req("admin", "p"), httpRequest));
        assertTrue(e.getMessage().contains("锁定"));
        verify(sysUserMapper, never()).selectOne(any(Wrapper.class));
    }

    @Test
    void login_成功_返回token并清空失败计数() {
        SysUser u = user(1L, "admin", "hash", 1);
        u.setMustChangePassword(1);
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(u);
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        SaSession session = mock(SaSession.class);
        LoginRequest request = req("admin", "p");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(() -> StpUtil.getTokenValue()).thenReturn("tok-123");
            stp.when(StpUtil::getSession).thenReturn(session);
            LoginResult result = service.login(request, httpRequest);
            stp.verify(() -> StpUtil.login(1L));
            assertEquals("tok-123", result.getToken());
            assertEquals("admin", result.getUserInfo().getUsername());
            assertEquals(Integer.valueOf(1), result.getUserInfo().getMustChangePassword());
            // S3 真·强制：首登标记未清，会话写入拦截标记
            verify(session).set(SecurityConstants.SESSION_KEY_MUST_CHANGE_PASSWORD, Boolean.TRUE);
        }
        verify(stringRedisTemplate).delete(AuthService.LOGIN_FAIL_PREFIX + "admin");
        verify(stringRedisTemplate).delete(AuthService.LOGIN_ATTEMPT_PREFIX + "1.2.3.4");
    }

    @Test
    void login_成功_无强制改密标记_不写会话标记() {
        SysUser u = user(1L, "admin", "hash", 1);
        u.setMustChangePassword(0);
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(u);
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        SaSession session = mock(SaSession.class);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getSession).thenReturn(session);
            service.login(req("admin", "p"), httpRequest);
            verify(session, never()).set(SecurityConstants.SESSION_KEY_MUST_CHANGE_PASSWORD, Boolean.TRUE);
        }
    }

    @Test
    void logout_调用StpUtil登出() {
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            service.logout();
            stp.verify(StpUtil::logout);
        }
    }

    // ---------- 注册 ----------

    private RegisterRequest regReq(String username, String email) {
        RegisterRequest r = new RegisterRequest();
        r.setUsername(username);
        r.setPassword("pass123");
        r.setEmail(email);
        return r;
    }

    @Test
    void register_未开放注册_拒绝() {
        when(settingService.getAsBoolean(AuthService.KEY_REGISTER_ENABLED, true)).thenReturn(false);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.register(regReq("neo", "neo@x.com"), httpRequest));
        assertTrue(e.getMessage().contains("未开放注册"));
        verify(sysUserMapper, never()).insert(any(SysUser.class));
    }

    @Test
    void register_用户名占用_拒绝() {
        when(settingService.getAsBoolean(AuthService.KEY_REGISTER_ENABLED, true)).thenReturn(true);
        when(sysUserMapper.countByUsernameIncludeDeleted("neo")).thenReturn(1);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.register(regReq("neo", "neo@x.com"), httpRequest));
        assertTrue(e.getMessage().contains("用户名已被占用"));
    }

    @Test
    void register_邮箱被绑_拒绝() {
        when(settingService.getAsBoolean(AuthService.KEY_REGISTER_ENABLED, true)).thenReturn(true);
        when(sysUserMapper.countByUsernameIncludeDeleted("neo")).thenReturn(0);
        when(sysUserMapper.selectCount(any(Wrapper.class))).thenReturn(1L);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.register(regReq("neo", "dup@x.com"), httpRequest));
        assertTrue(e.getMessage().contains("邮箱已被绑定"));
    }

    @Test
    void register_成功_BCrypt落库且默认启用() {
        when(settingService.getAsBoolean(AuthService.KEY_REGISTER_ENABLED, true)).thenReturn(true);
        when(sysUserMapper.countByUsernameIncludeDeleted("neo")).thenReturn(0);
        when(sysUserMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(passwordEncoder.encode("pass123")).thenReturn("bc-hash");

        service.register(regReq("neo", "neo@x.com"), httpRequest);

        ArgumentCaptor<SysUser> cap = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).insert(cap.capture());
        assertEquals("neo", cap.getValue().getUsername());
        assertEquals("bc-hash", cap.getValue().getPassword());
        assertEquals("neo@x.com", cap.getValue().getEmail());
        assertEquals(Integer.valueOf(1), cap.getValue().getStatus());
        assertEquals(Integer.valueOf(0), cap.getValue().getMustChangePassword());
    }

    // ---------- 邮箱验证码找回密码 ----------

    private PwdResetByCodeRequest resetReq(String username, String code) {
        PwdResetByCodeRequest r = new PwdResetByCodeRequest();
        r.setUsername(username);
        r.setCode(code);
        r.setNewPassword("newpass1");
        return r;
    }

    @Test
    void sendCode_用户不存在_抛() {
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(null);
        assertThrows(BusinessException.class, () -> service.sendPasswordResetCode("ghost"));
        verify(emailGateway, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void sendCode_未绑邮箱_抛() {
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(user(1L, "neo", "h", 1));
        assertThrows(BusinessException.class, () -> service.sendPasswordResetCode("neo"));
        verify(emailGateway, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void sendCode_冷却中_抛频繁() {
        SysUser u = user(1L, "neo", "h", 1);
        u.setEmail("neo@x.com");
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(u);
        when(stringRedisTemplate.opsForValue()
                .setIfAbsent(eq(AuthService.PWD_CODE_SENT_PREFIX + "neo"), eq("1"), any(Duration.class)))
                .thenReturn(false);

        BusinessException e = assertThrows(BusinessException.class, () -> service.sendPasswordResetCode("neo"));
        assertTrue(e.getMessage().contains("频繁"));
    }

    @Test
    void sendCode_邮件服务未启用_抛且不发送() {
        SysUser u = user(1L, "neo", "h", 1);
        u.setEmail("neo@x.com");
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(u);
        when(stringRedisTemplate.opsForValue()
                .setIfAbsent(eq(AuthService.PWD_CODE_SENT_PREFIX + "neo"), eq("1"), any(Duration.class)))
                .thenReturn(true);
        when(emailGateway.isEnabled()).thenReturn(false);

        assertThrows(BusinessException.class, () -> service.sendPasswordResetCode("neo"));
        verify(valueOps).set(eq(AuthService.PWD_CODE_PREFIX + "neo"), anyString(), any(Duration.class));
        verify(emailGateway, never()).send(anyString(), anyString(), anyString());
    }

    @Test
    void sendCode_成功_写入Redis并发邮件() {
        SysUser u = user(1L, "neo", "h", 1);
        u.setEmail("neo@x.com");
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(u);
        when(stringRedisTemplate.opsForValue()
                .setIfAbsent(eq(AuthService.PWD_CODE_SENT_PREFIX + "neo"), eq("1"), any(Duration.class)))
                .thenReturn(true);
        when(emailGateway.isEnabled()).thenReturn(true);

        service.sendPasswordResetCode("neo");

        verify(valueOps).set(eq(AuthService.PWD_CODE_PREFIX + "neo"), matches("\\d{6}"),
                eq(Duration.ofMinutes(10)));
        verify(emailGateway).send(eq("neo@x.com"), contains("验证码"), contains("分钟内有效"));
    }

    @Test
    void resetByCode_验证码不匹配_计失败并抛() {
        when(valueOps.increment(AuthService.PWD_CODE_FAIL_PREFIX + "neo")).thenReturn(1L);
        when(stringRedisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);
        when(valueOps.get(AuthService.PWD_CODE_PREFIX + "neo")).thenReturn("111111");

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.resetPasswordByCode(resetReq("neo", "222222")));
        assertTrue(e.getMessage().contains("验证码错误"));
        verify(sysUserMapper, never()).updateById(any(SysUser.class));
    }

    @Test
    void resetByCode_失败超限_作废验证码() {
        when(valueOps.increment(AuthService.PWD_CODE_FAIL_PREFIX + "neo")).thenReturn(6L);

        BusinessException e = assertThrows(BusinessException.class,
                () -> service.resetPasswordByCode(resetReq("neo", "111111")));
        assertTrue(e.getMessage().contains("次数过多"));
        verify(stringRedisTemplate).delete(AuthService.PWD_CODE_PREFIX + "neo");
    }

    @Test
    void resetByCode_成功_改密踢会话并清计数() {
        when(valueOps.increment(AuthService.PWD_CODE_FAIL_PREFIX + "neo")).thenReturn(1L);
        when(stringRedisTemplate.expire(anyString(), any(Duration.class))).thenReturn(true);
        when(valueOps.get(AuthService.PWD_CODE_PREFIX + "neo")).thenReturn("111111");
        when(sysUserMapper.selectOne(any(Wrapper.class))).thenReturn(user(7L, "neo", "old-hash", 1));
        when(passwordEncoder.encode("newpass1")).thenReturn("new-hash");

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            service.resetPasswordByCode(resetReq("neo", "111111"));
            stp.verify(() -> StpUtil.logout(7L));
        }

        ArgumentCaptor<SysUser> cap = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).updateById(cap.capture());
        assertEquals(7L, cap.getValue().getId());
        assertEquals("new-hash", cap.getValue().getPassword());
        verify(stringRedisTemplate).delete(AuthService.PWD_CODE_PREFIX + "neo");
        verify(stringRedisTemplate).delete(AuthService.PWD_CODE_FAIL_PREFIX + "neo");
        verify(stringRedisTemplate).delete(AuthService.LOGIN_FAIL_PREFIX + "neo");
    }
}