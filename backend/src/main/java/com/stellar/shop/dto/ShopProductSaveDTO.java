package com.stellar.shop.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 商品新增/编辑参数。
 */
@Data
public class ShopProductSaveDTO {

    @NotBlank(message = "商品名不能为空")
    private String name;

    private String icon;

    private String description;

    @NotNull(message = "单价不能为空")
    @DecimalMin(value = "0.0", message = "单价不能为负")
    private BigDecimal price;

    @NotNull(message = "状态不能为空")
    private Integer status;

    /** 兑换后展示的文本内容(如链接)，可空 */
    private String contentText;

    /** 兑换后展示的图片URL，可空 */
    private String contentImage;
}