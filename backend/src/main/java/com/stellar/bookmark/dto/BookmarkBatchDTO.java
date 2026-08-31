package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 书签批量操作参数（改分类/切公开/刷新简介/检测链接/删除）。
 */
@Data
public class BookmarkBatchDTO {

    /** 目标书签 ID 列表 */
    @NotEmpty(message = "请选择书签")
    private List<Long> ids;

    /** 批量改分类时目标分类 ID（null=未分类） */
    private Long categoryId;

    /** 批量切公开/私有：0 私有 1 公开 */
    private Integer isPublic;

    /** 批量设密藏/移出密藏：1 设密藏 0 移出 */
    private Integer isSecret;
}