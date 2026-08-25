package com.stellar.shop.service;

import com.stellar.infra.EmailGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/**
 * 邮件发送实现：根据 sys_setting 开关决定真发还是日志兜底。
 * <p>开关关闭（默认）时走日志模式，便于本地无 SMTP 凭据时完整走通流程；
 * 开关打开且 SMTP 配置完整后自动切换为真实发送。
 * 发送失败内部捕获并记日志，不向上抛，避免影响下单/交付主流程。
 * 同时作为 {@link EmailGateway} 的注册实现，供认证等模块经缝调用。
 *
 * @author stellar
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmtpEmailSender implements EmailSender, EmailGateway {

    private final ShopMailConfigService mailConfigService;

    @Override
    public boolean isEnabled() {
        return mailConfigService.isMailEnabled();
    }

    @Override
    public void send(String to, String subject, String body) {
        if (!mailConfigService.isMailEnabled()) {
            log.info("[邮件·日志模式] to={}\n  主题: {}\n  正文:\n{}", to, subject, body);
            return;
        }
        // 发件人必须等于授权账号，否则 SMTP 返回 553 Mail from must equal authorized user
        String from = mailConfigService.getMailUsername();
        if (from == null || from.isBlank()) {
            log.warn("[邮件] 未配置发件人账号(SMTP username)，降级日志模式 to={} subject={}", to, subject);
            log.info("[邮件·日志模式] to={}\n  主题: {}\n  正文:\n{}", to, subject, body);
            return;
        }
        try {
            JavaMailSender javaMailSender = mailConfigService.getJavaMailSender();
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(from);
            message.setTo(to);
            message.setSubject(subject);
            message.setText(body);
            javaMailSender.send(message);
            log.info("[邮件] 已发送 from={} to={} subject={}", from, to, subject);
        } catch (Exception e) {
            log.error("[邮件] 发送失败 from={} to={} subject={}，交付已落库，请人工补发", from, to, subject, e);
        }
    }
}
