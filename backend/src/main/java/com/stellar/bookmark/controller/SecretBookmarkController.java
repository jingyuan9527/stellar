package com.stellar.bookmark.controller;

import com.stellar.annotation.Log;
import com.stellar.bookmark.dto.SecretAuthDTO;
import com.stellar.bookmark.dto.SecretItemsDTO;
import com.stellar.bookmark.dto.SecretModeDTO;
import com.stellar.bookmark.dto.SecretPasswordDTO;
import com.stellar.bookmark.service.SecretBookmarkService;
import com.stellar.bookmark.vo.BookmarkVO;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.common.annotation.PublicAccess;
import com.stellar.common.annotation.RateLimit;
import com.stellar.enums.OperationType;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 密藏书签：独立于公开/私有的可见性，支持三种访问模式——仅 token（默认）、
 * 仅密码（固定入口）、token+密码。公开接口 {@code @PublicAccess}+限流防爆破，
 * token/sid/密码无效一律 404（防探测）；配置接口 {@code @AdminOnly}
 * （token 生成/重置、密码设置、访问模式切换）。
 */
@Slf4j
@RestController
@RequestMapping("/bookmarks/secret")
@RequiredArgsConstructor
public class SecretBookmarkController {

    private final SecretBookmarkService secretBookmarkService;

    // ===== 公开访问（游客持链接可达） =====

    /** 校验访问口径，返回是否需密码；token 类模式 token 无效 404，password 模式固定入口无需 token。 */
    @GetMapping("/info")
    @PublicAccess
    @RateLimit(daily = 60)
    @Log(title = "密藏书签", type = OperationType.QUERY)
    public Result<Map<String, Object>> info(@RequestParam(required = false) String token) {
        return Result.success(Map.of("needPassword", secretBookmarkService.needPassword(token)));
    }

    /** 密码解锁：验 token+密码，成功下发 sid+expireAt；token/密码错 404。 */
    @PostMapping("/auth")
    @PublicAccess
    @RateLimit(daily = 30)
    @Log(title = "密藏书签", type = OperationType.OTHER)
    public Result<SecretBookmarkService.AuthResult> auth(@Valid @RequestBody SecretAuthDTO dto) {
        return Result.success(secretBookmarkService.auth(dto.getToken(), dto.getPassword()));
    }

    /** 密藏列表：验 token+sid，返回脱敏书签；无效 404。 */
    @PostMapping("/items")
    @PublicAccess
    @RateLimit(daily = 120)
    @Log(title = "密藏书签", type = OperationType.QUERY)
    public Result<List<BookmarkVO>> items(@Valid @RequestBody SecretItemsDTO dto) {
        return Result.success(secretBookmarkService.items(dto.getToken(), dto.getSid()));
    }

    /** 上锁：验 token+sid，使该 sid 立即失效；无效 404。 */
    @PostMapping("/lock")
    @PublicAccess
    @RateLimit(daily = 30)
    @Log(title = "密藏书签", type = OperationType.UPDATE)
    public Result<Void> lock(@Valid @RequestBody SecretItemsDTO dto) {
        secretBookmarkService.lock(dto.getToken(), dto.getSid());
        return Result.success();
    }

    // ===== 管理配置 =====

    /** 读取密藏配置（token 为空自动生成）；返回 token/needPassword/url。 */
    @GetMapping("/config")
    @AdminOnly
    @Log(title = "密藏书签", type = OperationType.QUERY)
    public Result<Map<String, Object>> config() {
        return Result.success(secretBookmarkService.config());
    }

    /** 重置 token（旧 token 与旧 sid 全部失效）。 */
    @PostMapping("/config/reset-token")
    @AdminOnly
    @Log(title = "密藏书签", type = OperationType.UPDATE)
    public Result<Map<String, Object>> resetToken() {
        return Result.success(Map.of("token", secretBookmarkService.resetToken()));
    }

    /** 设置/清除密码（空=清除，仅 token 模式下允许清除）。 */
    @PutMapping("/config/password")
    @AdminOnly
    @Log(title = "密藏书签", type = OperationType.UPDATE)
    public Result<Void> setPassword(@Valid @RequestBody SecretPasswordDTO dto) {
        secretBookmarkService.setPassword(dto.getPassword());
        return Result.success();
    }

    /** 切换访问模式（token/password/token_password）；密码类模式要求已设密码，返回刷新后的配置。 */
    @PutMapping("/config/mode")
    @AdminOnly
    @Log(title = "密藏书签", type = OperationType.UPDATE)
    public Result<Map<String, Object>> setMode(@Valid @RequestBody SecretModeDTO dto) {
        return Result.success(secretBookmarkService.setMode(dto.getMode()));
    }
}