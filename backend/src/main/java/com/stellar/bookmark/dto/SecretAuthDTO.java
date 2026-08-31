package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 密藏页密码解锁参数。
 */
@Data
public class SecretAuthDTO {

    /** 密藏 token（URL 中的 token） */
    @NotBlank(message = "token 不能为空")
    private String token;

    /** 访问密码（未设密码时可为空） */
    private String password;
}