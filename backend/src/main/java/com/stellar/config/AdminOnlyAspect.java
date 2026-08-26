package com.stellar.config;

import cn.dev33.satoken.exception.NotLoginException;
import com.stellar.common.BusinessException;
import com.stellar.common.ResultCode;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.system.entity.SysUser;
import com.stellar.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Before;
import org.springframework.stereotype.Component;

/**
 * 管理员访问切面：拦截 {@link AdminOnly} 标注的 Controller 方法。
 *
 * <p>校验当前登录用户 sys_user.role 是否为 admin，命中放行，否则 403。
 * 角色由用户管理页维护，改角色即时生效（被降级账号会话同步踢出）。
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

    @Before("@annotation(com.stellar.common.annotation.AdminOnly)")
    public void check(JoinPoint joinPoint) {
        SysUser user = userService.getCurrentUser();
        if (!UserService.ROLE_ADMIN.equals(user.getRole())) {
            log.warn("[AdminOnly] 非管理员拒绝: userId={} username={} target={}#{}",
                    user.getId(), user.getUsername(),
                    joinPoint.getSignature().getDeclaringType().getSimpleName(),
                    joinPoint.getSignature().getName());
            throw new BusinessException(ResultCode.FORBIDDEN.getCode(), "无管理员权限");
        }
        log.debug("[AdminOnly] 管理员放行: {}", user.getUsername());
    }
}
