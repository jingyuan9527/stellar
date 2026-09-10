package com.stellar.interceptor;

import cn.dev33.satoken.stp.StpUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * MCP 端点登录拦截器：MCP 端点是 RouterFunction（非 HandlerMethod），
 * {@link AuthInterceptor} 的 HandlerMethod 分支不会拦截，须单独强制登录。
 *
 * <p>复用 Sa-Token 登录态：SSE/Streamable HTTP 建连与工具调用均要求携带
 * {@code Authorization: Bearer <token>}，未登录抛 {@code NotLoginException}
 * 由全局异常处理转 401，防止匿名客户端直连 MCP 端点。
 *
 * @author stellar
 */
@Slf4j
public class McpAuthInterceptor implements HandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        StpUtil.checkLogin();
        return true;
    }
}