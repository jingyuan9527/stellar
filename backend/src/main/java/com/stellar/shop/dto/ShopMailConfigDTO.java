package com.stellar.shop.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;

/**
 * 商城邮件配置 DTO：页面可编辑的 SMTP + 管理员设置。
 */
@Data
public class ShopMailConfigDTO {

    /** 邮件交付总开关 */
    private Boolean mailEnabled;

    /** 管理员用户名（逗号分隔） */
    private String adminUsers;

    /** SMTP 服务器地址 */
    private String mailHost;

    /** SMTP 端口 */
    @Min(1)
    @Max(65535)
    private Integer mailPort;

    /** SMTP 发件人账号 */
    private String mailUsername;

    /** SMTP 授权码（GET 时掩码返回，PUT 时明文写入；空字符串表示不更新） */
    private String mailPassword;

    /** SMTP SSL 开关 */
    private Boolean mailSsl;
}
