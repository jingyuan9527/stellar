package com.stellar.shop.service;

import com.stellar.shop.dto.ShopMailConfigDTO;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Properties;

/**
 * 商城邮件/管理配置服务：从 sys_setting 表读写，支持页面热加载（无需重启）。
 * <p>SMTP 配置变更后自动重建 {@link JavaMailSender} 实例。
 *
 * @author stellar
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShopMailConfigService {

    private final SysSettingService settingService;

    // ---------- 配置 key 常量 ----------

    private static final String KEY_MAIL_ENABLED = "shop.mail.enabled";
    private static final String KEY_ADMIN_USERS = "shop.admin.users";
    private static final String KEY_MAIL_HOST = "shop.mail.host";
    private static final String KEY_MAIL_PORT = "shop.mail.port";
    private static final String KEY_MAIL_USERNAME = "shop.mail.username";
    private static final String KEY_MAIL_PASSWORD = "shop.mail.password";
    private static final String KEY_MAIL_SSL = "shop.mail.ssl";

    // ---------- 缓存 ----------

    private volatile JavaMailSender cachedSender;
    private volatile String cachedConfigSignature;

    // ---------- 读取 ----------

    /** 邮件是否启用（热读，走 SysSettingService 缓存）。 */
    public boolean isMailEnabled() {
        return settingService.getAsBoolean(KEY_MAIL_ENABLED, false);
    }

    /** 获取管理员用户名列表（逗号分隔）。 */
    public String getAdminUsers() {
        return settingService.get(KEY_ADMIN_USERS, "admin");
    }

    /** 读取完整邮件配置（密码掩码）。 */
    public ShopMailConfigDTO getMailConfig() {
        ShopMailConfigDTO dto = new ShopMailConfigDTO();
        dto.setMailEnabled(isMailEnabled());
        dto.setAdminUsers(getAdminUsers());
        dto.setMailHost(settingService.get(KEY_MAIL_HOST, "smtp.qq.com"));
        dto.setMailPort(Integer.parseInt(settingService.get(KEY_MAIL_PORT, "465")));
        dto.setMailUsername(settingService.get(KEY_MAIL_USERNAME, ""));
        dto.setMailPassword(maskPassword(settingService.get(KEY_MAIL_PASSWORD, "")));
        dto.setMailSsl(Boolean.parseBoolean(settingService.get(KEY_MAIL_SSL, "true")));
        return dto;
    }

    /** 获取 SMTP 发件人账号（同时用作 From）。 */
    public String getMailUsername() {
        return settingService.get(KEY_MAIL_USERNAME, "");
    }

    /** 获取完整的 SMTP 配置（供动态构建 JavaMailSender）。 */
    public JavaMailSender getJavaMailSender() {
        String host = settingService.get(KEY_MAIL_HOST, "smtp.qq.com");
        String port = settingService.get(KEY_MAIL_PORT, "465");
        String username = settingService.get(KEY_MAIL_USERNAME, "");
        String password = settingService.get(KEY_MAIL_PASSWORD, "");
        String ssl = settingService.get(KEY_MAIL_SSL, "true");

        String signature = "%s:%s:%s:%s:%s".formatted(host, port, username, password, ssl);
        if (cachedSender != null && signature.equals(cachedConfigSignature)) {
            return cachedSender;
        }

        log.info("[邮件配置] SMTP 配置变更，重建 JavaMailSender host={}:{}", host, port);
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(Integer.parseInt(port));
        sender.setUsername(username);
        sender.setPassword(password);

        Properties props = sender.getJavaMailProperties();
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.timeout", "5000");
        props.put("mail.smtp.connectiontimeout", "5000");
        if (Boolean.parseBoolean(ssl)) {
            props.put("mail.smtp.ssl.enable", "true");
        } else {
            props.put("mail.smtp.starttls.enable", "true");
        }

        cachedSender = sender;
        cachedConfigSignature = signature;
        return cachedSender;
    }

    // ---------- 写入 ----------

    /** 保存邮件配置（密码为空串则不更新原值）。保存后自动重建 JavaMailSender。 */
    public void saveMailConfig(ShopMailConfigDTO dto) {
        settingService.set(KEY_MAIL_ENABLED, String.valueOf(dto.getMailEnabled()), "商城邮件交付开关");
        settingService.set(KEY_ADMIN_USERS, dto.getAdminUsers(), "商城管理员用户名");
        settingService.set(KEY_MAIL_HOST, dto.getMailHost(), "SMTP服务器地址");
        settingService.set(KEY_MAIL_PORT, String.valueOf(dto.getMailPort()), "SMTP端口");
        settingService.set(KEY_MAIL_USERNAME, dto.getMailUsername(), "SMTP发件人账号");
        // 密码为空串 → 不更新（前端掩码回传场景）
        if (StringUtils.hasText(dto.getMailPassword())) {
            settingService.set(KEY_MAIL_PASSWORD, dto.getMailPassword(), "SMTP授权码");
        }
        settingService.set(KEY_MAIL_SSL, String.valueOf(dto.getMailSsl()), "SMTP SSL开关");

        // 重建 JavaMailSender
        cachedSender = null;
        cachedConfigSignature = null;
        log.info("[邮件配置] 配置已保存，JavaMailSender 将在下次发送时重建");
    }

    // ---------- 工具 ----------

    private String maskPassword(String password) {
        if (!StringUtils.hasText(password)) {
            return "";
        }
        if (password.length() <= 4) {
            return "****";
        }
        return password.substring(0, 2) + "*".repeat(password.length() - 4) + password.substring(password.length() - 2);
    }
}
