package com.stellar.scheduler.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.common.BusinessException;
import com.stellar.scheduler.dto.ScheduledTaskDTO;
import com.stellar.scheduler.entity.ScheduledTask;
import com.stellar.scheduler.entity.ScheduledTaskLog;
import com.stellar.scheduler.mapper.ScheduledTaskLogMapper;
import com.stellar.scheduler.mapper.ScheduledTaskMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduledTaskService {

    private final ScheduledTaskMapper taskMapper;
    private final ScheduledTaskLogMapper logMapper;
    private final ScheduledTaskWorker worker;
    private final ObjectMapper objectMapper;

    public Page<ScheduledTask> page(int pageNum, int pageSize, String type, String name) {
        Page<ScheduledTask> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ScheduledTask> wrapper = new LambdaQueryWrapper<ScheduledTask>()
                .like(StringUtils.hasText(name), ScheduledTask::getName, name)
                .eq(StringUtils.hasText(type), ScheduledTask::getType, type)
                .orderByDesc(ScheduledTask::getCreateTime);
        return taskMapper.selectPage(page, wrapper);
    }

    public Long create(ScheduledTaskDTO dto) {
        validateCron(dto.getCron());
        LocalDateTime now = LocalDateTime.now();
        ScheduledTask t = new ScheduledTask();
        t.setName(dto.getName());
        t.setType(dto.getType());
        t.setCron(dto.getCron());
        t.setPayload(dto.getPayload());
        t.setEnabled(dto.getEnabled() == null ? 1 : dto.getEnabled());
        t.setStatus("idle");
        t.setNextRun(computeNext(dto.getCron()));
        t.setCreateTime(now);
        t.setUpdateTime(now);
        taskMapper.insert(t);
        return t.getId();
    }

    public void update(Long id, ScheduledTaskDTO dto) {
        ScheduledTask t = taskMapper.selectById(id);
        if (t == null) {
            throw new BusinessException("任务不存在");
        }
        validateCron(dto.getCron());
        t.setName(dto.getName());
        t.setType(dto.getType());
        t.setCron(dto.getCron());
        t.setPayload(dto.getPayload());
        if (dto.getEnabled() != null) {
            t.setEnabled(dto.getEnabled());
        }
        t.setNextRun(computeNext(dto.getCron()));
        t.setUpdateTime(LocalDateTime.now());
        taskMapper.updateById(t);
    }

    public void delete(Long id) {
        taskMapper.deleteById(id);
    }

    public void runNow(Long id) {
        ScheduledTask t = taskMapper.selectById(id);
        if (t == null) {
            throw new BusinessException("任务不存在");
        }
        worker.execute(t);
    }

    public Page<ScheduledTaskLog> logs(Long taskId, int pageNum, int pageSize) {
        Page<ScheduledTaskLog> page = new Page<>(pageNum, pageSize);
        LambdaQueryWrapper<ScheduledTaskLog> wrapper = new LambdaQueryWrapper<ScheduledTaskLog>()
                .eq(taskId != null, ScheduledTaskLog::getTaskId, taskId)
                .orderByDesc(ScheduledTaskLog::getCreateTime);
        return logMapper.selectPage(page, wrapper);
    }

    private void validateCron(String cron) {
        try {
            CronExpression.parse(cron);
        } catch (Exception e) {
            throw new BusinessException("cron 表达式无效: " + cron);
        }
    }

    private LocalDateTime computeNext(String cron) {
        try {
            LocalDateTime next = CronExpression.parse(cron).next(LocalDateTime.now());
            return next != null ? next : LocalDateTime.now().plusDays(1);
        } catch (Exception e) {
            return LocalDateTime.now().plusDays(1);
        }
    }
}
