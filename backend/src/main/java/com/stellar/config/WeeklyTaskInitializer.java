package com.stellar.config;

import com.stellar.scheduler.entity.ScheduledTask;
import com.stellar.scheduler.mapper.ScheduledTaskMapper;
import com.stellar.weekly.service.WeeklyRecordService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 周报定时任务播种：仅当 type=WEEKLY_REPORT 的任务从未存在过（含用户已删除的墓碑）时
 * 创建默认一条（每周五 17:00），保证周报 Agent 开箱即用；
 * 已存在（含手动改名/改频次）或用户曾在任务中心删除则不动，尊重用户的显式操作。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyTaskInitializer implements CommandLineRunner {

    private static final String DEFAULT_CRON = "0 0 17 ? * FRI";

    private final ScheduledTaskMapper taskMapper;

    @Override
    public void run(String... args) {
        // 含已删除墓碑计数：用户在任务中心删除该任务后不应在重启时被重新播种
        long count = taskMapper.countByTypeIncludingDeleted(WeeklyRecordService.TASK_TYPE_WEEKLY_REPORT);
        if (count > 0) {
            return;
        }
        ScheduledTask task = new ScheduledTask();
        task.setName("周报自动生成");
        task.setType(WeeklyRecordService.TASK_TYPE_WEEKLY_REPORT);
        task.setCron(DEFAULT_CRON);
        task.setPayload("{}");
        task.setEnabled(1);
        task.setStatus("idle");
        task.setNextRun(computeNext(DEFAULT_CRON));
        task.setDeleted(0);
        task.setCreateTime(LocalDateTime.now());
        task.setUpdateTime(LocalDateTime.now());
        taskMapper.insert(task);
        log.info("已初始化周报生成定时任务: {}（每周五 17:00，可在定时任务中心调整）", DEFAULT_CRON);
    }

    private LocalDateTime computeNext(String cron) {
        try {
            LocalDateTime next = CronExpression.parse(cron).next(LocalDateTime.now());
            return next != null ? next : LocalDateTime.now().plusDays(1);
        } catch (Exception e) {
            log.warn("[周报] 默认 cron 解析失败: {}", e.getMessage());
            return LocalDateTime.now().plusDays(1);
        }
    }
}
