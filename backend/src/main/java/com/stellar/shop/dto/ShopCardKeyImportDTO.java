package com.stellar.shop.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Arrays;
import java.util.List;

/**
 * 卡密批量导入参数：文本粘贴，每行一条（支持单值卡号）。
 */
@Data
public class ShopCardKeyImportDTO {

    @NotBlank(message = "卡密内容不能为空")
    private String content;

    /** 按换行拆成行，剔除空白行。 */
    public List<String> extractLines() {
        return content == null ? List.of()
                : Arrays.stream(content.split("\\r?\\n"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}