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

    /** 行锁读卡密（按卡号，核销入口用）：串行化同一张卡的并发核销，防双插 shop_consume。 */
    @Select("SELECT * FROM shop_card_key WHERE card_no = #{cardNo} LIMIT 1 FOR UPDATE")
    ShopCardKey selectByCardNoForUpdate(@Param("cardNo") String cardNo);

    /** 行锁读卡密（按 id，后台核销登记用）。 */
    @Select("SELECT * FROM shop_card_key WHERE id = #{id} FOR UPDATE")
    ShopCardKey selectByIdForUpdate(@Param("id") Long id);

    /**
     * 按商品批量统计未售卡密（列表页一次 GROUP BY 替代逐商品 COUNT 的 N+1）。
     * 别名加双引号：PG 会把未引用的别名折叠为全小写，camelCase 取值会拿到 null。
     *
     * @return productId / cnt 两列
     */
    @Select("<script>SELECT product_id AS \"productId\", COUNT(*) AS \"cnt\" FROM shop_card_key " +
            "WHERE status = 0 AND product_id IN " +
            "<foreach collection='productIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach> " +
            "GROUP BY product_id</script>")
    java.util.List<java.util.Map<String, Object>> countUnsoldGrouped(
            @Param("productIds") java.util.Collection<Long> productIds);
}