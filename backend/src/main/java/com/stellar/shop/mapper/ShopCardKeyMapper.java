package com.stellar.shop.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.stellar.shop.entity.ShopCardKey;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

public interface ShopCardKeyMapper extends BaseMapper<ShopCardKey> {

    /**
     * 原子取商品下第一条「未售」卡密钥并加行锁，防止并发交付撞到同一张卡。
     * 调用方需处于事务中；取到后立即更新 status=已售 并绑定 order_id 提交，锁即释放。
     */
    @Select("SELECT * FROM shop_card_key " +
            "WHERE product_id = #{productId} AND status = 0 " +
            "ORDER BY id LIMIT 1 FOR UPDATE")
    ShopCardKey selectOneUnsoldForUpdate(@Param("productId") Long productId);
}