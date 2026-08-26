package com.stellar.system.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员创建用户请求。密码留空则使用系统初始密码并标记强制改密。
 */
@Data
public class CreateUserDTO {

    @NotBlank(message = "用户名不能为空")
    @Size(min = 3, max = 32, message = "用户名长度需在 3-32 位之间")
    @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "用户名仅支持字母、数字、下划线和短横线")
    private String username;

    @Size(min = 6, max = 32, message = "密码长度需在 6-32 位之间")
    private String password;

    @Size(max = 64, message = "昵称最长 64 字符")
    private String nickname;

    @Email(message = "邮箱格式不正确")
    @Size(max = 128, message = "邮箱最长 128 字符")
    private String email;

    /** 角色可空，默认 user；仅允许 admin/user */
    @Pattern(regexp = "^(admin|user)$", message = "角色仅支持 admin/user")
    private String role;
}
