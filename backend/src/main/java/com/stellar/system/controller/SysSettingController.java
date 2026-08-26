package com.stellar.system.controller;

import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.enums.OperationType;
import com.stellar.system.service.SysSettingService;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 系统设置接口（仅管理员）。管理全局开关/单值配置，如 conch_ai_enabled。
 */
@Validated
@Slf4j
@RestController
@RequestMapping("/setting")
@RequiredArgsConstructor
public class SysSettingController {

    private final SysSettingService sysSettingService;

    @GetMapping("/{key}")
    @AdminOnly
    @Log(title = "系统设置", type = OperationType.QUERY)
    public Result<String> get(@PathVariable @NotBlank String key) {
        return Result.success(sysSettingService.get(key, null));
    }

    @PutMapping("/{key}")
    @AdminOnly
    @Log(title = "系统设置", type = OperationType.UPDATE)
    public Result<Void> set(@PathVariable @NotBlank String key, @RequestParam @NotBlank String value) {
        sysSettingService.set(key, value, null);
        return Result.success();
    }
}
