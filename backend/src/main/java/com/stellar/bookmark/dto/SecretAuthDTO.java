package com.stellar.bookmark.dto;

import lombok.Data;

/**
 * 密藏页密码解锁参数。token 仅在 token 类访问模式必填（password 模式为固定入口，传空即可）。
 */
@Data
public class SecretAuthDTO {

    /** 密藏 token（URL 中的 token；password 模式下可空） */
    private String token;

    /** 访问密码（未设密码时可为空） */
    private String password;
}