package com.stellar.shop.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 卡密自动生成参数：数量 + 可选渠道前缀。
 */
@Data
public class ShopCardKeyGenerateDTO {

    @NotNull(message = "生成数量不能为空")
    @Min(value = 1, message = "生成数量至少 1")
    @Max(value = 10000, message = "单次生成上限 10000")
    private Integer count;

    /** 可选前缀，便于按渠道区分（如 VIP-） */
    private String prefix;
}