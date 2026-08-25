package com.stellar.shop.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 后台兜底核销登记参数。
 */
@Data
public class ShopAdminConsumeDTO {

    @NotNull(message = "订单不能为空")
    private Long orderId;

    /** 兑换所得说明（后台登记填） */
    private String exchangeNote;
}