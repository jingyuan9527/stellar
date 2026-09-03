package com.stellar.bookmark.vo;

import lombok.Data;

/**
 * 批量 AI 简介刷新 / 链接检测结果汇总。
 */
@Data
public class BookmarkJobResultVO {

    /** 本次处理条数 */
    private int processed;

    /** 成功条数（检测场景=拿到结论的条数，含有效与失效） */
    private int success;

    /** 失败条数（异常未拿到结论） */
    private int failed;

    /** 有效条数（仅链接检测场景有值） */
    private int valid;

    /** 失效条数（仅链接检测场景有值） */
    private int invalid;
}