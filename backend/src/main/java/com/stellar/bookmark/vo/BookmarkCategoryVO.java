package com.stellar.bookmark.vo;

import lombok.Data;

/**
 * 书签分类展示（含书签计数角标）。
 */
@Data
public class BookmarkCategoryVO {

    private Long id;

    private String name;

    /** 排序权重 */
    private Integer sortOrder;

    /** 该分类下书签总数 */
    private long count;

    /** 该分类下公开书签数（公开页角标用） */
    private long publicCount;
}