package com.stellar.system.service;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.stellar.common.BusinessException;
import com.stellar.common.SecurityConstants;
import com.stellar.system.dto.BindEmailDTO;
import com.stellar.system.dto.ChangePasswordRequest;
import com.stellar.system.dto.CreateUserDTO;
import com.stellar.system.entity.SysUser;
import com.stellar.system.mapper.SysUserMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * {@link UserService} 单测：getCurrentUser 不存在抛、changePassword 旧密码校验与更新、
 * listAll 全量、管理员用户管理（建号初始密码/禁用自己/删最后管理员/重置密码/绑邮箱）。
 * StpUtil 用 MockedStatic 模拟登录态。
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    SysUserMapper sysUserMapper;
    @Mock
    PasswordEncoder passwordEncoder;
    @Mock
    SysSettingService settingService;
    @Mock
    StringRedisTemplate stringRedisTemplate;

    private UserService service() {
        return new UserService(sysUserMapper, passwordEncoder, settingService, stringRedisTemplate);
    }

    private SysUser user(Long id, String username, Integer status) {
        SysUser u = new SysUser();
        u.setId(id);
        u.setUsername(username);
        u.setPassword("hash");
        u.setStatus(status);
        return u;
    }

    @Test
    void getCurrentUser_不存在_抛() {
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            when(sysUserMapper.selectById(1L)).thenReturn(null);
            assertThrows(BusinessException.class, () -> service().getCurrentUser());
        }
    }

    @Test
    void getCurrentUser_正常_返回用户() {
        SysUser u = new SysUser();
        u.setId(1L);
        u.setUsername("admin");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            when(sysUserMapper.selectById(1L)).thenReturn(u);
            assertEquals("admin", service().getCurrentUser().getUsername());
        }
    }

    @Test
    void changePassword_旧密码错_抛() {
        SysUser u = new SysUser();
        u.setId(1L);
        u.setPassword("old-hash");
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setOldPassword("wrong");
        req.setNewPassword("newpass");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            when(sysUserMapper.selectById(1L)).thenReturn(u);
            when(passwordEncoder.matches("wrong", "old-hash")).thenReturn(false);
            assertThrows(BusinessException.class, () -> service().changePassword(req));
        }
    }

    @Test
    void changePassword_成功_更新密码并清强制标记() {
        SysUser u = new SysUser();
        u.setId(1L);
        u.setPassword("old-hash");
        ChangePasswordRequest req = new ChangePasswordRequest();
        req.setOldPassword("old");
        req.setNewPassword("newpass");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            when(sysUserMapper.selectById(1L)).thenReturn(u);
            when(passwordEncoder.matches("old", "old-hash")).thenReturn(true);
            when(passwordEncoder.encode("newpass")).thenReturn("new-hash");
            SaSession session = mock(SaSession.class);
            stp.when(StpUtil::getSession).thenReturn(session);

            service().changePassword(req);

            ArgumentCaptor<SysUser> cap = ArgumentCaptor.forClass(SysUser.class);
            verify(sysUserMapper).updateById(cap.capture());
            assertEquals(1L, cap.getValue().getId());
            assertEquals("new-hash", cap.getValue().getPassword());
            assertEquals(Integer.valueOf(0), cap.getValue().getMustChangePassword());
            // S3：改密成功同步清除会话内的强制改密拦截标记
            verify(session).delete(SecurityConstants.SESSION_KEY_MUST_CHANGE_PASSWORD);
        }
    }

    @Test
    void listAll_返回全部用户() {
        when(sysUserMapper.selectList((Wrapper<SysUser>) isNull())).thenReturn(List.of(new SysUser()));
        assertEquals(1, service().listAll().size());
    }

    // ---------- 管理员用户管理 ----------

    @Test
    void createUser_用户名占用_抛() {
        CreateUserDTO dto = new CreateUserDTO();
        dto.setUsername("dup");
        when(sysUserMapper.countByUsernameIncludeDeleted("dup")).thenReturn(1);
        assertThrows(BusinessException.class, () -> service().createUser(dto));
    }

    @Test
    void createUser_空密码_用初始口令且强制改密() {
        CreateUserDTO dto = new CreateUserDTO();
        dto.setUsername("neo");
        dto.setEmail("neo@x.com");
        when(sysUserMapper.countByUsernameIncludeDeleted("neo")).thenReturn(0);
        when(sysUserMapper.selectCount(any(Wrapper.class))).thenReturn(0L);
        when(settingService.get(UserService.KEY_INIT_PASSWORD, "Stellar@123456")).thenReturn("Init@9");
        when(passwordEncoder.encode("Init@9")).thenReturn("init-hash");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            service().createUser(dto);
        }

        ArgumentCaptor<SysUser> cap = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).insert(cap.capture());
        assertEquals("init-hash", cap.getValue().getPassword());
        // 初始口令可预测，必须强制首登修改
        assertEquals(Integer.valueOf(1), cap.getValue().getMustChangePassword());
    }

    @Test
    void updateStatus_禁用自己_抛() {
        SysUser target = user(2L, "neo", 1);
        when(sysUserMapper.selectById(2L)).thenReturn(target);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(2L);
            BusinessException e = assertThrows(BusinessException.class,
                    () -> service().updateStatus(2L, 0));
            assertTrue(e.getMessage().contains("不能"));
        }
    }

    @Test
    void deleteUser_最后一个可用管理员_抛() {
        SysUser target = user(2L, "boss", 1);
        when(sysUserMapper.selectById(2L)).thenReturn(target);
        when(settingService.get("shop.admin.users", "admin")).thenReturn("boss");
        // 在用启用账号里 boss 是名单内唯一存活管理员
        when(sysUserMapper.selectList(any(Wrapper.class))).thenReturn(List.of(target));
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            BusinessException e = assertThrows(BusinessException.class,
                    () -> service().deleteUser(2L));
            assertTrue(e.getMessage().contains("最后一个可用管理员"));
        }
        verify(sysUserMapper, never()).deleteById(anyLong());
    }

    @Test
    void deleteUser_普通用户_逻辑删除并踢会话() {
        SysUser target = user(2L, "neo", 1);
        when(sysUserMapper.selectById(2L)).thenReturn(target);
        when(settingService.get("shop.admin.users", "admin")).thenReturn("boss");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            service().deleteUser(2L);
            stp.verify(() -> StpUtil.logout(2L));
        }
        verify(sysUserMapper).deleteById(2L);
    }

    @Test
    void resetPassword_下发初始口令并强制改密() {
        SysUser target = user(2L, "neo", 1);
        target.setUsername("neo");
        when(sysUserMapper.selectById(2L)).thenReturn(target);
        when(settingService.get(UserService.KEY_INIT_PASSWORD, "Stellar@123456")).thenReturn("Init@9");
        when(passwordEncoder.encode("Init@9")).thenReturn("init-hash");
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            String raw = service().resetPassword(2L);
            assertEquals("Init@9", raw);
            stp.verify(() -> StpUtil.logout(2L));
        }

        ArgumentCaptor<SysUser> cap = ArgumentCaptor.forClass(SysUser.class);
        verify(sysUserMapper).updateById(cap.capture());
        assertEquals("init-hash", cap.getValue().getPassword());
        assertEquals(Integer.valueOf(1), cap.getValue().getMustChangePassword());
    }

    @Test
    void bindEmail_邮箱被他人占用_抛() {
        BindEmailDTO dto = new BindEmailDTO();
        dto.setEmail("dup@x.com");
        when(sysUserMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getLoginIdAsLong).thenReturn(1L);
            assertThrows(BusinessException.class, () -> service().bindEmail(dto));
        }
    }
}
