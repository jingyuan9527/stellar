package com.stellar.bookmark.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 书签分类新增/编辑参数。
 */
@Data
public class BookmarkCategoryDTO {

    /** 编辑时必填；新增时为空 */
    private Long id;

    @NotBlank(message = "分类名不能为空")
    @Size(max = 50, message = "分类名过长")
    private String name;
}