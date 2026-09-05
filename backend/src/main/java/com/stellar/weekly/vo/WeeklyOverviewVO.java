package com.stellar.weekly.vo;

import com.stellar.weekly.entity.WeeklyReport;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 周报页状态卡数据：本周进度与下次自动生成时间。
 */
@Data
public class WeeklyOverviewVO {

    /** 当前 ISO 周标识，如 2026-W36 */
    private String weekKey;

    /** 本周已记条数 */
    private Long recordCount;

    /** 下次自动生成时间（定时任务未配置或停用时为 null） */
    private LocalDateTime nextGenerateTime;

    /** 最近一份周报（无则为 null） */
    private WeeklyReport latestReport;
}
