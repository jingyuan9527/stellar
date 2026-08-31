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

    /** 是否密藏：1 是（仅 token 链接可达） 0 否 */
    private Integer isSecret;

    /** 链接有效性：1 正常 0 失效 NULL 未检测 */
    private Integer isValid;

    /** 是否置顶：0 否 1 是 */
    private Integer isPinned;

    private LocalDateTime validCheckedAt;

    /** AI 简介生成状态：0 未生成 1 生成中 2 成功 3 失败 */
    private Integer summaryStatus;

    /** 链接检测状态：0 未检测 1 检测中 2 已完成 */
    private Integer checkStatus;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}