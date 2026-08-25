package com.stellar.shop.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.common.BusinessException;
import com.stellar.shop.dto.ShopConsumeDTO;
import com.stellar.shop.entity.ShopCardKey;
import com.stellar.shop.entity.ShopConsume;
import com.stellar.shop.entity.ShopOrder;
import com.stellar.shop.mapper.ShopCardKeyMapper;
import com.stellar.shop.mapper.ShopConsumeMapper;
import com.stellar.shop.mapper.ShopOrderMapper;
import com.stellar.shop.vo.ShopConsumeVO;
import com.stellar.system.service.UserService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 兑换核销服务：买家前台自助兑换 + 后台兜底登记。
 * <p>核销动作：建兑换单据 + 卡密置已核销 + 订单置已核销，单事务保证一致性。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShopConsumeService {

    private final ShopCardKeyMapper cardKeyMapper;
    private final ShopOrderMapper orderMapper;
    private final ShopConsumeMapper consumeMapper;
    private final UserService userService;

    /**
     * 前台自助兑换：买家提交卡密钥 + 所得说明。
     * 校验：卡密已售出（已交付）、未被核销；仅卡密所属订单的买家本人可兑换。
     */
    @Transactional
    public ShopConsumeVO consumeOwn(Long userId, ShopConsumeDTO dto) {
        ShopCardKey key = findByNo(dto.getCardNo());
        if (key.getStatus() == ShopCardKey.STATUS_UNSOLD) {
            throw new BusinessException("该卡密钥尚未交付，无法兑换");
        }
        if (key.getStatus() == ShopCardKey.STATUS_CONSUMED) {
            throw new BusinessException("该卡密钥已兑换过");
        }
        ShopOrder order = orderMapper.selectById(key.getOrderId());
        if (order == null) {
            throw new BusinessException("卡密关联订单不存在");
        }
        // 仅卡密所属订单买家本人能兑（防拿他人卡密兑换）
        if (!order.getUserId().equals(userId)) {
            throw new BusinessException("只能兑换自己订单的卡密");
        }
        return doConsume(order, key, dto.getExchangeNote(), userId);
    }

    /**
     * 后台兜底核销登记：admin 为订单代登记核销（买家线下/别处已兑换）。
     */
    @Transactional
    public ShopConsumeVO consumeByAdmin(Long orderId, String exchangeNote, Long operatorId) {
        ShopOrder order = orderMapper.selectById(orderId);
        if (order == null) {
            throw new BusinessException("订单不存在");
        }
        if (order.getStatus() != ShopOrder.STATUS_PAID) {
            throw new BusinessException("订单尚未交付，无法核销");
        }
        ShopCardKey key = cardKeyMapper.selectById(order.getCardKeyId());
        if (key == null || key.getStatus() == ShopCardKey.STATUS_CONSUMED) {
            throw new BusinessException("卡密已核销或不存在");
        }
        return doConsume(order, key, exchangeNote, operatorId);
    }

    private ShopConsumeVO doConsume(ShopOrder order, ShopCardKey key, String note, Long operatorId) {
        key.setStatus(ShopCardKey.STATUS_CONSUMED);
        cardKeyMapper.updateById(key);

        ShopConsume consume = new ShopConsume();
        consume.setOrderId(order.getId());
        consume.setCardKeyId(key.getId());
        consume.setExchangeNote(note == null ? "" : note);
        consume.setOperatorId(operatorId);
        consume.setCreateTime(LocalDateTime.now());
        consumeMapper.insert(consume);

        order.setStatus(ShopOrder.STATUS_CONSUMED);
        order.setUpdateTime(LocalDateTime.now());
        orderMapper.updateById(order);

        log.info("[核销] operatorId={} orderId={} cardKeyId={} note={}", operatorId, order.getId(), key.getId(), note);
        return toVO(consume, order);
    }

    private ShopCardKey findByNo(String cardNo) {
        ShopCardKey key = cardKeyMapper.selectOne(new LambdaQueryWrapper<ShopCardKey>()
                .eq(ShopCardKey::getCardNo, cardNo)
                .last("LIMIT 1"));
        if (key == null) {
            throw new BusinessException("卡密钥不存在");
        }
        return key;
    }

    /** 后台兑换单据列表。 */
    public List<ShopConsumeVO> listAll() {
        return consumeMapper.selectList(new LambdaQueryWrapper<ShopConsume>()
                        .orderByDesc(ShopConsume::getId))
                .stream().map(c -> toVO(c, orderMapper.selectById(c.getOrderId())))
                .collect(Collectors.toList());
    }

    private ShopConsumeVO toVO(ShopConsume c, ShopOrder order) {
        ShopConsumeVO vo = new ShopConsumeVO();
        vo.setId(c.getId());
        vo.setOrderId(c.getOrderId());
        vo.setOrderNo(order != null ? order.getOrderNo() : null);
        vo.setCardKeyId(c.getCardKeyId());
        vo.setExchangeNote(c.getExchangeNote());
        vo.setOperatorId(c.getOperatorId());
        vo.setCreateTime(c.getCreateTime());
        if (c.getOperatorId() != null) {
            var user = userService.getById(c.getOperatorId());
            vo.setOperatorName(user != null ? user.getUsername() : null);
        }
        return vo;
    }
}