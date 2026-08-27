package com.stellar.shop.service;

import com.stellar.common.BusinessException;
import com.stellar.shop.dto.ShopCardKeyGenerateDTO;
import com.stellar.shop.entity.ShopCardKey;
import com.stellar.shop.entity.ShopProduct;
import com.stellar.shop.mapper.ShopCardKeyMapper;
import com.stellar.shop.mapper.ShopOrderMapper;
import com.stellar.shop.mapper.ShopProductMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShopProductServiceTest {

    @Mock
    private ShopProductMapper productMapper;
    @Mock
    private ShopCardKeyMapper cardKeyMapper;
    @Mock
    private ShopOrderMapper orderMapper;

    private ShopProductService service;

    @BeforeEach
    void setUp() {
        service = new ShopProductService(productMapper, cardKeyMapper, orderMapper);
    }

    private ShopProduct product(long id) {
        ShopProduct p = new ShopProduct();
        p.setId(id);
        p.setName("测试商品");
        return p;
    }

    @Test
    void generate_商品不存在_拒绝() {
        when(productMapper.selectById(1L)).thenReturn(null);
        ShopCardKeyGenerateDTO dto = new ShopCardKeyGenerateDTO();
        dto.setCount(10);
        assertThrows(BusinessException.class, () -> service.generateCardKeys(1L, dto));
        verify(cardKeyMapper, never()).insert(any(ShopCardKey.class));
    }

    @Test
    void generate_成功_产出格式4分组() {
        when(productMapper.selectById(1L)).thenReturn(product(1L));
        when(cardKeyMapper.selectCount(any())).thenReturn(0L);
        when(cardKeyMapper.insert(any(ShopCardKey.class))).thenReturn(1);

        ShopCardKeyGenerateDTO dto = new ShopCardKeyGenerateDTO();
        dto.setCount(5);

        int result = service.generateCardKeys(1L, dto);

        assertEquals(5, result);
        verify(cardKeyMapper, times(5)).insert(any(ShopCardKey.class));

        // 验证格式：4 组，每组 4 字符，带前缀则附加
        ArgumentCaptor<ShopCardKey> captor = ArgumentCaptor.forClass(ShopCardKey.class);
        verify(cardKeyMapper, times(5)).insert(captor.capture());
        for (ShopCardKey key : captor.getAllValues()) {
            assertTrue(key.getCardNo().matches("^[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}$"),
                    "格式不符: " + key.getCardNo());
            assertEquals(ShopCardKey.STATUS_UNSOLD, key.getStatus());
            assertEquals(1L, key.getProductId());
        }
    }

    @Test
    void generate_带前缀_前缀出现在开头() {
        when(productMapper.selectById(1L)).thenReturn(product(1L));
        when(cardKeyMapper.selectCount(any())).thenReturn(0L);
        when(cardKeyMapper.insert(any(ShopCardKey.class))).thenReturn(1);

        ShopCardKeyGenerateDTO dto = new ShopCardKeyGenerateDTO();
        dto.setCount(3);
        dto.setPrefix("VIP-");

        int result = service.generateCardKeys(1L, dto);
        assertEquals(3, result);

        ArgumentCaptor<ShopCardKey> captor = ArgumentCaptor.forClass(ShopCardKey.class);
        verify(cardKeyMapper, times(3)).insert(captor.capture());
        for (ShopCardKey key : captor.getAllValues()) {
            assertTrue(key.getCardNo().startsWith("VIP-"), "前缀缺失: " + key.getCardNo());
        }
    }
}