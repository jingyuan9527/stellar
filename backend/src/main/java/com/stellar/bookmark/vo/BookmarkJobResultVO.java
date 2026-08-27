package com.stellar.bookmark.vo;

import lombok.Data;

/**
 * 批量 AI 简介刷新 / 链接检测结果汇总。
 */
@Data
public class BookmarkJobResultVO {

    /** 本次处理条数 */
    private int processed;

    /** 成功条数 */
    private int success;

    /** 失败条数 */
    private int failed;
}