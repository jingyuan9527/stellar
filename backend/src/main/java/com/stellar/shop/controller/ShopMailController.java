package com.stellar.shop.controller;

import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.enums.OperationType;
import com.stellar.shop.dto.ShopMailConfigDTO;
import com.stellar.shop.service.ShopMailConfigService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 商城邮件/管理配置接口（仅管理员可操作）。
 */
@RestController
@RequestMapping("/shop/admin/mail-config")
@RequiredArgsConstructor
public class ShopMailController {

    private final ShopMailConfigService mailConfigService;

    /** 读取邮件配置（密码掩码返回）。 */
    @GetMapping
    @AdminOnly
    @Log(title = "邮件配置-查看", type = OperationType.QUERY)
    public Result<ShopMailConfigDTO> get() {
        return Result.success(mailConfigService.getMailConfig());
    }

    /** 保存邮件配置（密码为空串则不更新）。保存后立即生效。 */
    @PutMapping
    @AdminOnly
    @Log(title = "邮件配置-更新", type = OperationType.UPDATE)
    public Result<Void> update(@Valid @RequestBody ShopMailConfigDTO dto) {
        mailConfigService.saveMailConfig(dto);
        return Result.success();
    }
}
