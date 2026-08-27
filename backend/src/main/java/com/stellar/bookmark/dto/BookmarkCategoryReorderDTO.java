package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

/**
 * 分类拖拽排序参数（按展示顺序传 id 列表）。
 */
@Data
public class BookmarkCategoryReorderDTO {

    /** 分类 ID 列表（按目标顺序） */
    @NotEmpty(message = "分类列表不能为空")
    private List<Long> ids;
}