package com.stellar.inbox.vo;

import lombok.Data;

/**
 * 收集箱各状态计数（前端过滤 tabs 徽标）。
 */
@Data
public class InboxStatsVO {

    /** 全部 */
    private Long total;

    /** 整理中（0+1） */
    private Long organizing;

    /** 待审核（2） */
    private Long review;

    /** 整理失败（3） */
    private Long failed;

    /** 已推送（4） */
    private Long pushed;
}
