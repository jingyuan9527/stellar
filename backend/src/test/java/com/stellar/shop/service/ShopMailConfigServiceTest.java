package com.stellar.shop.service;

import com.stellar.shop.dto.ShopMailConfigDTO;
import com.stellar.system.service.SysSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ShopMailConfigServiceTest {

    @Mock
    private SysSettingService settingService;

    private ShopMailConfigService service;

    @BeforeEach
    void setUp() {
        service = new ShopMailConfigService(settingService);
    }

    @Test
    void isMailEnabled_默认关闭() {
        when(settingService.getAsBoolean("shop.mail.enabled", false)).thenReturn(false);
        assertFalse(service.isMailEnabled());
    }

    @Test
    void getMailConfig_密码掩码() {
        when(settingService.getAsBoolean("shop.mail.enabled", false)).thenReturn(false);
        when(settingService.get("shop.admin.users", "admin")).thenReturn("admin");
        when(settingService.get("shop.mail.host", "smtp.qq.com")).thenReturn("smtp.qq.com");
        when(settingService.get("shop.mail.port", "465")).thenReturn("465");
        when(settingService.get("shop.mail.username", "")).thenReturn("test@qq.com");
        when(settingService.get("shop.mail.password", "")).thenReturn("abcdefghijklmnop");
        when(settingService.get("shop.mail.ssl", "true")).thenReturn("true");

        ShopMailConfigDTO config = service.getMailConfig();

        assertEquals("ab************op", config.getMailPassword());
        assertEquals("test@qq.com", config.getMailUsername());
        assertEquals("smtp.qq.com", config.getMailHost());
        assertEquals(465, config.getMailPort());
        assertTrue(config.getMailSsl());
    }

    @Test
    void getMailConfig_空密码() {
        when(settingService.getAsBoolean("shop.mail.enabled", false)).thenReturn(false);
        when(settingService.get("shop.admin.users", "admin")).thenReturn("admin");
        when(settingService.get("shop.mail.host", "smtp.qq.com")).thenReturn("smtp.qq.com");
        when(settingService.get("shop.mail.port", "465")).thenReturn("465");
        when(settingService.get("shop.mail.username", "")).thenReturn("");
        when(settingService.get("shop.mail.password", "")).thenReturn("");
        when(settingService.get("shop.mail.ssl", "true")).thenReturn("true");

        ShopMailConfigDTO config = service.getMailConfig();

        assertEquals("", config.getMailPassword());
    }

    @Test
    void saveMailConfig_空密码不更新() {
        ShopMailConfigDTO dto = new ShopMailConfigDTO();
        dto.setMailEnabled(true);
        dto.setAdminUsers("admin,root");
        dto.setMailHost("smtp.163.com");
        dto.setMailPort(465);
        dto.setMailUsername("test@163.com");
        dto.setMailPassword("");  // 空 → 不更新
        dto.setMailSsl(true);

        service.saveMailConfig(dto);

        // 密码不应被调用 set
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(settingService, atLeastOnce()).set(keyCaptor.capture(), anyString(), anyString());
        assertFalse(keyCaptor.getAllValues().contains("shop.mail.password"),
                "空密码不应写入 sys_setting");
    }

    @Test
    void saveMailConfig_有密码则更新() {
        ShopMailConfigDTO dto = new ShopMailConfigDTO();
        dto.setMailEnabled(true);
        dto.setAdminUsers("admin");
        dto.setMailHost("smtp.qq.com");
        dto.setMailPort(465);
        dto.setMailUsername("test@qq.com");
        dto.setMailPassword("my_secret");
        dto.setMailSsl(true);

        service.saveMailConfig(dto);

        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(settingService, atLeastOnce()).set(keyCaptor.capture(), anyString(), anyString());
        assertTrue(keyCaptor.getAllValues().contains("shop.mail.password"),
                "有密码应写入 sys_setting");
    }
}
