package com.stellar.shop.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 兑换核销单据视图。
 */
@Data
public class ShopConsumeVO {

    private Long id;
    private Long orderId;
    private String orderNo;
    private Long cardKeyId;
    private String exchangeNote;
    private Long operatorId;
    private String operatorName;
    private LocalDateTime createTime;
    /** 商品兑换内容：文本(如链接)，核销成功后返回 */
    private String contentText;
    /** 商品兑换内容：图片URL，核销成功后返回 */
    private String contentImage;
}