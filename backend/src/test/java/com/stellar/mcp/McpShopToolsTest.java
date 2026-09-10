package com.stellar.mcp;

import com.stellar.common.BusinessException;
import com.stellar.common.ResultCode;
import com.stellar.shop.dto.ShopConsumeDTO;
import com.stellar.shop.dto.ShopProductSaveDTO;
import com.stellar.shop.service.ShopConsumeService;
import com.stellar.shop.service.ShopOrderService;
import com.stellar.shop.service.ShopProductService;
import com.stellar.shop.vo.ShopConsumeVO;
import com.stellar.shop.vo.ShopOrderVO;
import com.stellar.shop.vo.ShopProductVO;
import com.stellar.system.entity.SysUser;
import com.stellar.system.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link McpShopTools} 单测：验证 @Tool 方法与商城 Service 的透传、参数映射与角色分流。
 */
@ExtendWith(MockitoExtension.class)
class McpShopToolsTest {

    @Mock
    ShopProductService productService;
    @Mock
    ShopOrderService orderService;
    @Mock
    ShopConsumeService consumeService;
    @Mock
    UserService userService;

    McpShopTools tools;

    @BeforeEach
    void setup() {
        tools = new McpShopTools(productService, orderService, consumeService, userService);
    }

    private SysUser user(String role) {
        SysUser u = new SysUser();
        u.setId(7L);
        u.setUsername(role.equals("admin") ? "admin" : "normal");
        u.setRole(role);
        return u;
    }

    @Test
    void shopListProducts_透传上架列表() {
        when(productService.listOnShelf()).thenReturn(List.of(new ShopProductVO()));
        assertEquals(1, tools.shopListProducts().size());
    }

    @Test
    void shopCreateProduct_管理员创建() {
        when(userService.getCurrentUser()).thenReturn(user("admin"));
        tools.shopCreateProduct(" 测试商品 ", "🛒", "desc", new BigDecimal("9.90"), 1, "文本", "img.png");
        ArgumentCaptor<ShopProductSaveDTO> captor = ArgumentCaptor.forClass(ShopProductSaveDTO.class);
        verify(productService).create(captor.capture());
        ShopProductSaveDTO dto = captor.getValue();
        assertEquals("测试商品", dto.getName());
        assertEquals(new BigDecimal("9.90"), dto.getPrice());
        assertEquals(1, dto.getStatus());
        assertEquals("文本", dto.getContentText());
    }

    @Test
    void shopCreateProduct_非管理员拒绝() {
        when(userService.getCurrentUser()).thenReturn(user("user"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> tools.shopCreateProduct("商品", null, null, BigDecimal.ONE, 1, null, null));
        assertEquals(ResultCode.FORBIDDEN.getCode(), ex.getCode());
        verify(productService, never()).create(any());
    }

    @Test
    void shopCreateProduct_必填校验() {
        when(userService.getCurrentUser()).thenReturn(user("admin"));
        assertThrows(BusinessException.class,
                () -> tools.shopCreateProduct(" ", null, null, null, null, null, null));
        verify(productService, never()).create(any());
    }

    @Test
    void shopListOrders_管理员看全部() {
        when(userService.getCurrentUser()).thenReturn(user("admin"));
        when(orderService.listAll()).thenReturn(List.of(new ShopOrderVO()));
        assertEquals(1, tools.shopListOrders().size());
    }

    @Test
    void shopListOrders_普通用户看自己的() {
        when(userService.getCurrentUser()).thenReturn(user("user"));
        when(orderService.listMine(7L)).thenReturn(List.of(new ShopOrderVO()));
        assertEquals(1, tools.shopListOrders().size());
    }

    @Test
    void shopGetOrder_管理员可查任意() {
        when(userService.getCurrentUser()).thenReturn(user("admin"));
        tools.shopGetOrder(100L);
        verify(orderService).detail(100L, 7L, true);
    }

    @Test
    void shopGetOrder_普通用户仅本人() {
        when(userService.getCurrentUser()).thenReturn(user("user"));
        tools.shopGetOrder(100L);
        verify(orderService).detail(100L, 7L, false);
    }

    @Test
    void shopRedeemCard_透传兑换() {
        when(userService.getCurrentUser()).thenReturn(user("user"));
        when(consumeService.consumeOwn(any(), any())).thenReturn(new ShopConsumeVO());
        tools.shopRedeemCard(" CARD-001 ", "备注");
        ArgumentCaptor<ShopConsumeDTO> captor = ArgumentCaptor.forClass(ShopConsumeDTO.class);
        verify(consumeService).consumeOwn(eq(7L), captor.capture());
        assertEquals("CARD-001", captor.getValue().getCardNo());
        assertEquals("备注", captor.getValue().getExchangeNote());
    }

    @Test
    void shopRedeemCard_空卡号拒绝() {
        assertThrows(BusinessException.class, () -> tools.shopRedeemCard(" ", null));
        verify(consumeService, never()).consumeOwn(any(), any());
    }

    @Test
    void shopRedeemOrder_管理员核销() {
        when(userService.getCurrentUser()).thenReturn(user("admin"));
        tools.shopRedeemOrder(100L, "线下已兑");
        verify(consumeService).consumeByAdmin(100L, "线下已兑", 7L);
    }

    @Test
    void shopRedeemOrder_非管理员拒绝() {
        when(userService.getCurrentUser()).thenReturn(user("user"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> tools.shopRedeemOrder(100L, null));
        assertEquals(ResultCode.FORBIDDEN.getCode(), ex.getCode());
        verify(consumeService, never()).consumeByAdmin(any(), any(), any());
    }

    @Test
    void 未登录时currentUser抛异常() {
        when(userService.getCurrentUser()).thenThrow(new BusinessException(ResultCode.UNAUTHORIZED.getCode(), "未登录或登录已过期"));
        assertThrows(BusinessException.class, () -> tools.shopListOrders());
    }
}