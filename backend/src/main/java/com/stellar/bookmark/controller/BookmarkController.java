package com.stellar.bookmark.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.annotation.Log;
import com.stellar.bookmark.dto.BookmarkBatchCreateDTO;
import com.stellar.bookmark.dto.BookmarkBatchDTO;
import com.stellar.bookmark.dto.BookmarkCategoryDTO;
import com.stellar.bookmark.dto.BookmarkCategoryReorderDTO;
import com.stellar.bookmark.dto.BookmarkQueryDTO;
import com.stellar.bookmark.dto.BookmarkSaveDTO;
import com.stellar.bookmark.service.BookmarkAiClassifyService;
import com.stellar.bookmark.service.BookmarkService;
import com.stellar.bookmark.vo.BookmarkBatchCreateResultVO;
import com.stellar.bookmark.vo.BookmarkCategoryVO;
import com.stellar.bookmark.vo.BookmarkClassifyApplyResultVO;
import com.stellar.bookmark.vo.BookmarkClassifyPlanVO;
import com.stellar.bookmark.vo.BookmarkFetchInfoVO;
import com.stellar.bookmark.vo.BookmarkJobResultVO;
import com.stellar.bookmark.vo.BookmarkVO;
import com.stellar.common.Result;
import com.stellar.common.annotation.AdminOnly;
import com.stellar.common.BusinessException;
import com.stellar.common.annotation.PublicAccess;
import com.stellar.common.annotation.RateLimit;
import com.stellar.enums.OperationType;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 书签接口：站主（管理员）收藏管理 + 游客公开浏览。
 * <p>管理接口全部 {@code @AdminOnly}；公开页 {@code @PublicAccess} + IP 限流，仅返回公开且有效书签。
 * 批量刷新简介/检测链接为串行耗时操作，前端加大超时。
 */
@Slf4j
@RestController
@RequestMapping("/bookmarks")
@RequiredArgsConstructor
public class BookmarkController {

    private final BookmarkService bookmarkService;
    private final BookmarkAiClassifyService bookmarkAiClassifyService;

    // ===== 游客公开浏览 =====

    @GetMapping("/public")
    @PublicAccess
    @RateLimit(daily = 120)
    @Log(title = "书签", type = OperationType.QUERY)
    public Result<Page<BookmarkVO>> pagePublic(@ModelAttribute BookmarkQueryDTO query) {
        return Result.success(bookmarkService.pagePublic(query));
    }

    /** 公开页分类角标：仅公开、未失效、非密藏书签参与计数。 */
    @GetMapping("/public/categories")
    @PublicAccess
    @RateLimit(daily = 120)
    @Log(title = "书签", type = OperationType.QUERY)
    public Result<List<BookmarkCategoryVO>> listPublicCategories() {
        return Result.success(bookmarkService.listPublicCategories());
    }

    // ===== 管理 =====

    @GetMapping
    @AdminOnly
    @Log(title = "书签", type = OperationType.QUERY)
    public Result<Page<BookmarkVO>> page(@ModelAttribute BookmarkQueryDTO query) {
        return Result.success(bookmarkService.page(query));
    }

    @PostMapping
    @AdminOnly
    @Log(title = "书签", type = OperationType.INSERT)
    public Result<BookmarkVO> create(@Valid @RequestBody BookmarkSaveDTO dto) {
        return Result.success(bookmarkService.create(dto));
    }

    /** 批量新增：一行一 URL，落库即返回，标题/健康检测/AI 简介异步后置处理。 */
    @PostMapping("/batch")
    @AdminOnly
    @Log(title = "书签", type = OperationType.INSERT)
    public Result<BookmarkBatchCreateResultVO> createBatch(@Valid @RequestBody BookmarkBatchCreateDTO dto) {
        return Result.success(bookmarkService.createBatch(dto));
    }

    /** 浏览器书签 HTML 导入：上传 bookmarks.html，可选把文件夹映射为分类。 */
    @PostMapping(value = "/import-html", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @AdminOnly
    @Log(title = "书签", type = OperationType.INSERT)
    public Result<BookmarkBatchCreateResultVO> importHtml(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "createCategories", defaultValue = "false") boolean createCategories) {
        try {
            String html = new String(file.getBytes(), StandardCharsets.UTF_8);
            return Result.success(bookmarkService.importHtml(html, createCategories));
        } catch (IOException e) {
            throw new BusinessException("读取书签文件失败");
        }
    }

    @PutMapping("/{id}")
    @AdminOnly
    @Log(title = "书签", type = OperationType.UPDATE)
    public Result<BookmarkVO> update(@PathVariable Long id, @Valid @RequestBody BookmarkSaveDTO dto) {
        dto.setId(id);
        return Result.success(bookmarkService.update(dto));
    }

    @DeleteMapping("/{id}")
    @AdminOnly
    @Log(title = "书签", type = OperationType.DELETE)
    public Result<Void> delete(@PathVariable Long id) {
        bookmarkService.delete(id);
        return Result.success();
    }

    @DeleteMapping
    @AdminOnly
    @Log(title = "书签", type = OperationType.DELETE)
    public Result<Void> deleteBatch(@RequestBody List<Long> ids) {
        bookmarkService.deleteBatch(ids);
        return Result.success();
    }

    // ===== 批量操作 =====

    @PostMapping("/batch/category")
    @AdminOnly
    @Log(title = "书签", type = OperationType.UPDATE)
    public Result<Void> batchCategory(@Valid @RequestBody BookmarkBatchDTO dto) {
        bookmarkService.batchCategory(dto);
        return Result.success();
    }

    @PostMapping("/batch/visibility")
    @AdminOnly
    @Log(title = "书签", type = OperationType.UPDATE)
    public Result<Void> batchVisibility(@Valid @RequestBody BookmarkBatchDTO dto) {
        bookmarkService.batchVisibility(dto);
        return Result.success();
    }

    @PostMapping("/batch/secret")
    @AdminOnly
    @Log(title = "书签", type = OperationType.UPDATE)
    public Result<Void> batchSecret(@Valid @RequestBody BookmarkBatchDTO dto) {
        bookmarkService.batchSecret(dto);
        return Result.success();
    }

    @PostMapping("/batch/ai-summary")
    @AdminOnly
    @Log(title = "书签", type = OperationType.OTHER)
    public Result<BookmarkJobResultVO> batchSummary(@RequestBody List<Long> ids) {
        return Result.success(bookmarkService.batchSummary(ids));
    }

    @PostMapping("/batch/check")
    @AdminOnly
    @Log(title = "书签", type = OperationType.OTHER)
    public Result<BookmarkJobResultVO> batchCheck(@RequestBody List<Long> ids) {
        return Result.success(bookmarkService.batchCheck(ids));
    }

    @PostMapping("/ai-summary-all")
    @AdminOnly
    @Log(title = "书签", type = OperationType.OTHER)
    public Result<BookmarkJobResultVO> summaryAll() {
        return Result.success(bookmarkService.summaryAll());
    }

    @PostMapping("/check-all")
    @AdminOnly
    @Log(title = "书签", type = OperationType.OTHER)
    public Result<BookmarkJobResultVO> checkAll() {
        return Result.success(bookmarkService.checkAll());
    }

    // ===== AI 智能分类（选中书签 → 方案 → 确认执行） =====

    /** 生成分类方案（仅调用一次 LLM 产结构化动作清单，不入库；每日限流防误触烧额度）。 */
    @PostMapping("/ai/classify/suggest")
    @AdminOnly
    @RateLimit(daily = 50)
    @Log(title = "书签AI分类", type = OperationType.OTHER)
    public Result<BookmarkClassifyPlanVO> classifySuggest(@RequestBody List<Long> ids) {
        return Result.success(bookmarkAiClassifyService.suggest(ids));
    }

    /** 执行分类方案（单事务，全成或全失；invalid 动作跳过并回显原因）。 */
    @PostMapping("/ai/classify/apply")
    @AdminOnly
    @Log(title = "书签AI分类", type = OperationType.UPDATE)
    public Result<BookmarkClassifyApplyResultVO> classifyApply(@RequestBody BookmarkClassifyPlanVO plan) {
        return Result.success(bookmarkAiClassifyService.apply(plan));
    }

    // ===== 新增弹窗 URL 即时抓取预览 =====

    @GetMapping("/fetch-info")
    @AdminOnly
    @Log(title = "书签", type = OperationType.QUERY)
    public Result<BookmarkFetchInfoVO> fetchInfo(@RequestParam String url) {
        return Result.success(bookmarkService.fetchInfo(url));
    }

    // ===== 分类管理 =====

    @GetMapping("/categories")
    @AdminOnly
    @Log(title = "书签", type = OperationType.QUERY)
    public Result<List<BookmarkCategoryVO>> listCategories() {
        return Result.success(bookmarkService.listCategories());
    }

    @PostMapping("/categories")
    @AdminOnly
    @Log(title = "书签", type = OperationType.INSERT)
    public Result<BookmarkCategoryVO> createCategory(@Valid @RequestBody BookmarkCategoryDTO dto) {
        return Result.success(bookmarkService.createCategory(dto));
    }

    @PutMapping("/categories/{id}")
    @AdminOnly
    @Log(title = "书签", type = OperationType.UPDATE)
    public Result<Void> updateCategory(@PathVariable Long id, @Valid @RequestBody BookmarkCategoryDTO dto) {
        dto.setId(id);
        bookmarkService.updateCategory(dto);
        return Result.success();
    }

    @DeleteMapping("/categories/{id}")
    @AdminOnly
    @Log(title = "书签", type = OperationType.DELETE)
    public Result<Void> deleteCategory(@PathVariable Long id) {
        bookmarkService.deleteCategory(id);
        return Result.success();
    }

    @PutMapping("/categories/reorder")
    @AdminOnly
    @Log(title = "书签", type = OperationType.UPDATE)
    public Result<Void> reorderCategories(@Valid @RequestBody BookmarkCategoryReorderDTO dto) {
        bookmarkService.reorderCategories(dto);
        return Result.success();
    }
}
