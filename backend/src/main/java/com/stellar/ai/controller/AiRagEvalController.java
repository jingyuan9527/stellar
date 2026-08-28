package com.stellar.ai.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.annotation.Log;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.ai.dto.RagEvalCaseDTO;
import com.stellar.ai.entity.RagEvalCase;
import com.stellar.ai.entity.RagEvalCaseDraft;
import com.stellar.ai.entity.RagEvalResult;
import com.stellar.ai.service.RagEvalService;
import com.stellar.ai.vo.RagEvalRunVO;
import com.stellar.ai.vo.RagFeedbackVO;
import com.stellar.enums.OperationType;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * RAG 数据飞轮（仅管理员）：评估集 CRUD（golden set）、离线跑分（纯检索 recall@k）、
 * 反馈复盘分页（bad case 原料）。跑分不改写/不重排/不调 LLM，纯检索路径。
 */
@Slf4j
@RestController
@RequestMapping("/ai/rag/eval")
@RequiredArgsConstructor
public class AiRagEvalController {

    private final RagEvalService ragEvalService;

    @GetMapping("/case")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.QUERY)
    public Result<Page<RagEvalCase>> pageCases(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(ragEvalService.pageCases(pageNum, pageSize));
    }

    @PostMapping("/case")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.INSERT)
    public Result<Void> createCase(@Valid @RequestBody RagEvalCaseDTO dto) {
        ragEvalService.createCase(dto);
        return Result.success();
    }

    @PutMapping("/case")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.UPDATE)
    public Result<Void> updateCase(@Valid @RequestBody RagEvalCaseDTO dto) {
        ragEvalService.updateCase(dto);
        return Result.success();
    }

    @DeleteMapping("/case/{id}")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.DELETE)
    public Result<Void> deleteCase(@PathVariable Long id) {
        ragEvalService.deleteCase(id);
        return Result.success();
    }

    /**
     * 跑分：默认纯检索路径（不调 LLM，秒级），mode=full 走完整管线（含改写/重排/loop，与线上一致，较慢）。
     * 返回本次 run 汇总 + 明细。
     */
    @PostMapping("/run")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.OTHER)
    public Result<RagEvalRunVO> run(@RequestParam(defaultValue = "retrieval") String mode) {
        return Result.success(ragEvalService.runEvaluation(mode));
    }

    /** 某次跑分批次的全部结果（按 runId 回看/回归对比）。 */
    @GetMapping("/run/{runId}")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.QUERY)
    public Result<List<RagEvalResult>> runResults(@PathVariable String runId) {
        return Result.success(ragEvalService.getRunResults(runId));
    }

    /** 最近的跑分批次列表（回看历史跑分用）。 */
    @GetMapping("/run")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.QUERY)
    public Result<List<String>> recentRuns(@RequestParam(defaultValue = "20") int limit) {
        return Result.success(ragEvalService.listRecentRuns(limit));
    }

    /**
     * 一键采集候选用例（数据飞轮）：把"被点赞且带 RAG 引用"的回答生成候选草稿，待人工确认。
     */
    @PostMapping("/draft/collect")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.OTHER)
    public Result<Integer> collectDrafts() {
        return Result.success(ragEvalService.collectDrafts());
    }

    /** 候选用例分页（确认/删除前先看采集到了什么）。 */
    @GetMapping("/draft")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.QUERY)
    public Result<Page<RagEvalCaseDraft>> pageDrafts(
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(ragEvalService.pageDrafts(pageNum, pageSize));
    }

    /** 删除单条候选草稿（误采集/低质量清理）。 */
    @DeleteMapping("/draft/{id}")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.DELETE)
    public Result<Void> deleteDraft(@PathVariable Long id) {
        ragEvalService.deleteDraft(id);
        return Result.success();
    }

    /** 批量确认入库：草稿复制为正式评估用例并删除草稿。body: {"ids":[1,2,3]} */
    @PostMapping("/draft/confirm")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.INSERT)
    public Result<Integer> confirmDrafts(@RequestBody Map<String, List<Long>> body) {
        List<Long> ids = body == null ? null : body.get("ids");
        return Result.success(ragEvalService.confirmDrafts(ids));
    }

    /**
     * 反馈复盘分页（bad case 原料）：value 过滤（-1=坏样本/1=好样本/空=全部），
     * 联查消息 content 与 RAG 引用。
     */
    @GetMapping("/feedback")
    @AdminOnly
    @Log(title = "RAG评估", type = OperationType.QUERY)
    public Result<Page<RagFeedbackVO>> feedback(
            @RequestParam(required = false) Integer value,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        return Result.success(ragEvalService.pageFeedback(value, pageNum, pageSize));
    }
}