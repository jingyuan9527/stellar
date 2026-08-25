package com.stellar.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注仅管理员（后台）可访问的接口。
 *
 * <p>由 {@code AdminOnlyAspect} 识别：校验当前登录用户 id 是否命中
 * 配置的 {@code stellar.admin.users}（默认 admin）。命中即放行，否则 403。
 * 账号名单从 {@code application-local.yml} 读取后加入，不改代码。
 *
 * <p>仅覆盖已登录请求；游客访问受 {@link PublicAccess} 与鉴权拦截器单独约束。
 *
 * @author stellar
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AdminOnly {
}