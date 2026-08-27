package com.stellar.bookmark.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 书签展示（管理页）。
 */
@Data
public class BookmarkVO {

    private Long id;

    private String url;

    private String title;

    /** AI 简介或手动编辑 */
    private String summary;

    /** 备注 */
    private String note;

    private Long categoryId;

    /** 分类名（冗余展示，未分类为 null） */
    private String categoryName;

    /** 是否公开：0 私有 1 公开 */
    private Integer isPublic;

    /** 链接有效性：1 正常 0 失效 NULL 未检测 */
    private Integer isValid;

    /** 是否置顶：0 否 1 是 */
    private Integer isPinned;

    private LocalDateTime validCheckedAt;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}