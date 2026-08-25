package com.stellar.shop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 虚拟商品。
 */
@Data
@TableName("shop_product")
public class ShopProduct {

    /** 可售卡密钥状态：未售（库存计数依赖此值） */
    public static final int CARD_UNSOLD = 0;

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 商品名 */
    private String name;

    /** 图标 URL */
    private String icon;

    /** 商品描述 */
    private String description;

    /** 单价 */
    private BigDecimal price;

    /** 状态: 1上架 0下架 */
    private Integer status;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}