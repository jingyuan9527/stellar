package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 密藏列表/上锁参数。token 仅在 token 类访问模式必填（password 模式传空即可），sid 恒必填。
 */
@Data
public class SecretItemsDTO {

    /** 密藏 token（URL 中的 token；password 模式下可空） */
    private String token;

    /** 解锁后下发的会话 sid */
    @NotBlank(message = "会话无效")
    private String sid;
}