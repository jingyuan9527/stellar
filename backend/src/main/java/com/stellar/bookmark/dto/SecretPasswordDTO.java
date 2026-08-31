package com.stellar.bookmark.dto;

import lombok.Data;

/**
 * 密藏页密码设置参数（空=清除密码）。
 */
@Data
public class SecretPasswordDTO {

    /** 访问密码；空或 null=清除（关闭密码保护） */
    private String password;
}