package com.stellar.system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发送找回密码验证码请求
 */
@Data
public class SendPwdResetCodeRequest {

    @NotBlank(message = "用户名不能为空")
    private String username;
}
