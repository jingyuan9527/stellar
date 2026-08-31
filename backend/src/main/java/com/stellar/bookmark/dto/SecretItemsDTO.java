package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 密藏列表访问参数。
 */
@Data
public class SecretItemsDTO {

    /** 密藏 token（URL 中的 token） */
    @NotBlank(message = "token 不能为空")
    private String token;

    /** 解锁后下发的会话 sid */
    @NotBlank(message = "会话无效")
    private String sid;
}