package com.stellar.shop.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 下单参数：登录用户下单，填买家邮箱（交付主渠道）。
 */
@Data
public class ShopOrderCreateDTO {

    @NotNull(message = "商品不能为空")
    private Long productId;

    @NotBlank(message = "邮箱不能为空")
    @Email(message = "邮箱格式不正确")
    private String buyerEmail;
}