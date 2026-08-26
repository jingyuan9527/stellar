package com.stellar.system.vo;

import lombok.Data;

import java.util.List;

/**
 * 文件删除结果：被引用且未强制时 deleted=false，references 给出引用明细供前端二次确认。
 */
@Data
public class SysFileDeleteVO {

    /** 是否已执行删除（false=被引用阻断） */
    private Boolean deleted;

    /** 引用明细描述列表 */
    private List<String> references;
}
