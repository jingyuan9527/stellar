package com.stellar.shop.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 前台自助兑换参数：买家提交卡密钥 + 所得说明。
 */
@Data
public class ShopConsumeDTO {

    @NotBlank(message = "卡密钥不能为空")
    private String cardNo;

    /** 兑换所得说明（买家填写，后台兑项留空由后台填） */
    private String exchangeNote;
}