package com.stellar.shop.service;

/**
 * 邮件发送缝：虚拟商品订单/交付通知。
 *
 * <p>当前实现 {@link SmtpEmailSender}（凭据在 sys_setting 表，页面可配热加载）。
 * 邮件能力由 {@code shop.mail.enabled} 开关控制，关闭时降级为日志打印（便于本地无 SMTP 调试）。
 * 后续换 Email API（如 SendGrid/Resend）只需另实现本接口。
 *
 * @author stellar
 */
public interface EmailSender {

    /**
     * 发一封邮件。发送失败不应中断业务主流程（下单/交付已落库），实现内部捕获异常并记日志。
     *
     * @param to      收件人邮箱
     * @param subject 主题
     * @param body    纯文本正文
     */
    void send(String to, String subject, String body);
}