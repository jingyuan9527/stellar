package com.stellar.weekly.port;

import java.time.LocalDateTime;

/**
 * 调度信息缝：weekly 只依赖本接口查询任务计划时间/任务状态，不直接依赖 scheduler 模块；
 * 由 scheduler 模块提供实现（读 scheduled_task 表）。
 */
public interface SchedulerInfoPort {

    /** 定时任务状态快照（任务不存在时 enabled=false 且其余字段为 null）。 */
    record Status(boolean enabled, String cron, LocalDateTime nextRun) {}

    /**
     * 查询指定类型定时任务的下一次执行时间；任务不存在或未启用时返回 null。
     */
    LocalDateTime nextRunTime(String taskType);

    /**
     * 查询指定类型定时任务的启用状态与调度信息（设置页只读展示用，不受启用与否影响）。
     */
    Status taskStatus(String taskType);
}
