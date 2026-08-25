package com.stellar.shop.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 订单视图。
 */
@Data
public class ShopOrderVO {

    private Long id;
    private String orderNo;
    private Long productId;
    private String productName;
    private String buyerEmail;
    private Integer status;
    /** 交付的卡密钥（已交付后可见，待支付为 null） */
    private String cardNo;
    private LocalDateTime paidAt;
    private LocalDateTime createTime;
}