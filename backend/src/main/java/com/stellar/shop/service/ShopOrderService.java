package com.stellar.shop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.shop.dto.ShopOrderCreateDTO;
import com.stellar.shop.entity.ShopCardKey;
import com.stellar.shop.entity.ShopOrder;
import com.stellar.shop.entity.ShopProduct;
import com.stellar.shop.mapper.ShopCardKeyMapper;
import com.stellar.shop.mapper.ShopOrderMapper;
import com.stellar.shop.mapper.ShopProductMapper;
import com.stellar.shop.vo.ShopOrderVO;
import com.stellar.infra.notify.OutboundNotifier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

/**
 * 订单服务：下单、admin 标记已支付（交付卡密）、取消。
 * <p>交付原子性：标记已支付事务内 FOR UPDATE 取一条未售卡密，绑订单置已售，两个订单不会撞卡。
 * 下单不预扣库存，交付时才扣（Q9-B'）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShopOrderService {

    private static final DateTimeFormatter ORDER_NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ShopOrderMapper orderMapper;
    private final ShopProductMapper productMapper;
    private final ShopCardKeyMapper cardKeyMapper;
    private final ShopNotifyService notifyService;
    private final OutboundNotifier outboundNotifier;

    /**
     * 下单（登录用户）：创建待支付订单，发下单确认邮件。
     * 库存不预扣，交付时（admin 标已支付）才原子取卡。
     */
    @Transactional
    public ShopOrderVO placeOrder(Long userId, ShopOrderCreateDTO dto) {
        ShopProduct product = productMapper.selectById(dto.getProductId());
        if (product == null) {
            throw new BusinessException("商品不存在");
        }
        if (product.getStatus() == null || product.getStatus() != 1) {
            throw new BusinessException("商品已下架");
        }
        ShopOrder order = new ShopOrder();
        order.setUserId(userId);
        order.setBuyerEmail(dto.getBuyerEmail());
        order.setProductId(product.getId());
        order.setAmount(product.getPrice());
        order.setStatus(ShopOrder.STATUS_PENDING);
        // 订单号插入前生成，避免 order_no NOT NULL + 两步写（先插入再派生）。
        // 格式：SO + 时间戳(yyyyMMddHHmmss) + 4位随机，碰撞已在生产层基本可忽略
        order.setOrderNo(generateOrderNo());
        order.setCreateTime(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.insert(order);

        log.info("[订单] 下单 userId={} orderId={} orderNo={} product={} email={}",
                userId, order.getId(), order.getOrderNo(), product.getName(), dto.getBuyerEmail());
        // 邮件发送失败不阻断下单主流程（EmailSender 内部捕获）
        afterCommit(() -> notifyService.sendOrderPlaced(order.getBuyerEmail(), order.getOrderNo(), product.getName(), product.getPrice().toString()));
        return toVO(order, product, null);
    }

    /**
     * 通知/邮件放事务提交后发送，避免外部 IO 拉长事务持连接时间；
     * 无事务上下文（单元测试/裸调用）时立即执行，语义不变。
     */
    private void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /** 生成订单号：SO + 时间戳 + 4位随机，保证插入时不违背 order_no NOT NULL。 */
    private String generateOrderNo() {
        return "SO" + LocalDateTime.now().format(ORDER_NO_FMT) + ThreadLocalRandom.current().nextInt(1000, 10000);
    }

    /**
     * admin 标记已支付：即为交付触发点——事务内取一条未售卡密绑定订单，置已交付，发交付邮件。
     *
     * @param operatorId 操作人（admin）id
     */
    @Transactional
    public ShopOrderVO markPaid(Long orderId, Long operatorId) {
        // 先锁订单行：并发交付同一订单时后者在此排队，拿到锁后状态已非待支付直接拒绝，
        // 防两事务各取一张未售卡密（一单卖两张、重复发卡）
        ShopOrder order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (order.getStatus() != ShopOrder.STATUS_PENDING) {
            throw new BusinessException("订单状态非待支付，无法交付");
        }
        ShopProduct product = productMapper.selectById(order.getProductId());
        // 原子取一条未售卡密（行锁；无卡则交付失败，订单保持待支付）
        ShopCardKey key = cardKeyMapper.selectOneUnsoldForUpdate(order.getProductId());
        if (key == null) {
            log.warn("[交付] 库存不足: productId={} orderId={}，订单保持待支付，需人工补库存或取消", order.getProductId(), orderId);
            throw new BusinessException("库存不足，暂无法交付，请先补充卡密");
        }
        key.setStatus(ShopCardKey.STATUS_SOLD);
        key.setOrderId(order.getId());
        cardKeyMapper.updateById(key);

        order.setStatus(ShopOrder.STATUS_PAID);
        order.setCardKeyId(key.getId());
        order.setPaidAt(LocalDateTime.now());
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);

        log.info("[交付] operatorId={} orderId={} cardKeyId={} 已交付", operatorId, orderId, key.getId());
        afterCommit(() -> {
            outboundNotifier.push("shop.order", "订单已交付", "订单号 " + order.getOrderNo() + " 已交付");
            notifyService.sendDelivered(order.getBuyerEmail(), order.getOrderNo(),
                    product != null ? product.getName() : "", key.getCardNo());
        });
        return toVO(order, product, key.getCardNo());
    }

    /**
     * 补发交付邮件（admin）：仅已交付订单可补发，重发含卡密钥的交付邮件。
     * 用于首次交付邮件发送失败后的人工补救。
     */
    @Transactional
    public void resendEmail(Long orderId, Long operatorId) {
        ShopOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (order.getStatus() != ShopOrder.STATUS_PAID) {
            throw new BusinessException("仅已交付订单可补发交付邮件");
        }
        if (order.getCardKeyId() == null) {
            throw new BusinessException("订单未绑定卡密钥，无法补发");
        }
        ShopProduct product = productMapper.selectById(order.getProductId());
        ShopCardKey key = cardKeyMapper.selectById(order.getCardKeyId());
        log.info("[邮件补发] operatorId={} orderId={} orderNo={} to={}",
                operatorId, orderId, order.getOrderNo(), order.getBuyerEmail());
        // 发送失败不抛（EmailSender 内部捕获并记日志）
        notifyService.sendDelivered(order.getBuyerEmail(), order.getOrderNo(),
                product != null ? product.getName() : "", key.getCardNo());
    }

    /**
     * 买家取消自己的待支付订单。
     * <p>行锁读订单：与 markPaid 并发时串行化，拿到锁后状态已非待支付直接拒绝，
     * 防「取消与交付同时进行」各改一半状态。
     */
    @Transactional
    public void cancelMine(Long userId, Long orderId) {
        ShopOrder order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!order.getUserId().equals(userId)) {
            throw new BusinessException("无权操作该订单");
        }
        if (order.getStatus() != ShopOrder.STATUS_PENDING) {
            throw new BusinessException("仅待支付订单可取消");
        }
        order.setStatus(ShopOrder.STATUS_CANCELLED);
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);
        log.info("[订单] 买家自助取消 userId={} orderId={}", userId, orderId);
    }

    /**
     * 取消待支付订单（admin）。已交付/已核销订单不可取消。
     * <p>行锁读订单：与 markPaid 并发时串行化，拿到锁后状态已非待支付直接拒绝，
     * 防「取消读到旧态 PENDING 后覆盖已交付状态」。
     */
    @Transactional
    public void cancel(Long orderId, Long operatorId) {
        ShopOrder order = orderMapper.selectByIdForUpdate(orderId);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (order.getStatus() != ShopOrder.STATUS_PENDING) {
            throw new BusinessException("仅待支付订单可取消");
        }
        order.setStatus(ShopOrder.STATUS_CANCELLED);
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);
        log.info("[订单] 取消 operatorId={} orderId={}", operatorId, orderId);
    }

    /** 买家我的订单列表（仅本人）。 */
    public List<ShopOrderVO> listMine(Long userId) {
        return buildVOs(orderMapper.selectList(new LambdaQueryWrapper<ShopOrder>()
                .eq(ShopOrder::getUserId, userId)
                .orderByDesc(ShopOrder::getId)));
    }

    /** 后台全部订单列表。 */
    public List<ShopOrderVO> listAll() {
        return buildVOs(orderMapper.selectList(new LambdaQueryWrapper<ShopOrder>()
                .orderByDesc(ShopOrder::getId)));
    }

    /** 订单详情：买家仅可看自己的，admin 可看全部。 */
    public ShopOrderVO detail(Long orderId, Long userId, boolean isAdmin) {
        ShopOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (!isAdmin && !order.getUserId().equals(userId)) {
            throw new BusinessException("无权查看该订单");
        }
        return buildVO(order);
    }

    private ShopOrderVO buildVO(ShopOrder order) {
        ShopProduct product = productMapper.selectById(order.getProductId());
        ShopCardKey key = order.getCardKeyId() == null ? null : cardKeyMapper.selectById(order.getCardKeyId());
        String cardNo = key != null ? key.getCardNo() : null;
        return toVO(order, product, cardNo);
    }

    /**
     * 列表批量组装：商品/卡密各一次 IN 预载，替代逐单两次查询（列表页 N+1）。
     */
    private List<ShopOrderVO> buildVOs(List<ShopOrder> orders) {
        if (orders.isEmpty()) {
            return new ArrayList<>();
        }
        Set<Long> productIds = orders.stream().map(ShopOrder::getProductId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Set<Long> cardKeyIds = orders.stream().map(ShopOrder::getCardKeyId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, ShopProduct> products = productIds.isEmpty() ? Map.of()
                : productMapper.selectBatchIds(productIds).stream()
                        .collect(Collectors.toMap(ShopProduct::getId, p -> p));
        Map<Long, String> cardNos = cardKeyIds.isEmpty() ? Map.of()
                : cardKeyMapper.selectBatchIds(cardKeyIds).stream()
                        .collect(Collectors.toMap(ShopCardKey::getId, ShopCardKey::getCardNo));
        return orders.stream()
                .map(o -> toVO(o,
                        products.get(o.getProductId()),
                        o.getCardKeyId() == null ? null : cardNos.get(o.getCardKeyId())))
                .collect(Collectors.toList());
    }

    private ShopOrderVO toVO(ShopOrder o, ShopProduct product, String cardNo) {
        ShopOrderVO vo = new ShopOrderVO();
        vo.setId(o.getId());
        vo.setOrderNo(o.getOrderNo());
        vo.setProductId(o.getProductId());
        vo.setProductName(product != null ? product.getName() : null);
        vo.setBuyerEmail(o.getBuyerEmail());
        vo.setStatus(o.getStatus());
        vo.setCardNo(cardNo);
        // 兑换内容仅核销后可见（交付物在核销前不随订单泄露）
        if (o.getStatus() != null && o.getStatus() == ShopOrder.STATUS_CONSUMED && product != null) {
            vo.setContentText(product.getContentText());
            vo.setContentImage(product.getContentImage());
        }
        vo.setPaidAt(o.getPaidAt());
        vo.setCreateTime(o.getCreateTime());
        return vo;
    }
}