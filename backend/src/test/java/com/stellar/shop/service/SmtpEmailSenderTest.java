package com.stellar.shop.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SmtpEmailSenderTest {

    @Mock
    private ShopMailConfigService mailConfigService;

    @Mock
    private JavaMailSender javaMailSender;

    private SmtpEmailSender sender;

    @BeforeEach
    void setUp() {
        sender = new SmtpEmailSender(mailConfigService);
    }

    @Test
    void send_关闭时走日志模式() {
        when(mailConfigService.isMailEnabled()).thenReturn(false);

        sender.send("test@example.com", "测试主题", "测试内容");

        verify(javaMailSender, never()).send(any(SimpleMailMessage.class));
        verify(mailConfigService, never()).getJavaMailSender();
    }

    @Test
    void send_开启时真实发送() {
        when(mailConfigService.isMailEnabled()).thenReturn(true);
        when(mailConfigService.getMailUsername()).thenReturn("sender@example.com");
        when(mailConfigService.getJavaMailSender()).thenReturn(javaMailSender);

        sender.send("test@example.com", "测试主题", "测试内容");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(javaMailSender).send(captor.capture());
        assertNotNull(captor.getValue().getFrom());
    }

    @Test
    void send_开启但未配发件人_降级日志模式() {
        when(mailConfigService.isMailEnabled()).thenReturn(true);
        when(mailConfigService.getMailUsername()).thenReturn("");

        sender.send("test@example.com", "测试主题", "测试内容");

        verify(javaMailSender, never()).send(any(SimpleMailMessage.class));
        verify(mailConfigService, never()).getJavaMailSender();
    }

    @Test
    void send_发送失败不抛异常() {
        when(mailConfigService.isMailEnabled()).thenReturn(true);
        when(mailConfigService.getMailUsername()).thenReturn("sender@example.com");
        when(mailConfigService.getJavaMailSender()).thenReturn(javaMailSender);
        doThrow(new RuntimeException("SMTP 连接失败")).when(javaMailSender).send(any(SimpleMailMessage.class));

        // 不应抛异常
        sender.send("test@example.com", "测试主题", "测试内容");
    }
}
