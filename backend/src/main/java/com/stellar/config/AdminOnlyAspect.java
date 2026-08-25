package com.stellar.config;

import cn.dev33.satoken.exception.NotLoginException;
import com.stellar.common.BusinessException;
import com.stellar.common.ResultCode;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.shop.service.ShopMailConfigService;
import com.stellar.system.entity.SysUser;
import com.stellar.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 管理员访问切面：拦截 {@link AdminOnly} 标注的 Controller 方法。
 *
 * <p>校验当前登录用户名是否命中 sys_setting 中的 {@code shop.admin.users}（逗号分隔），
 * 命中放行，否则 403。支持页面热加载，修改后无需重启。
 * 游客访问时 {@code NotLoginException} 由全局异常处理转 401（AdminOnly 本就用于登录态后台接口）。
 *
 * @author stellar
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class AdminOnlyAspect {

    private final UserService userService;
    private final ShopMailConfigService mailConfigService;

    @Before("@annotation(com.stellar.common.annotation.AdminOnly)")
    public void check(JoinPoint joinPoint) {
        String adminUsers = mailConfigService.getAdminUsers();
        Set<String> admins = Arrays.stream(adminUsers.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toSet());
        SysUser user = userService.getCurrentUser();
        if (user == null || !admins.contains(user.getUsername())) {
            log.warn("[AdminOnly] 非管理员拒绝: userId={} username={} target={}#{}",
                    user != null ? user.getId() : null,
                    user != null ? user.getUsername() : "anonymous",
                    joinPoint.getSignature().getDeclaringType().getSimpleName(),
                    joinPoint.getSignature().getName());
            throw new BusinessException(ResultCode.FORBIDDEN.getCode(), "无管理员权限");
        }
        log.debug("[AdminOnly] 管理员放行: {}", user.getUsername());
    }
}