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
    /** 商品兑换内容：仅核销后返回，文本(如链接) */
    private String contentText;
    /** 商品兑换内容：仅核销后返回，图片URL */
    private String contentImage;
    private LocalDateTime paidAt;
    private LocalDateTime createTime;
}