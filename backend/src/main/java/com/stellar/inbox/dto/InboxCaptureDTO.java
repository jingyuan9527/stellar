package com.stellar.inbox.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 收集箱丢入参数：内容任意（GitHub 地址 / 网址 / 一段话）。
 */
@Data
public class InboxCaptureDTO {

    /** 丢入的原始内容 */
    @NotBlank(message = "内容不能为空")
    @Size(max = 20000, message = "内容过长（上限 20000 字符）")
    private String content;

    /** AI 模型 id（TEXT 类型，空=后端默认 TEXT 模型） */
    private Long modelId;
}
