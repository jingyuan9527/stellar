package com.stellar.scheduler.port;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.stellar.scheduler.entity.ScheduledTask;
import com.stellar.scheduler.mapper.ScheduledTaskMapper;
import com.stellar.weekly.port.SchedulerInfoPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 调度信息缝实现：weekly 模块经此查询定时任务计划时间（本适配器落在 scheduler 侧，
 * 依赖方向 scheduler → weekly.port，无模块环）。
 */
@Component
@RequiredArgsConstructor
public class WeeklySchedulerAdapter implements SchedulerInfoPort {

    private final ScheduledTaskMapper taskMapper;

    @Override
    public LocalDateTime nextRunTime(String taskType) {
        ScheduledTask task = taskMapper.selectOne(new LambdaQueryWrapper<ScheduledTask>()
                .eq(ScheduledTask::getType, taskType)
                .eq(ScheduledTask::getEnabled, 1)
                .orderByAsc(ScheduledTask::getNextRun)
                .last("LIMIT 1"));
        return task != null ? task.getNextRun() : null;
    }

    @Override
    public Status taskStatus(String taskType) {
        ScheduledTask task = taskMapper.selectOne(new LambdaQueryWrapper<ScheduledTask>()
                .eq(ScheduledTask::getType, taskType)
                .orderByAsc(ScheduledTask::getCreateTime)
                .last("LIMIT 1"));
        if (task == null) {
            return new Status(false, null, null);
        }
        return new Status(task.getEnabled() != null && task.getEnabled() == 1,
                task.getCron(), task.getNextRun());
    }
}
