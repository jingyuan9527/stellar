package com.stellar.shop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 订单。状态机：待支付 →(admin 标已支付)→ 已交付 →(兑换/登记核销)→ 已核销；待支付 →(admin 取消)→ 已取消。
 */
@Data
@TableName("shop_order")
public class ShopOrder {

    /** 状态：待支付 */
    public static final int STATUS_PENDING = 0;
    /** 状态：已交付（admin 标已支付并交付卡密） */
    public static final int STATUS_PAID = 1;
    /** 状态：已核销 */
    public static final int STATUS_CONSUMED = 2;
    /** 状态：已取消 */
    public static final int STATUS_CANCELLED = 3;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单号（展示用，插入前生成：SO+时间戳+随机） */
    private String orderNo;

    /** 下单用户 ID */
    private Long userId;

    /** 下单时填写的买家邮箱（交付主渠道） */
    private String buyerEmail;

    /** 商品 ID */
    private Long productId;

    /** 订单金额 */
    private BigDecimal amount;

    /** 状态: 0待支付 1已交付 2已核销 3已取消 */
    private Integer status;

    /** 交付的卡密钥 ID */
    private Long cardKeyId;

    /** 交付时间（标已支付时刻） */
    private LocalDateTime paidAt;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}