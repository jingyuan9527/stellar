package com.stellar.inbox.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 收集箱审核编辑参数（仅待审核/整理失败状态可编辑）。
 */
@Data
public class InboxUpdateDTO {

    /** 标题 */
    @Size(max = 200, message = "标题过长")
    private String title;

    /** 笔记目的一句话 */
    @Size(max = 500, message = "目的说明过长")
    private String intent;

    /** 标签列表 */
    private List<String> tags;

    /** 整理正文（Markdown） */
    private String organizedContent;
}
