package com.stellar.weekly.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.weekly.dto.WeeklyRecordDTO;
import com.stellar.weekly.entity.WeeklyRecord;
import com.stellar.weekly.service.WeeklyRecordService;
import com.stellar.weekly.vo.WeeklyOverviewVO;
import com.stellar.weekly.vo.WeeklyScheduleVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/weekly")
@RequiredArgsConstructor
public class WeeklyRecordController {

    private final WeeklyRecordService service;

    @PostMapping("/records")
    public Result<Long> create(@RequestBody @Valid WeeklyRecordDTO dto) {
        return Result.success(service.create(userId(), dto.getContent()));
    }

    /** 本周速记时间线（周一 00:00 起）。 */
    @GetMapping("/records/current")
    public Result<List<WeeklyRecord>> current() {
        return Result.success(service.currentWeek(userId()));
    }

    @DeleteMapping("/records/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        service.delete(userId(), id);
        return Result.success();
    }

    /** 状态卡：本周进度 + 下次自动生成时间 + 最近一份周报。 */
    @GetMapping("/overview")
    public Result<WeeklyOverviewVO> overview() {
        return Result.success(service.overview(userId()));
    }

    /** 自动生成任务状态（设置页只读展示；启停唯一开关在定时任务中心）。 */
    @GetMapping("/schedule")
    @AdminOnly
    public Result<WeeklyScheduleVO> schedule() {
        return Result.success(service.schedule());
    }

    private Long userId() {
        return StpUtil.getLoginIdAsLong();
    }
}
