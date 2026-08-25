package com.stellar.system.controller;

import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.PublicAccess;
import com.stellar.common.annotation.RateLimit;
import com.stellar.system.dto.LoginRequest;
import com.stellar.system.dto.LoginResult;
import com.stellar.system.dto.PwdResetByCodeRequest;
import com.stellar.system.dto.RegisterRequest;
import com.stellar.system.dto.SendPwdResetCodeRequest;
import com.stellar.enums.OperationType;
import com.stellar.system.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    @Log(title = "认证管理", type = OperationType.LOGIN)
    public Result<LoginResult> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        return Result.success(authService.login(request, httpRequest));
    }

    @PostMapping("/logout")
    @Log(title = "认证管理", type = OperationType.LOGOUT)
    public Result<Void> logout() {
        authService.logout();
        return Result.success();
    }

    /** 游客自助注册：@PublicAccess 放行 + 单日 IP 限流，开关与唯一性校验在 service */
    @PostMapping("/register")
    @PublicAccess
    @RateLimit(daily = 10)
    @Log(title = "认证管理", type = OperationType.INSERT)
    public Result<Void> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        authService.register(request, httpRequest);
        return Result.success();
    }

    /** 发送找回密码验证码（发码冷却/有效期在 service） */
    @PostMapping("/forgot-password/code")
    @PublicAccess
    @RateLimit(daily = 10)
    @Log(title = "认证管理", type = OperationType.QUERY)
    public Result<Void> sendResetCode(@Valid @RequestBody SendPwdResetCodeRequest request) {
        authService.sendPasswordResetCode(request.getUsername());
        return Result.success();
    }

    /** 凭邮箱验证码重置密码 */
    @PostMapping("/forgot-password/reset")
    @PublicAccess
    @RateLimit(daily = 10)
    @Log(title = "认证管理", type = OperationType.UPDATE)
    public Result<Void> resetByCode(@Valid @RequestBody PwdResetByCodeRequest request) {
        authService.resetPasswordByCode(request);
        return Result.success();
    }
}
