package com.stellar.shop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 卡密钥库存池。下单交付时原子取一条未售卡密绑定订单。
 */
@Data
@TableName("shop_card_key")
public class ShopCardKey {

    /** 状态：未售 */
    public static final int STATUS_UNSOLD = 0;
    /** 状态：已售但尚未核销 */
    public static final int STATUS_SOLD = 1;
    /** 状态：已核销 */
    public static final int STATUS_CONSUMED = 2;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 商品 ID */
    private Long productId;

    /** 卡密钥值（核心交付物） */
    private String cardNo;

    /** 状态: 0未售 1已售已交付 2已核销 */
    private Integer status;

    /** 售出后绑定订单（未售为 null） */
    private Long orderId;

    private LocalDateTime createTime;
}