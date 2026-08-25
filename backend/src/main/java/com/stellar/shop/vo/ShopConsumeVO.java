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
}