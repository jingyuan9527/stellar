package com.stellar.infra;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;

public final class SubjectUtils {

    private SubjectUtils() {}

    public static String subjectType() {
        return StpUtil.isLogin() ? "account" : "ip";
    }

    public static String subjectId(HttpServletRequest request) {
        return StpUtil.isLogin() ? StpUtil.getLoginIdAsString() : getClientIp(request);
    }

    /**
     * 无 request 入参版（Service 层用）。
     * <p>只能在请求线程调用——异步线程无 web 上下文，{@code StpUtil.isLogin()} 会抛异常
     * （见 docs/guide/gotchas.md「异步线程无 web 上下文」）。异步场景请在主线程解析后把
     * type/id 一路透传给被调用方。
     */
    public static String subjectId() {
        return StpUtil.isLogin() ? StpUtil.getLoginIdAsString() : WebUtils.getClientIp();
    }

    public static String subjectKey(HttpServletRequest request) {
        return subjectType() + ":" + subjectId(request);
    }

    public static String getClientIp(HttpServletRequest request) {
        return WebUtils.getClientIp(request);
    }
}
