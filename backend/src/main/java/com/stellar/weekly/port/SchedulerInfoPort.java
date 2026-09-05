package com.stellar.weekly.port;

import java.time.LocalDateTime;

/**
 * 调度信息缝：weekly 只依赖本接口查询任务计划时间，不直接依赖 scheduler 模块；
 * 由 scheduler 模块提供实现（读 scheduled_task 表）。
 */
public interface SchedulerInfoPort {

    /**
     * 查询指定类型定时任务的下一次执行时间；任务不存在或未启用时返回 null。
     */
    LocalDateTime nextRunTime(String taskType);
}
