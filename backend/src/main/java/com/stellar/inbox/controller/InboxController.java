package com.stellar.inbox.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.common.annotation.RateLimit;
import com.stellar.enums.OperationType;
import com.stellar.inbox.dto.InboxCaptureDTO;
import com.stellar.inbox.dto.InboxQueryDTO;
import com.stellar.inbox.dto.InboxUpdateDTO;
import com.stellar.inbox.service.InboxService;
import com.stellar.inbox.vo.InboxNoteVO;
import com.stellar.inbox.vo.InboxStatsVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 收集箱接口（仅管理员）：随手丢入任意内容（GitHub 地址/网址/一段话）→
 * 异步 AI 整理（fetch_url + 结构化提交）→ 审核编辑 → 推送 Memos。
 * <p>推送为同步耗时操作（远端 HTTP），前端调用加大超时。
 */
@RestController
@RequestMapping("/inbox")
@RequiredArgsConstructor
public class InboxController {

    private final InboxService inboxService;

    @PostMapping("/capture")
    @AdminOnly
    @RateLimit(daily = 100)
    @Log(title = "收集箱", type = OperationType.INSERT)
    public Result<InboxNoteVO> capture(@Valid @RequestBody InboxCaptureDTO dto) {
        return Result.success(inboxService.capture(dto));
    }

    @GetMapping("/page")
    @AdminOnly
    @Log(title = "收集箱", type = OperationType.QUERY)
    public Result<Page<InboxNoteVO>> page(@ModelAttribute InboxQueryDTO query) {
        return Result.success(inboxService.page(query));
    }

    @GetMapping("/stats")
    @AdminOnly
    @Log(title = "收集箱", type = OperationType.QUERY)
    public Result<InboxStatsVO> stats() {
        return Result.success(inboxService.stats());
    }

    @PostMapping("/{id}/reorganize")
    @AdminOnly
    @RateLimit(daily = 50)
    @Log(title = "收集箱", type = OperationType.OTHER)
    public Result<InboxNoteVO> reorganize(@PathVariable Long id) {
        return Result.success(inboxService.reorganize(id));
    }

    @PutMapping("/{id}")
    @AdminOnly
    @Log(title = "收集箱", type = OperationType.UPDATE)
    public Result<InboxNoteVO> update(@PathVariable Long id, @Valid @RequestBody InboxUpdateDTO dto) {
        return Result.success(inboxService.update(id, dto));
    }

    @PostMapping("/{id}/push")
    @AdminOnly
    @Log(title = "收集箱", type = OperationType.OTHER)
    public Result<InboxNoteVO> push(@PathVariable Long id) {
        return Result.success(inboxService.push(id));
    }

    @DeleteMapping("/{id}")
    @AdminOnly
    @Log(title = "收集箱", type = OperationType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        inboxService.delete(id);
        return Result.success();
    }
}
