package com.stellar.shop.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 兑换/核销单据：买家前台兑换或后台兜底登记，含所得说明。
 */
@Data
@TableName("shop_consume")
public class ShopConsume {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 订单 ID */
    private Long orderId;

    /** 卡密钥 ID */
    private Long cardKeyId;

    /** 兑换所得说明（买家前台填 或 后台登记填） */
    private String exchangeNote;

    /** 登记人 ID（前台兑换为买家，后台登记为 admin） */
    private Long operatorId;

    private LocalDateTime createTime;
}