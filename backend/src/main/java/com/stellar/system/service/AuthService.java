package com.stellar.system.service;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.common.SecurityConstants;
import com.stellar.infra.EmailGateway;
import com.stellar.infra.WebUtils;
import com.stellar.system.dto.LoginRequest;
import com.stellar.system.dto.LoginResult;
import com.stellar.system.dto.PwdResetByCodeRequest;
import com.stellar.system.dto.RegisterRequest;
import com.stellar.system.entity.SysUser;
import com.stellar.system.mapper.SysUserMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    public static final String LOGIN_FAIL_PREFIX = "stellar:login-fail:";
    public static final String LOGIN_ATTEMPT_PREFIX = "stellar:login-attempt:";
    public static final String PWD_CODE_PREFIX = "stellar:pwd-code:";
    public static final String PWD_CODE_FAIL_PREFIX = "stellar:pwd-code-fail:";
    public static final String PWD_CODE_SENT_PREFIX = "stellar:pwd-code-sent:";

    /** 验证码有效期（分钟）与最大验证失败次数 */
    static final int PWD_CODE_TTL_MINUTES = 10;
    static final int PWD_CODE_MAX_VERIFY_FAILS = 5;
    /** 同一账号发码冷却（秒），防轰炸 */
    static final int PWD_CODE_SEND_COOLDOWN_SECONDS = 60;

    private final SysUserMapper sysUserMapper;
    private final PasswordEncoder passwordEncoder;
    private final StringRedisTemplate stringRedisTemplate;
    private final EmailGateway emailGateway;
    private final com.stellar.system.service.SysSettingService settingService;

    /** 注册开关 key（sys_setting，页面可关） */
    static final String KEY_REGISTER_ENABLED = "system.register.enabled";

    @Value("${stellar.security.login-max-fail:5}")
    private int loginMaxFail = 5;
    @Value("${stellar.security.login-lock-minutes:15}")
    private long loginLockMinutes = 15;
    @Value("${stellar.security.login-ip-max-attempts:10}")
    private int loginIpMaxAttempts = 10;
    @Value("${stellar.security.login-ip-window-minutes:10}")
    private long loginIpWindowMinutes = 10;

    /**
     * 登录（带爆破防护）：
     * 1. IP 维度短窗口尝试次数限制（10 次 / 10 分钟，配置化）；
     * 2. 账号维度失败锁定（连续失败 {loginMaxFail} 次锁 {loginLockMinutes} 分钟）；
     * 3. 成功登录清空失败计数与 IP 尝试计数。
     */
    public LoginResult login(LoginRequest request, HttpServletRequest httpRequest) {
        String username = request.getUsername();
        String ip = WebUtils.getClientIp(httpRequest);
        checkIpAttempt(ip);
        checkLocked(username);

        SysUser user = sysUserMapper.selectOne(
                new LambdaQueryWrapper<SysUser>()
                        .eq(SysUser::getUsername, username));
        if (user == null) {
            recordFail(username);
            throw new BusinessException("用户名或密码错误");
        }
        if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            recordFail(username);
            throw new BusinessException("用户名或密码错误");
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BusinessException("账号已被禁用");
        }
        clearFail(username);
        clearIpAttempt(ip);
        StpUtil.login(user.getId());
        // S3 真·强制：默认口令首登标记未清前，会话打标由 AuthInterceptor 拦截非改密/登出/取信息外的所有受保护接口
        if (user.getMustChangePassword() != null && user.getMustChangePassword() == 1) {
            StpUtil.getSession().set(SecurityConstants.SESSION_KEY_MUST_CHANGE_PASSWORD, Boolean.TRUE);
        }
        LoginResult result = new LoginResult();
        result.setToken(StpUtil.getTokenValue());
        result.setUserInfo(user);
        return result;
    }

    public void logout() {
        StpUtil.logout();
    }

    // ---------- 自助注册 ----------

    /**
     * 注册开关由 sys_setting system.register.enabled 控制（页面可关，热生效）。
     * 用户名/邮箱唯一性按「含逻辑删除」口径校验：username 列有 UNIQUE 约束，
     * 软删行不释放用户名，仅查未删行会在插入时撞唯一索引。
     */
    public void register(RegisterRequest request, HttpServletRequest httpRequest) {
        String ip = WebUtils.getClientIp(httpRequest);
        if (!settingService.getAsBoolean(KEY_REGISTER_ENABLED, true)) {
            log.info("[注册] 已关闭注册，拒绝 username={} ip={}", request.getUsername(), ip);
            throw new BusinessException("当前未开放注册");
        }
        if (sysUserMapper.countByUsernameIncludeDeleted(request.getUsername()) > 0) {
            throw new BusinessException("用户名已被占用");
        }
        // 邮箱在用账号内唯一（软删账号不占用），DB 层由 uk_sys_user_email_active 部分唯一索引兜底并发竞态
        Long emailUsed = sysUserMapper.selectCount(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getEmail, request.getEmail()));
        if (emailUsed != null && emailUsed > 0) {
            throw new BusinessException("该邮箱已被绑定");
        }

        SysUser user = new SysUser();
        user.setUsername(request.getUsername());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        user.setNickname(request.getNickname() != null && !request.getNickname().isBlank()
                ? request.getNickname() : request.getUsername());
        user.setEmail(request.getEmail());
        user.setStatus(1);
        user.setRole(UserService.ROLE_USER);
        user.setMustChangePassword(0);
        user.setCreateTime(LocalDateTime.now());
        user.setUpdateTime(LocalDateTime.now());
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // 并发注册同一邮箱时被 uk_sys_user_email_active 拦下，转为业务提示
            throw new BusinessException("该邮箱已被绑定");
        }
        log.info("[注册] 新用户注册成功 userId={} username={} email={} ip={}",
                user.getId(), user.getUsername(), maskEmail(user.getEmail()), ip);
    }

    // ---------- 邮箱验证码找回密码 ----------

    /**
     * 发送找回密码验证码：60 秒发码冷却 + 验证码 10 分钟有效 + 同账号验证失败 5 次作废。
     * 用户不存在/未绑邮箱时明确报错（个人站，不做反枚举混淆）。
     */
    public void sendPasswordResetCode(String username) {
        SysUser user = getByUsername(username);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }
        if (user.getEmail() == null || user.getEmail().isBlank()) {
            throw new BusinessException("该账号未绑定邮箱，请联系管理员重置密码");
        }
        String sentKey = PWD_CODE_SENT_PREFIX + username;
        Boolean first = stringRedisTemplate.opsForValue().setIfAbsent(sentKey, "1",
                Duration.ofSeconds(PWD_CODE_SEND_COOLDOWN_SECONDS));
        if (!Boolean.TRUE.equals(first)) {
            throw new BusinessException("发送过于频繁，请 " + PWD_CODE_SEND_COOLDOWN_SECONDS + " 秒后再试");
        }

        String code = String.format("%06d", new SecureRandom().nextInt(1_000_000));
        stringRedisTemplate.opsForValue().set(PWD_CODE_PREFIX + username, code,
                Duration.ofMinutes(PWD_CODE_TTL_MINUTES));
        stringRedisTemplate.delete(PWD_CODE_FAIL_PREFIX + username);

        if (!emailGateway.isEnabled()) {
            // 冷却键已占位，避免未启用时被当免费接口反复打
            throw new BusinessException("邮件服务未启用，请联系管理员或先在日志中查看验证码");
        }
        emailGateway.send(user.getEmail(), "Stellar 找回密码验证码",
                "您正在找回密码，验证码：%s\n%d 分钟内有效。若非本人操作请忽略本邮件。"
                        .formatted(code, PWD_CODE_TTL_MINUTES));
        log.info("[找回密码] 验证码已发出 username={} email={}", username, maskEmail(user.getEmail()));
    }

    /**
     * 凭邮箱验证码重置密码：成功后踢掉该账号全部会话并清登录失败计数。
     */
    public void resetPasswordByCode(PwdResetByCodeRequest request) {
        String username = request.getUsername();
        String failKey = PWD_CODE_FAIL_PREFIX + username;
        Long fails = stringRedisTemplate.opsForValue().increment(failKey);
        if (fails != null && fails == 1L) {
            stringRedisTemplate.expire(failKey, Duration.ofMinutes(PWD_CODE_TTL_MINUTES));
        }
        if (fails != null && fails > PWD_CODE_MAX_VERIFY_FAILS) {
            stringRedisTemplate.delete(PWD_CODE_PREFIX + username);
            throw new BusinessException("验证失败次数过多，请重新获取验证码");
        }

        String cached = stringRedisTemplate.opsForValue().get(PWD_CODE_PREFIX + username);
        if (cached == null || !cached.equals(request.getCode())) {
            throw new BusinessException("验证码错误或已过期");
        }
        SysUser user = getByUsername(username);
        if (user == null) {
            throw new BusinessException("用户不存在");
        }

        SysUser update = new SysUser();
        update.setId(user.getId());
        update.setPassword(passwordEncoder.encode(request.getNewPassword()));
        update.setUpdateTime(LocalDateTime.now());
        sysUserMapper.updateById(update);

        stringRedisTemplate.delete(PWD_CODE_PREFIX + username);
        stringRedisTemplate.delete(failKey);
        clearFail(username);
        // 密码已变，踢掉旧会话防凭据残留
        StpUtil.logout(user.getId());
        log.info("[找回密码] 重置成功 userId={} username={}", user.getId(), username);
    }

    private SysUser getByUsername(String username) {
        return sysUserMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, username));
    }

    /** 日志脱敏：a@b.com → a***@b.com */
    private String maskEmail(String email) {
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    /** IP 短窗口登录尝试计数，超阈值直接拒绝（先计数后判断，窗口随首次尝试开始） */
    private void checkIpAttempt(String ip) {
        String key = LOGIN_ATTEMPT_PREFIX + ip;
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, Duration.ofMinutes(loginIpWindowMinutes));
        }
        if (count != null && count > loginIpMaxAttempts) {
            throw new BusinessException("登录尝试过于频繁，请稍后再试");
        }
    }

    /** 账号失败计数达到阈值则拒绝登录 */
    private void checkLocked(String username) {
        String value = stringRedisTemplate.opsForValue().get(LOGIN_FAIL_PREFIX + username);
        if (value != null && Long.parseLong(value) >= loginMaxFail) {
            throw new BusinessException("登录失败次数过多，账号已锁定，请 " + loginLockMinutes + " 分钟后再试");
        }
    }

    /** 记录一次登录失败，首次失败起算锁定窗口 */
    private void recordFail(String username) {
        String key = LOGIN_FAIL_PREFIX + username;
        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, Duration.ofMinutes(loginLockMinutes));
        }
    }

    /** 登录成功清空失败计数 */
    private void clearFail(String username) {
        stringRedisTemplate.delete(LOGIN_FAIL_PREFIX + username);
    }

    /** 登录成功清空 IP 尝试计数（合法用户周期性重回，不被自身正常登录耗尽配额） */
    private void clearIpAttempt(String ip) {
        stringRedisTemplate.delete(LOGIN_ATTEMPT_PREFIX + ip);
    }
}