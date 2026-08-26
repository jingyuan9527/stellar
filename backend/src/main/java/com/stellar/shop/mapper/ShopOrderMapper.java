package com.stellar.shop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.shop.entity.ShopOrder;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ShopOrderMapper extends BaseMapper<ShopOrder> {

    /**
     * 行锁读订单：交付/核销等状态变更前先锁订单行，串行化同一订单的并发状态流转
     * （防两笔交付事务各取一张卡密 → 一单卖两张）。
     */
    @Select("SELECT * FROM shop_order WHERE id = #{id} FOR UPDATE")
    ShopOrder selectByIdForUpdate(@Param("id") Long id);
}