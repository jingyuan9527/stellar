package com.stellar.weekly.controller;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.enums.OperationType;
import com.stellar.weekly.entity.WeeklyReport;
import com.stellar.weekly.service.WeeklyReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/weekly/reports")
@RequiredArgsConstructor
public class WeeklyReportController {

    private final WeeklyReportService service;

    @GetMapping("/page")
    public Result<Page<WeeklyReport>> page(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(service.page(userId(), pageNum, pageSize));
    }

    /** 内置默认提示词模板（{{weekKey}}/{{records}} 占位符），设置页展示与「重置」回填用。 */
    @GetMapping("/default-prompt")
    @AdminOnly
    @Log(title = "周报生成", type = OperationType.QUERY)
    public Result<String> defaultPrompt() {
        return Result.success(service.defaultPrompt());
    }

    /** 手动立即生成本周周报（异步执行，完成后经 SSE 推送通知）。 */
    @PostMapping("/generate")
    public Result<Void> generate() {
        service.generateForUserAsync(userId(), WeeklyReport.TYPE_MANUAL);
        return Result.success();
    }

    private Long userId() {
        return StpUtil.getLoginIdAsLong();
    }
}
