package com.stellar.system.controller;

import com.stellar.infra.notify.DingTalkNotifier;
import com.stellar.system.dto.DingTalkTestDTO;
import com.stellar.system.service.SysSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * {@link SysSettingController} 单测：get/set 透传（默认值 null 由 controller 固定传）；
 * 钉钉连通测试透传给 {@link DingTalkNotifier}。
 */
@ExtendWith(MockitoExtension.class)
class SysSettingControllerTest {

    @Mock
    SysSettingService sysSettingService;

    @Mock
    DingTalkNotifier dingTalkNotifier;

    SysSettingController controller;

    @BeforeEach
    void setup() {
        controller = new SysSettingController(sysSettingService, dingTalkNotifier);
    }

    @Test
    void get_正常() {
        when(sysSettingService.get("conch_ai_enabled", null)).thenReturn("true");
        assertEquals("true", controller.get("conch_ai_enabled").getData());
        verify(sysSettingService).get("conch_ai_enabled", null);
    }

    @Test
    void set_正常() {
        controller.set("conch_ai_enabled", "false");
        verify(sysSettingService).set("conch_ai_enabled", "false", null);
    }

    @Test
    void testDingTalk_透传给Notifier() {
        DingTalkTestDTO dto = new DingTalkTestDTO();
        dto.setWebhook("https://oapi.dingtalk.com/robot/send?access_token=abc");
        dto.setSecret("sec");
        controller.testDingTalk(dto);
        verify(dingTalkNotifier).testConfiguration("https://oapi.dingtalk.com/robot/send?access_token=abc", "sec");
    }
}
