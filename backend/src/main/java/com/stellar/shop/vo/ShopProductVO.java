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
}