package com.stellar.shop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.shop.dto.ShopCardKeyGenerateDTO;
import com.stellar.shop.dto.ShopCardKeyImportDTO;
import com.stellar.shop.dto.ShopProductSaveDTO;
import com.stellar.shop.entity.ShopCardKey;
import com.stellar.shop.entity.ShopOrder;
import com.stellar.shop.entity.ShopProduct;
import com.stellar.shop.mapper.ShopCardKeyMapper;
import com.stellar.shop.mapper.ShopOrderMapper;
import com.stellar.shop.mapper.ShopProductMapper;
import com.stellar.shop.vo.ShopProductVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 商品服务：商品 CRUD + 卡密钥导入 + 库存统计。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShopProductService {

    private final ShopProductMapper productMapper;
    private final ShopCardKeyMapper cardKeyMapper;
    private final ShopOrderMapper orderMapper;

    /** 游客可浏览的上架商品列表（附库存数）。兑换内容不暴露。 */
    public List<ShopProductVO> listOnShelf() {
        List<ShopProduct> products = productMapper.selectList(new LambdaQueryWrapper<ShopProduct>()
                .eq(ShopProduct::getStatus, 1)
                .orderByAsc(ShopProduct::getId));
        return toVOs(products, false);
    }

    /** 后台商品全量列表（含下架），附库存，含兑换内容。 */
    public List<ShopProductVO> listAll() {
        List<ShopProduct> products = productMapper.selectList(new LambdaQueryWrapper<ShopProduct>()
                .orderByDesc(ShopProduct::getId));
        return toVOs(products, true);
    }

    public ShopProductVO get(Long id) {
        ShopProduct product = productMapper.selectById(id);
        if (product == null) {
            throw new BusinessException("商品不存在");
        }
        return toVO(product, countUnsold(id), true);
    }

    public long countUnsold(Long productId) {
        return cardKeyMapper.selectCount(new LambdaQueryWrapper<ShopCardKey>()
                .eq(ShopCardKey::getProductId, productId)
                .eq(ShopCardKey::getStatus, ShopCardKey.STATUS_UNSOLD));
    }

    /**
     * 列表组装：未售余量一次 GROUP BY 预载，替代逐商品 COUNT 的 N+1。
     *
     * @param includeContent 兑换内容仅后台列表可见，游客上架列表传 false
     */
    private List<ShopProductVO> toVOs(List<ShopProduct> products, boolean includeContent) {
        if (products.isEmpty()) {
            return List.of();
        }
        List<Long> ids = products.stream().map(ShopProduct::getId).toList();
        Map<Long, Long> unsoldMap = cardKeyMapper.countUnsoldGrouped(ids).stream()
                .filter(m -> m.get("productId") != null && m.get("cnt") != null)
                .collect(Collectors.toMap(
                        m -> ((Number) m.get("productId")).longValue(),
                        m -> ((Number) m.get("cnt")).longValue()));
        return products.stream()
                .map(p -> toVO(p, unsoldMap.getOrDefault(p.getId(), 0L), includeContent))
                .collect(Collectors.toList());
    }

    @Transactional
    public void create(ShopProductSaveDTO dto) {
        ShopProduct product = new ShopProduct();
        apply(dto, product);
        product.setCreateTime(LocalDateTime.now());
        product.setUpdateTime(LocalDateTime.now());
        productMapper.insert(product);
        log.info("[商品] 新增 id={} name={} price={}", product.getId(), product.getName(), product.getPrice());
    }

    @Transactional
    public void update(Long id, ShopProductSaveDTO dto) {
        ShopProduct product = productMapper.selectById(id);
        if (product == null) {
            throw new BusinessException("商品不存在");
        }
        apply(dto, product);
        product.setUpdateTime(LocalDateTime.now());
        productMapper.updateById(product);
        log.info("[商品] 更新 id={} name={} status={}", id, product.getName(), product.getStatus());
    }

    @Transactional
    public void delete(Long id) {
        // 存在非已取消订单（待支付/已交付/已核销）即禁删：防活订单 product_id 悬空。
        // 纯已取消订单不阻断——死数据不值得永久锁死商品删除。
        long activeOrders = orderMapper.selectCount(new LambdaQueryWrapper<ShopOrder>()
                .eq(ShopOrder::getProductId, id)
                .ne(ShopOrder::getStatus, ShopOrder.STATUS_CANCELLED));
        if (activeOrders > 0) {
            throw new BusinessException("该商品存在未取消的订单，禁止删除");
        }
        // 该商品若已有售出卡密/订单则不可删，防订单联查悬空。
        long sold = cardKeyMapper.selectCount(new LambdaQueryWrapper<ShopCardKey>()
                .eq(ShopCardKey::getProductId, id)
                .ne(ShopCardKey::getStatus, ShopCardKey.STATUS_UNSOLD));
        if (sold > 0) {
            throw new BusinessException("该商品已有售出/核销卡密，禁止删除");
        }
        // 未售卡密一并删除（不可售库存随商品销毁）
        cardKeyMapper.delete(new LambdaQueryWrapper<ShopCardKey>()
                .eq(ShopCardKey::getProductId, id));
        productMapper.deleteById(id);
        log.info("[商品] 删除 id={} 并清除未售卡密", id);
    }

    /**
     * 卡密文本导入：每行一条（支持「卡号」单值），逐行校验，去重后入库。
     *
     * @return 成功导入条数
     */
    @Transactional
    public int importCardKeys(Long productId, ShopCardKeyImportDTO dto) {
        if (productMapper.selectById(productId) == null) {
            throw new BusinessException("商品不存在");
        }
        List<String> lines = dto.extractLines();
        if (lines.isEmpty()) {
            throw new BusinessException("卡密内容为空");
        }
        // 同批内去重；跨批重复先查库过滤——PG 中事务内语句失败即 abort 整个事务，
        // 不能靠插入时捕获唯一索引冲突实现"跳过重复"
        Set<String> batchSeen = new HashSet<>();
        List<String> candidates = lines.stream()
                .map(String::trim)
                .filter(l -> !l.isEmpty() && batchSeen.add(l))
                .toList();
        Set<String> existing = candidates.isEmpty() ? Set.of() : cardKeyMapper.selectList(
                        new LambdaQueryWrapper<ShopCardKey>()
                                .eq(ShopCardKey::getProductId, productId)
                                .in(ShopCardKey::getCardNo, candidates))
                .stream().map(ShopCardKey::getCardNo).collect(Collectors.toSet());
        int imported = 0;
        int skipped = lines.size() - candidates.size();
        for (String cardNo : candidates) {
            if (existing.contains(cardNo)) {
                skipped++;
                continue;
            }
            ShopCardKey key = new ShopCardKey();
            key.setProductId(productId);
            key.setCardNo(cardNo);
            key.setStatus(ShopCardKey.STATUS_UNSOLD);
            key.setCreateTime(LocalDateTime.now());
            cardKeyMapper.insert(key);
            imported++;
        }
        log.info("[卡密导入] productId={} 总行数={} 导入={} 跳过={}", productId, lines.size(), imported, skipped);
        return imported;
    }

    /** 生成字符池：大写字母 + 数字（去掉易混淆 O/0/I/1）。 */
    private static final String CHARSET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RNG = new SecureRandom();

    /**
     * 自动生成卡密：固定 16 位（4-4-4-4 分组），可选前缀。
     * 同批内确保不重复；跨批已存在在插入前查重跳过（PG 事务内不能靠捕获冲突重试）。
     *
     * @return 成功生成条数
     */
    @Transactional
    public int generateCardKeys(Long productId, ShopCardKeyGenerateDTO dto) {
        if (productMapper.selectById(productId) == null) {
            throw new BusinessException("商品不存在");
        }
        int count = dto.getCount();
        String prefix = (dto.getPrefix() != null) ? dto.getPrefix().toUpperCase() : "";
        Set<String> batchSeen = new HashSet<>();
        int imported = 0;
        int retries = 0;
        int maxRetries = count * 3; // 碰撞兜底，避免无限循环
        while (imported < count && retries < maxRetries) {
            retries++;
            String raw = randomRaw16();
            String cardNo = prefix + formatGrouped(raw);
            if (!batchSeen.add(cardNo)) continue;
            // 插入前查重：PG 事务内唯一索引冲突会 abort 整个事务，不能靠 catch 重试
            boolean exists = cardKeyMapper.selectCount(new LambdaQueryWrapper<ShopCardKey>()
                    .eq(ShopCardKey::getCardNo, cardNo)) > 0;
            if (exists) continue;
            ShopCardKey key = new ShopCardKey();
            key.setProductId(productId);
            key.setCardNo(cardNo);
            key.setStatus(ShopCardKey.STATUS_UNSOLD);
            key.setCreateTime(LocalDateTime.now());
            cardKeyMapper.insert(key);
            imported++;
        }
        log.info("[卡密生成] productId={} 期望={} 实际生成={} prefix={}", productId, count, imported, prefix);
        return imported;
    }

    /** 随机 16 位无分隔字符串 */
    private String randomRaw16() {
        char[] buf = new char[16];
        for (int i = 0; i < 16; i++) {
            buf[i] = CHARSET.charAt(RNG.nextInt(CHARSET.length()));
        }
        return new String(buf);
    }

    /** 4-4-4-4 分组：ABCD1234EF56GH78 → ABCD-1234-EF56-GH78 */
    private String formatGrouped(String raw) {
        return raw.substring(0, 4) + "-" + raw.substring(4, 8) + "-" + raw.substring(8, 12) + "-" + raw.substring(12, 16);
    }

    private void apply(ShopProductSaveDTO dto, ShopProduct product) {
        product.setName(dto.getName());
        product.setIcon(dto.getIcon());
        product.setDescription(dto.getDescription());
        product.setPrice(dto.getPrice());
        product.setStatus(dto.getStatus());
        product.setContentText(dto.getContentText());
        product.setContentImage(dto.getContentImage());
    }

    /**
     * @param includeContent 兑换内容仅后台可见；游客上架列表传 false 脱敏（未核销前不可泄露交付物）
     */
    private ShopProductVO toVO(ShopProduct p, long stock, boolean includeContent) {
        ShopProductVO vo = new ShopProductVO();
        vo.setId(p.getId());
        vo.setName(p.getName());
        vo.setIcon(p.getIcon());
        vo.setDescription(p.getDescription());
        vo.setPrice(p.getPrice());
        vo.setStatus(p.getStatus());
        vo.setStock(stock);
        if (includeContent) {
            vo.setContentText(p.getContentText());
            vo.setContentImage(p.getContentImage());
        }
        return vo;
    }
}