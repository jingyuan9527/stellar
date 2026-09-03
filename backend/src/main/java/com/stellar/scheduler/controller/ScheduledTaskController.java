package com.stellar.scheduler.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.scheduler.dto.ScheduledTaskDTO;
import com.stellar.scheduler.entity.ScheduledTask;
import com.stellar.scheduler.entity.ScheduledTaskLog;
import com.stellar.scheduler.service.ScheduledTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/scheduler")
@RequiredArgsConstructor
public class ScheduledTaskController {

    private final ScheduledTaskService service;

    @GetMapping("/page")
    @AdminOnly
    public Result<Page<ScheduledTask>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize,
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String name) {
        return Result.success(service.page(pageNum, pageSize, type, name));
    }

    @PostMapping
    @AdminOnly
    public Result<Long> create(@RequestBody ScheduledTaskDTO dto) {
        return Result.success(service.create(dto));
    }

    @PutMapping("/{id}")
    @AdminOnly
    public Result<Void> update(@PathVariable Long id, @RequestBody ScheduledTaskDTO dto) {
        service.update(id, dto);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @AdminOnly
    public Result<Void> delete(@PathVariable Long id) {
        service.delete(id);
        return Result.success();
    }

    @PostMapping("/{id}/run")
    @AdminOnly
    public Result<Void> run(@PathVariable Long id) {
        service.runNow(id);
        return Result.success();
    }

    @GetMapping("/{id}/logs")
    @AdminOnly
    public Result<Page<ScheduledTaskLog>> logs(
            @PathVariable Long id,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(service.logs(id, pageNum, pageSize));
    }
}
