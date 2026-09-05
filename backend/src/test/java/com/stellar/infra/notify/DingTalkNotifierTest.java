package com.stellar.infra.notify;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.common.BusinessException;
import com.stellar.infra.port.SettingPort;
import com.stellar.test.ReflectUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.net.http.HttpClient;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * {@link DingTalkNotifier} 单测：连通测试 testConfiguration 的成败分支；
 * push 的旁路语义（失败不抛、enabled/webhook 短路）。httpClient 用 ReflectUtil 注入 mock。
 */
@ExtendWith(MockitoExtension.class)
class DingTalkNotifierTest {

    private static final String WEBHOOK = "https://oapi.dingtalk.com/robot/send?access_token=abc";

    @Mock
    private HttpClient httpClient;

    @Mock
    private SettingPort settingPort;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private DingTalkNotifier notifier;

    @BeforeEach
    void setUp() {
        notifier = new DingTalkNotifier(settingPort, objectMapper);
        ReflectUtil.setFinalField(notifier, "httpClient", httpClient);
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> resp(int status, String body) {
        HttpResponse<String> r = mock(HttpResponse.class);
        when(r.statusCode()).thenReturn(status);
        when(r.body()).thenReturn(body);
        return r;
    }

    // ===== testConfiguration =====

    @Test
    void testConfiguration_webhook为空_抛业务异常不发请求() throws Exception {
        BusinessException ex = assertThrows(BusinessException.class,
                () -> notifier.testConfiguration("", "sec"));
        assertTrue(ex.getMessage().contains("Webhook"));
        verify(httpClient, never()).send(any(), any());
    }

    @Test
    void testConfiguration_errcode0_不抛() throws Exception {
        doReturn(resp(200, "{\"errcode\":0,\"errmsg\":\"ok\"}")).when(httpClient).send(any(), any());
        assertDoesNotThrow(() -> notifier.testConfiguration(WEBHOOK, "sec"));
        verify(httpClient, times(1)).send(any(), any());
    }

    @Test
    void testConfiguration_errcode非0_抛errmsg() throws Exception {
        doReturn(resp(200, "{\"errcode\":310000,\"errmsg\":\"invalid signature\"}")).when(httpClient).send(any(), any());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> notifier.testConfiguration(WEBHOOK, "sec"));
        assertTrue(ex.getMessage().contains("invalid signature"), ex.getMessage());
    }

    @Test
    void testConfiguration_非2xx_抛异常() throws Exception {
        doReturn(resp(403, "forbidden")).when(httpClient).send(any(), any());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> notifier.testConfiguration(WEBHOOK, "sec"));
        assertTrue(ex.getMessage().contains("HTTP 403"), ex.getMessage());
    }

    @Test
    void testConfiguration_网络异常_抛连通失败() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new RuntimeException("connect timeout"));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> notifier.testConfiguration(WEBHOOK, "sec"));
        assertTrue(ex.getMessage().contains("connect timeout"), ex.getMessage());
    }

    // ===== push =====

    @Test
    void push_未启用_短路() throws Exception {
        when(settingPort.getAsBoolean("notify.dingtalk.enabled", false)).thenReturn(false);
        notifier.push("event", "t", "c");
        verify(settingPort, never()).get(eq("notify.dingtalk.webhook"), anyString());
        verify(httpClient, never()).send(any(), any());
    }

    @Test
    void push_未配webhook_跳过不发请求() throws Exception {
        when(settingPort.getAsBoolean("notify.dingtalk.enabled", false)).thenReturn(true);
        when(settingPort.get("notify.dingtalk.webhook", "")).thenReturn("");
        notifier.push("event", "t", "c");
        verify(httpClient, never()).send(any(), any());
    }

    @Test
    void push_失败不抛异常() throws Exception {
        when(settingPort.getAsBoolean("notify.dingtalk.enabled", false)).thenReturn(true);
        when(settingPort.get("notify.dingtalk.webhook", "")).thenReturn(WEBHOOK);
        when(settingPort.get("notify.dingtalk.secret", "")).thenReturn("");
        when(httpClient.send(any(), any())).thenThrow(new RuntimeException("boom"));
        // 旁路通知失败绝不向上抛
        assertDoesNotThrow(() -> notifier.push("event", "t", "c"));
    }
}