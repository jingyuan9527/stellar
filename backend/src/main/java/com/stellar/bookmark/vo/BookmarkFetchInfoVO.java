package com.stellar.bookmark.vo;

import lombok.Data;

/**
 * 新增弹窗内输入 URL 即时抓取预览（标题/favicon，不落库）。
 */
@Data
public class BookmarkFetchInfoVO {

    /** 规范化后的 URL */
    private String url;

    /** 抓取到的标题（可能为空） */
    private String title;

    /** 是否已存在（业务层查重提示） */
    private boolean exists;
}