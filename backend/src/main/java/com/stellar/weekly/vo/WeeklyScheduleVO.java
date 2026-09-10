package com.stellar.weekly.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 周报自动生成任务状态（定时任务中心 WEEKLY_REPORT 行），设置页只读展示用。
 * <p>自动生成的唯一开关收敛到定时任务中心：本 VO 仅反映 scheduled_task 行状态，不含可写开关。
 */
@Data
public class WeeklyScheduleVO {

    /** WEEKLY_REPORT 任务是否启用（false=任务不存在或已停用） */
    private boolean enabled;

    /** cron 表达式（任务不存在时为 null） */
    private String cron;

    /** 下次执行时间（任务不存在时为 null） */
    private LocalDateTime nextRun;

    public WeeklyScheduleVO() {
    }

    public WeeklyScheduleVO(boolean enabled, String cron, LocalDateTime nextRun) {
        this.enabled = enabled;
        this.cron = cron;
        this.nextRun = nextRun;
    }
}