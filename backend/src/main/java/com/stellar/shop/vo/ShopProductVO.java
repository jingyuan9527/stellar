package com.stellar.shop.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 商品视图（含库存）。
 */
@Data
public class ShopProductVO {

    private Long id;
    private String name;
    private String icon;
    private String description;
    private BigDecimal price;
    private Integer status;
    private Long stock;
    /** 兑换后展示内容：仅后台/详情接口返回，游客列表脱敏为 null */
    private String contentText;
    private String contentImage;
}