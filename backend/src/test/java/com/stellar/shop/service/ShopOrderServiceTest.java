package com.stellar.shop.service;

import com.stellar.common.BusinessException;
import com.stellar.shop.dto.ShopCardKeyGenerateDTO;
import com.stellar.shop.dto.ShopOrderCreateDTO;
import com.stellar.shop.entity.ShopCardKey;
import com.stellar.shop.entity.ShopOrder;
import com.stellar.shop.entity.ShopProduct;
import com.stellar.shop.mapper.ShopCardKeyMapper;
import com.stellar.shop.mapper.ShopOrderMapper;
import com.stellar.shop.mapper.ShopProductMapper;
import com.stellar.shop.vo.ShopOrderVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * {@link ShopOrderService} 单测：下单流程、交付原子取卡、库存不足、状态机校验。
 */
@ExtendWith(MockitoExtension.class)
class ShopOrderServiceTest {

    @Mock
    private ShopOrderMapper orderMapper;
    @Mock
    private ShopProductMapper productMapper;
    @Mock
    private ShopCardKeyMapper cardKeyMapper;
    @Mock
    private ShopNotifyService notifyService;
    @Mock
    private com.stellar.infra.notify.OutboundNotifier outboundNotifier;

    private ShopOrderService service;

    @BeforeEach
    void setUp() {
        service = new ShopOrderService(orderMapper, productMapper, cardKeyMapper, notifyService, outboundNotifier);
    }

    private ShopProduct product(long id, int status, String price) {
        ShopProduct p = new ShopProduct();
        p.setId(id);
        p.setName("会员卡");
        p.setPrice(new BigDecimal(price));
        p.setStatus(status);
        return p;
    }

    @Test
    void placeOrder_下架商品拒绝() {
        when(productMapper.selectById(1L)).thenReturn(product(1L, 0, "9.90"));
        ShopOrderCreateDTO dto = new ShopOrderCreateDTO();
        dto.setProductId(1L);
        dto.setBuyerEmail("a@b.c");
        assertThrows(BusinessException.class, () -> service.placeOrder(100L, dto));
        verify(orderMapper, never()).insert(any(ShopOrder.class));
    }

    @Test
    void placeOrder_成功_待支付并发下单邮件() {
        when(productMapper.selectById(1L)).thenReturn(product(1L, 1, "9.90"));
        when(orderMapper.insert(any(ShopOrder.class))).thenAnswer(inv -> {
            inv.getArgument(0, ShopOrder.class).setId(5L);
            return 1;
        });
        ShopOrderCreateDTO dto = new ShopOrderCreateDTO();
        dto.setProductId(1L);
        dto.setBuyerEmail("buyer@example.com");

        ShopOrderVO vo = service.placeOrder(100L, dto);

        assertEquals(ShopOrder.STATUS_PENDING, vo.getStatus());
        // 订单号插入前生成（SO + 时间戳 + 随机）
        assertNotNull(vo.getOrderNo());
        assertTrue(vo.getOrderNo().startsWith("SO"));
        assertEquals(20, vo.getOrderNo().length());
        // 下单邮件随下单发送
        verify(notifyService).sendOrderPlaced("buyer@example.com", vo.getOrderNo(), "会员卡", "9.90");
    }

    @Test
    void markPaid_交付取卡_置已交付并发交付邮件() {
        ShopOrder order = new ShopOrder();
        order.setId(5L);
        order.setProductId(1L);
        order.setBuyerEmail("buyer@example.com");
        order.setOrderNo("SO00000005");
        order.setStatus(ShopOrder.STATUS_PENDING);
        when(orderMapper.selectByIdForUpdate(5L)).thenReturn(order);
        when(productMapper.selectById(1L)).thenReturn(product(1L, 1, "9.90"));
        ShopCardKey key = new ShopCardKey();
        key.setId(9L);
        key.setProductId(1L);
        key.setCardNo("XXXX-YYYY");
        when(cardKeyMapper.selectOneUnsoldForUpdate(1L)).thenReturn(key);

        ShopOrderVO vo = service.markPaid(5L, 1L);

        assertEquals(ShopOrder.STATUS_PAID, vo.getStatus());
        assertEquals("XXXX-YYYY", vo.getCardNo());
        // 卡密绑定订单并置已售
        ArgumentCaptor<ShopCardKey> keyCaptor = ArgumentCaptor.forClass(ShopCardKey.class);
        verify(cardKeyMapper).updateById(keyCaptor.capture());
        assertEquals(ShopCardKey.STATUS_SOLD, keyCaptor.getValue().getStatus());
        assertEquals(5L, keyCaptor.getValue().getOrderId());
        verify(notifyService).sendDelivered("buyer@example.com", "SO00000005", "会员卡", "XXXX-YYYY");
    }

    @Test
    void markPaid_库存不足_订单保持待支付() {
        ShopOrder order = new ShopOrder();
        order.setId(5L);
        order.setProductId(1L);
        order.setStatus(ShopOrder.STATUS_PENDING);
        when(orderMapper.selectByIdForUpdate(5L)).thenReturn(order);
        when(productMapper.selectById(1L)).thenReturn(product(1L, 1, "10"));
        when(cardKeyMapper.selectOneUnsoldForUpdate(1L)).thenReturn(null);

        assertThrows(BusinessException.class, () -> service.markPaid(5L, 1L));
        // 库存不足不应改订单状态
        verify(orderMapper, never()).updateById(any(ShopOrder.class));
    }

    @Test
    void markPaid_非待支付订单_拒绝() {
        ShopOrder order = new ShopOrder();
        order.setId(5L);
        order.setProductId(1L);
        order.setStatus(ShopOrder.STATUS_CONSUMED);
        when(orderMapper.selectByIdForUpdate(5L)).thenReturn(order);
        assertThrows(BusinessException.class, () -> service.markPaid(5L, 1L));
        verify(cardKeyMapper, never()).selectOneUnsoldForUpdate(any());
    }

    @Test
    void resendEmail_已交付订单_重发交付邮件() {
        ShopOrder order = new ShopOrder();
        order.setId(5L);
        order.setProductId(1L);
        order.setBuyerEmail("buyer@example.com");
        order.setOrderNo("SO202608251000001234");
        order.setStatus(ShopOrder.STATUS_PAID);
        order.setCardKeyId(9L);
        when(orderMapper.selectById(5L)).thenReturn(order);
        when(productMapper.selectById(1L)).thenReturn(product(1L, 1, "9.90"));
        ShopCardKey key = new ShopCardKey();
        key.setId(9L);
        key.setCardNo("XXXX-YYYY");
        when(cardKeyMapper.selectById(9L)).thenReturn(key);

        service.resendEmail(5L, 1L);

        verify(notifyService).sendDelivered("buyer@example.com", "SO202608251000001234", "会员卡", "XXXX-YYYY");
    }

    @Test
    void resendEmail_非已交付订单_拒绝() {
        ShopOrder order = new ShopOrder();
        order.setId(5L);
        order.setStatus(ShopOrder.STATUS_PENDING);
        when(orderMapper.selectById(5L)).thenReturn(order);

        assertThrows(BusinessException.class, () -> service.resendEmail(5L, 1L));
        verify(notifyService, never()).sendDelivered(any(), any(), any(), any());
    }

    @Test
    void resendEmail_未绑定卡密_拒绝() {
        ShopOrder order = new ShopOrder();
        order.setId(5L);
        order.setStatus(ShopOrder.STATUS_PAID);
        order.setCardKeyId(null);
        when(orderMapper.selectById(5L)).thenReturn(order);

        assertThrows(BusinessException.class, () -> service.resendEmail(5L, 1L));
        verify(notifyService, never()).sendDelivered(any(), any(), any(), any());
    }
}