package com.stellar.weekly.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 周报速记提交参数。
 */
@Data
public class WeeklyRecordDTO {

    @NotBlank(message = "内容不能为空")
    @Size(max = 2000, message = "单条记录不能超过 2000 字")
    private String content;
}
