package com.stellar.system.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 文件批量删除参数。
 */
@Data
public class SysFileBatchDeleteDTO {

    @NotEmpty(message = "未选择要删除的文件")
    private List<Long> ids;

    /** true=跳过引用校验强制删除（前端二次确认后传入） */
    private boolean force;
}
