package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 密藏访问模式切换参数：token（仅 token 链接）/ password（固定入口+密码）/ token_password（token+密码）。
 */
@Data
public class SecretModeDTO {

    /** 目标访问模式 */
    @NotBlank(message = "mode 不能为空")
    private String mode;
}
