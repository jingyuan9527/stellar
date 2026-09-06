package com.stellar.system.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.common.SecurityConstants;
import com.stellar.system.dto.BindEmailDTO;
import com.stellar.system.dto.ChangePasswordRequest;
import com.stellar.system.dto.CreateUserDTO;
import com.stellar.system.entity.SysUser;
import com.stellar.system.mapper.SysUserMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    /** 与 AuthService.LOGIN_FAIL_PREFIX 同口径：重置密码后清失败锁定 */
    private static final String LOGIN_FAIL_PREFIX = "stellar:login-fail:";
    /** 角色常量：admin/user，sys_user.role 唯一取值（AdminOnlyAspect 同源判定） */
    public static final String ROLE_ADMIN = "admin";
    public static final String ROLE_USER = "user";
    static final String KEY_INIT_PASSWORD = "system.user.init-password";
    private static final String DEFAULT_INIT_PASSWORD = "Stellar@123456";

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final SysSettingService settingService;
    private final StringRedisTemplate stringRedisTemplate;

    public SysUser getCurrentUser() {
        Long userId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        return user;
    }

    /**
     * 修改当前登录用户密码：校验旧密码后更新为新密码（BCrypt 加密）。
     */
    public void changePassword(ChangePasswordRequest request) {
        Long userId = StpUtil.getLoginIdAsLong();
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (!passwordEncoder.matches(request.getOldPassword(), user.getPassword())) {
            throw new BusinessException("旧密码不正确");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(request.getNewPassword()));
        // 改密成功即清除强制改密标记（S3：默认口令首次登录强制改密）
        update.setMustChangePassword(0);
        update.setUpdateTime(LocalDateTime.now());
        sysUserMapper.updateById(update);
        // 同步清除当前会话的强制改密拦截标记（DB 已清，session 标记不清则本会话仍被拦截）
        StpUtil.getSession().delete(SecurityConstants.SESSION_KEY_MUST_CHANGE_PASSWORD);
    }

    /**
     * 查全部用户（password 字段 @JsonIgnore 不返回）。供长期记忆等管理功能选用户。
     */
    public List<SysUser> listAll() {
        return sysUserMapper.selectList(null);
    }

    /**
     * 按 id 查用户，不存在返回 null（跨模块只读入口，调用方自行决定缺失语义）。
     */
    public SysUser getById(Long userId) {
        return userId == null ? null : sysUserMapper.selectById(userId);
    }

    /**
     * 批量取 userId → username 映射（空入参直接返回空 map），供列表页联查操作人名称。
     */
    public Map<Long, String> getUsernameMap(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> nameMap = new HashMap<>();
        for (SysUser u : sysUserMapper.selectBatchIds(userIds)) {
            nameMap.put(u.getId(), u.getUsername());
        }
        return nameMap;
    }

    // ---------- 管理员用户管理（@AdminOnly 接口专用） ----------

    /**
     * 创建用户。密码留空则使用系统初始密码并标记强制改密（首登须改）。
     */
    public SysUser createUser(CreateUserDTO dto) {
        if (sysUserMapper.countByUsernameIncludeDeleted(dto.getUsername()) > 0) {
            throw new BusinessException("用户名已被占用");
        }
        checkEmailAvailable(dto.getEmail(), null);

        boolean useInitPassword = dto.getPassword() == null || dto.getPassword().isBlank();
        String rawPassword = useInitPassword
                ? settingService.get(KEY_INIT_PASSWORD, DEFAULT_INIT_PASSWORD)
                : dto.getPassword();

        SysUser user = new SysUser();
        user.setUsername(dto.getUsername());
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setNickname(dto.getNickname() != null && !dto.getNickname().isBlank()
                ? dto.getNickname() : dto.getUsername());
        user.setEmail(dto.getEmail());
        user.setStatus(1);
        // 建号即定角色：仅管理员可调本接口，允许直接建管理员
        user.setRole(ROLE_ADMIN.equals(dto.getRole()) ? ROLE_ADMIN : ROLE_USER);
        // 初始密码是可预测口令，必须强制首登修改
        user.setMustChangePassword(useInitPassword ? 1 : 0);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // 并发写入同一邮箱时被 uk_sys_user_email_active 拦下，转为业务提示
            throw new BusinessException("该邮箱已被绑定");
        }
        log.info("[用户管理] 创建用户 userId={} username={} 初始口令={} 操作人={}",
                user.getId(), user.getUsername(), useInitPassword ? "系统默认" : "管理员指定",
                StpUtil.getLoginIdAsLong());
        return user;
    }

    /**
     * 启用/禁用用户。禁用自己或最后一个可用管理员均拒绝，防自锁。
     */
    public void updateStatus(Long userId, Integer status) {
        if (status == null || (status != 0 && status != 1)) {
            throw new BusinessException("非法状态值");
        }
        SysUser user = requireUser(userId);
        ensureNotSelf(userId, status == 1 ? "启用" : "禁用");
        if (status == 0) {
            ensureNotLastAdmin(user, "禁用");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setStatus(status);
        update.setUpdateTime(LocalDateTime.now());
        sysUserMapper.updateById(update);
        // 禁用即时生效：踢掉该账号全部会话
        if (status == 0) {
            StpUtil.logout(userId);
        }
        log.info("[用户管理] {}用户 userId={} username={} 操作人={}",
                status == 1 ? "启用" : "禁用", userId, user.getUsername(), StpUtil.getLoginIdAsLong());
    }

    /**
     * 逻辑删除用户（@TableLogic）。不能删自己、不能删最后一个可用管理员；
     * username 唯一索引不随软删释放，删除前无需额外处理但注册侧按含删行查重。
     */
    public void deleteUser(Long userId) {
        SysUser user = requireUser(userId);
        ensureNotSelf(userId, "删除");
        ensureNotLastAdmin(user, "删除");
        sysUserMapper.deleteById(userId);
        StpUtil.logout(userId);
        log.info("[用户管理] 删除用户 userId={} username={} 操作人={}",
                userId, user.getUsername(), StpUtil.getLoginIdAsLong());
    }

    /**
     * 重置为系统初始密码并标记强制改密，返回实际下发的明文口令供管理员一次性展示。
     */
    public String resetPassword(Long userId) {
        SysUser user = requireUser(userId);
        String rawPassword = settingService.get(KEY_INIT_PASSWORD, DEFAULT_INIT_PASSWORD);
        SysUser update = new SysUser();
        update.setId(userId);
        update.setPassword(passwordEncoder.encode(rawPassword));
        update.setMustChangePassword(1);
        update.setUpdateTime(LocalDateTime.now());
        sysUserMapper.updateById(update);

        // 旧口令可能已泄露/遗忘，踢会话 + 清失败锁定
        StpUtil.logout(userId);
        stringRedisTemplate.delete(LOGIN_FAIL_PREFIX + user.getUsername());
        log.info("[用户管理] 重置密码 userId={} username={} 操作人={}",
                userId, user.getUsername(), StpUtil.getLoginIdAsLong());
        return rawPassword;
    }

    /**
     * 当前登录用户绑定/更新自己的邮箱（找回密码依赖此项，老账号由此补录）。
     */
    public void bindEmail(BindEmailDTO dto) {
        Long userId = StpUtil.getLoginIdAsLong();
        checkEmailAvailable(dto.getEmail(), userId);
        SysUser update = new SysUser();
        update.setId(userId);
        update.setEmail(dto.getEmail());
        update.setUpdateTime(LocalDateTime.now());
        try {
            sysUserMapper.updateById(update);
        } catch (DuplicateKeyException e) {
            // 并发绑定同一邮箱时被 uk_sys_user_email_active 拦下，转为业务提示
            throw new BusinessException("该邮箱已被绑定");
        }
        log.info("[用户管理] 绑定邮箱 userId={} email={}", userId, dto.getEmail());
    }

    // ---------- 私有工具 ----------

    private SysUser requireUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        return user;
    }

    private void ensureNotSelf(Long userId, String action) {
        if (userId.equals(StpUtil.getLoginIdAsLong())) {
            throw new BusinessException("不能对当前登录账号执行" + action + "操作");
        }
    }

    /**
     * 目标是「最后一个仍可用的管理员」时禁止禁用/删除，防止管理入口自锁。
     * 管理员判定读 sys_user.role（单一来源）。
     */
    private void ensureNotLastAdmin(SysUser target, String action) {
        if (!ROLE_ADMIN.equals(target.getRole())) {
            return;
        }
        Long liveAdminCount = sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getRole, ROLE_ADMIN)
                        .eq(SysUser::getStatus, 1));
        if (liveAdminCount != null && liveAdminCount <= 1) {
            throw new BusinessException(target.getUsername() + " 是最后一个可用管理员，不能" + action);
        }
    }

    /**
     * 调整用户角色。不能改自己；降级最后一个可用管理员拒绝，防自锁；
     * 降级即时生效：踢掉该账号全部会话。
     */
    public void updateRole(Long userId, String role) {
        if (!ROLE_ADMIN.equals(role) && !ROLE_USER.equals(role)) {
            throw new BusinessException("非法角色值");
        }
        SysUser user = requireUser(userId);
        ensureNotSelf(userId, "变更角色");
        if (ROLE_USER.equals(role)) {
            ensureNotLastAdmin(user, "降级");
        }
        SysUser update = new SysUser();
        update.setId(userId);
        update.setRole(role);
        update.setUpdateTime(LocalDateTime.now());
        sysUserMapper.updateById(update);
        if (ROLE_USER.equals(role)) {
            StpUtil.logout(userId);
        }
        log.info("[用户管理] 变更角色 userId={} username={} role={} 操作人={}",
                userId, user.getUsername(), role, StpUtil.getLoginIdAsLong());
    }

    /** 在用账号内邮箱唯一（软删不占用）；excludeUserId 用于自助改绑场景排除自身 */
    private void checkEmailAvailable(String email, Long excludeUserId) {
        if (email == null || email.isBlank()) {
            return;
        }
        LambdaQueryWrapper<SysUser> wrapper = new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getEmail, email)
                .ne(excludeUserId != null, SysUser::getId, excludeUserId);
        Long used = sysUserMapper.selectCount(wrapper);
        if (used != null && used > 0) {
            throw new BusinessException("该邮箱已被绑定");
        }
    }
}
