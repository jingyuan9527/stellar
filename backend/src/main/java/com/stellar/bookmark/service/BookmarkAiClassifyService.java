package com.stellar.bookmark.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.stellar.ai.service.AiChatService;
import com.stellar.bookmark.entity.Bookmark;
import com.stellar.bookmark.entity.BookmarkCategory;
import com.stellar.bookmark.mapper.BookmarkCategoryMapper;
import com.stellar.bookmark.mapper.BookmarkMapper;
import com.stellar.bookmark.vo.BookmarkClassifyApplyResultVO;
import com.stellar.bookmark.vo.BookmarkClassifyPlanVO;
import com.stellar.common.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * AI 书签分类：选中书签 → LLM 产结构化方案（function-calling 约束）→ 前端差异树确认 → apply 事务执行。
 * <p>走 {@link AiChatService#chatCompletionWithTools} 单次非流式调用（含 sys_ai_usage 计费），
 * 无 tools 参数降级诉求，故直接调用而非复用 {@link AiAgentLoopService}（后者需等待最终回答，多一轮 LLM 交互）；
 * 工具只用于约束输出形状，不在环内反复调用。
 * <p>护栏：单次书签 ≤50、动作 ≤20、新建分类 ≤10；suggest 接口每日限流见 Controller。
 * <p>apply 单事务执行：任一动作前置校验失败会标记 invalid 跳出不执行，已判定 ok 的动作全部原子提交，
 * 执行期异常整批回滚。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BookmarkAiClassifyService {

    /** 单次 AI 分类书签上限（一次 LLM 调用上下文可控，与批量新增一致） */
    public static final int MAX_CLASSIFY_BATCH = 50;
    /** 单方案动作数上限，防 LLM 产出爆炸式方案 */
    private static final int MAX_PLAN_ACTIONS = 20;
    /** 单方案新建分类数上限，防分类过度细分 */
    private static final int MAX_PLAN_CREATES = 10;
    /** 内置虚拟分组名，禁止作为分类名 */
    private static final Set<String> VIRTUAL_GROUP_NAMES = Set.of("全部", "公开", "私有", "未分类", "失效");

    /** LLM 提交方案的 function tool 名 */
    private static final String PLAN_TOOL_NAME = "submit_bookmark_plan";

    private final BookmarkMapper bookmarkMapper;
    private final BookmarkCategoryMapper categoryMapper;
    private final AiChatService aiChatService;
    private final ObjectMapper objectMapper;

    // ===== suggest：LLM 产方案 =====

    public BookmarkClassifyPlanVO suggest(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请先勾选书签");
        }
        if (ids.size() > MAX_CLASSIFY_BATCH) {
            throw new BusinessException("AI 分类单次最多 " + MAX_CLASSIFY_BATCH + " 条书签");
        }
        List<Bookmark> bookmarks = bookmarkMapper.selectBatchIds(ids);
        if (bookmarks.isEmpty()) {
            throw new BusinessException("所选书签不存在");
        }
        List<BookmarkCategory> categories = categoryMapper.selectList(null);
        List<Map<String, Object>> messages = buildClassifyMessages(bookmarks, categories);
        JsonNode resp = aiChatService.chatCompletionWithTools(messages, List.of(planToolDefinition()), null);
        BookmarkClassifyPlanVO plan = extractPlan(resp);
        if (plan == null || plan.getActions() == null || plan.getActions().isEmpty()) {
            throw new BusinessException("AI 未返回分类方案，请重试");
        }
        Set<Long> bookmarkIds = bookmarks.stream().map(Bookmark::getId).collect(Collectors.toSet());
        Set<Long> categoryIds = categories.stream().map(BookmarkCategory::getId).collect(Collectors.toSet());
        Map<String, BookmarkCategory> catByName = buildNameIndex(categories);
        List<BookmarkClassifyPlanVO.PlanAction> actions = validatePlan(plan.getActions(), bookmarkIds, categoryIds, catByName);
        plan.setActions(actions);
        plan.setBookmarkCount(countPlannedBookmarks(actions));
        log.info("[书签AI分类] suggest 方案完成 actions={} bookmarkCount={} selected={}",
                plan.getActions().size(), plan.getBookmarkCount(), ids.size());
        return plan;
    }

    // ===== apply：校验 + 单事务执行 =====

    @Transactional
    public BookmarkClassifyApplyResultVO apply(BookmarkClassifyPlanVO plan) {
        if (plan == null || plan.getActions() == null || plan.getActions().isEmpty()) {
            throw new BusinessException("方案为空，请重新生成");
        }
        // 对 DB 现状重新校验（suggest 后可能已有变化）
        List<BookmarkCategory> categories = categoryMapper.selectList(null);
        Set<Long> categoryIds = categories.stream().map(BookmarkCategory::getId).collect(Collectors.toSet());
        Map<String, BookmarkCategory> catByName = buildNameIndex(categories);
        Set<Long> bookmarkIds = bookmarkMapper.selectList(
                        new LambdaQueryWrapper<Bookmark>().select(Bookmark::getId)).stream()
                .map(Bookmark::getId).collect(Collectors.toSet());
        List<BookmarkClassifyPlanVO.PlanAction> actions = validatePlan(plan.getActions(), bookmarkIds, categoryIds, catByName);
        int executed = executeActions(actions);
        long invalid = actions.stream().filter(a -> "invalid".equals(a.getStatus())).count();
        log.info("[书签AI分类] apply 完成 executed={} invalid={}", executed, invalid);
        BookmarkClassifyApplyResultVO result = new BookmarkClassifyApplyResultVO();
        result.setExecuted(executed);
        result.setActions(actions);
        return result;
    }

    // ===== 方案校验（suggest/apply 共用） =====

    /** 校验并归一动作：过滤未知 id、复用撞名分类、标记冲突动作；保持输入顺序。缓存索引外置，便于 suggest/apply 复用。 */
    private List<BookmarkClassifyPlanVO.PlanAction> validatePlan(
            List<BookmarkClassifyPlanVO.PlanAction> raw,
            Set<Long> bookmarkIds, Set<Long> categoryIds, Map<String, BookmarkCategory> catByName) {
        if (raw.size() > MAX_PLAN_ACTIONS) {
            throw new BusinessException("AI 方案动作数超过上限 " + MAX_PLAN_ACTIONS);
        }
        // 预扫描：全部 merge 源 + delete 目标构成「将被移除」集合，供目标引用校验在动作出现先后之外也生效
        Set<Long> removedCategories = new HashSet<>();
        for (BookmarkClassifyPlanVO.PlanAction a : raw) {
            if (a == null) {
                continue;
            }
            if ("merge".equals(a.getType())) {
                if (a.getFromCategoryIds() == null || a.getCategoryId() == null) {
                    continue;
                }
                for (Long from : a.getFromCategoryIds()) {
                    if (categoryIds.contains(from) && !from.equals(a.getCategoryId())) {
                        removedCategories.add(from);
                    }
                }
            } else if ("delete".equals(a.getType()) && a.getCategoryId() != null && categoryIds.contains(a.getCategoryId())) {
                removedCategories.add(a.getCategoryId());
            }
        }
        List<BookmarkClassifyPlanVO.PlanAction> result = new ArrayList<>();
        Set<String> createdNames = new HashSet<>(); // 本方案新建分类名（lowercase）
        Set<Long> claimedRemoved = new HashSet<>(); // 主循环内已被 merge/delete 移除的分类（增量，判 merge 源互斥）
        int createCount = 0;
        for (BookmarkClassifyPlanVO.PlanAction a : raw) {
            if (a == null) {
                continue;
            }
            normalizeNulls(a);
            a.setStatus("ok");
            a.setReason(null);
            String type = a.getType();
            if (type == null) {
                markInvalid(a, "缺少动作类型");
                result.add(a);
                continue;
            }
            switch (type) {
                case "create" -> {
                    createCount++;
                    if (createCount > MAX_PLAN_CREATES) {
                        markInvalid(a, "方案新建分类数超过上限 " + MAX_PLAN_CREATES);
                        break;
                    }
                    if (!StringUtils.hasText(a.getName())) {
                        markInvalid(a, "分类名不能为空");
                        break;
                    }
                    String key = a.getName().trim().toLowerCase();
                    if (VIRTUAL_GROUP_NAMES.contains(a.getName().trim())) {
                        markInvalid(a, "不能使用内置分组名");
                        break;
                    }
                    BookmarkCategory existing = catByName.get(key);
                    if (existing != null || createdNames.contains(key)) {
                        // 撞既有分类/同方案已建 → 复用，不再新建
                        if (existing == null) {
                            a.setResolvedName(a.getName().trim());
                        } else {
                            a.setResolvedCategoryId(existing.getId());
                            a.setResolvedName(existing.getName());
                            if (removedCategories.contains(existing.getId())) {
                                markInvalid(a, "目标分类将被合并/删除，无法归类");
                                break;
                            }
                        }
                    } else {
                        createdNames.add(key);
                        a.setResolvedName(a.getName().trim());
                    }
                    filterBookmarkIds(a, bookmarkIds);
                }
                case "assign" -> {
                    if (a.getCategoryId() == null || !categoryIds.contains(a.getCategoryId())) {
                        markInvalid(a, "目标分类不存在");
                        break;
                    }
                    if (removedCategories.contains(a.getCategoryId())) {
                        markInvalid(a, "目标分类将被合并/删除，无法归类");
                        break;
                    }
                    filterBookmarkIds(a, bookmarkIds);
                }
                case "rename" -> {
                    if (a.getCategoryId() == null || !categoryIds.contains(a.getCategoryId())) {
                        markInvalid(a, "分类不存在");
                        break;
                    }
                    if (removedCategories.contains(a.getCategoryId())) {
                        markInvalid(a, "该分类将被合并/删除");
                        break;
                    }
                    if (!StringUtils.hasText(a.getName())) {
                        markInvalid(a, "新分类名不能为空");
                        break;
                    }
                    if (VIRTUAL_GROUP_NAMES.contains(a.getName().trim())) {
                        markInvalid(a, "不能使用内置分组名");
                        break;
                    }
                    BookmarkCategory other = catByName.get(a.getName().trim().toLowerCase());
                    if (other != null && !other.getId().equals(a.getCategoryId())) {
                        markInvalid(a, "目标分类名已存在");
                    }
                }
                case "merge" -> {
                    if (a.getCategoryId() == null || !categoryIds.contains(a.getCategoryId())) {
                        markInvalid(a, "目标分类不存在");
                        break;
                    }
                    if (removedCategories.contains(a.getCategoryId())) {
                        markInvalid(a, "目标分类将被其他动作合并/删除");
                        break;
                    }
                    if (a.getFromCategoryIds().isEmpty()) {
                        markInvalid(a, "未选择要合并的分类");
                        break;
                    }
                    if (a.getFromCategoryIds().contains(a.getCategoryId())) {
                        markInvalid(a, "目标分类不能同时作为合并源");
                        break;
                    }
                    List<Long> validFroms = a.getFromCategoryIds().stream()
                            .filter(categoryIds::contains).collect(Collectors.toList());
                    if (validFroms.isEmpty()) {
                        markInvalid(a, "合并源分类不存在");
                        break;
                    }
                    a.getFromCategoryIds().clear();
                    a.getFromCategoryIds().addAll(validFroms);
                    if (validFroms.stream().anyMatch(claimedRemoved::contains)) {
                        markInvalid(a, "合并源分类已被其他动作处理");
                        break;
                    }
                    claimedRemoved.addAll(validFroms);
                }
                case "delete" -> {
                    if (a.getCategoryId() == null || !categoryIds.contains(a.getCategoryId())) {
                        markInvalid(a, "分类不存在");
                        break;
                    }
                    claimedRemoved.add(a.getCategoryId());
                }
                default -> markInvalid(a, "未知动作类型");
            }
            result.add(a);
        }
        return result;
    }

    // ===== 执行 =====

    /** 单事务执行 ok 动作：先 create 建分类再统一处理其余，保证建好的分类可被本方案引用。 */
    private int executeActions(List<BookmarkClassifyPlanVO.PlanAction> actions) {
        int executed = 0;
        Map<String, Long> createdByName = new HashMap<>();
        for (BookmarkClassifyPlanVO.PlanAction a : actions) {
            if (!"ok".equals(a.getStatus()) || !"create".equals(a.getType())) {
                continue;
            }
            Long catId;
            if (a.getResolvedCategoryId() != null) {
                catId = a.getResolvedCategoryId(); // 撞名复用既有分类
            } else {
                catId = createdByName.get(a.getName().trim().toLowerCase()); // 同方案重复 create，复用首个已建分类
                if (catId == null) {
                    BookmarkCategory c = new BookmarkCategory();
                    c.setName(a.getName().trim());
                    c.setSortOrder(categoryMapper.selectCount(null).intValue());
                    c.setCreateTime(LocalDateTime.now());
                    c.setUpdateTime(LocalDateTime.now());
                    categoryMapper.insert(c);
                    catId = c.getId();
                    createdByName.put(a.getName().trim().toLowerCase(), catId);
                    a.setResolvedName(c.getName());
                    log.info("[书签AI分类] 新建分类 id={} name={}", catId, c.getName());
                }
            }
            a.setResolvedCategoryId(catId);
            assignBookmarks(a.getBookmarkIds(), catId);
            executed++;
        }
        for (BookmarkClassifyPlanVO.PlanAction a : actions) {
            if (!"ok".equals(a.getStatus())) {
                continue;
            }
            switch (a.getType()) {
                case "create" -> {
                    // 已在第一遍处理书签归属，这里仅计数回显（避免重跑 assign）
                    log.info("[书签AI分类] create 完成 name={} bookmarkCount={}", a.getResolvedName(), a.getBookmarkIds().size());
                }
                case "assign" -> {
                    assignBookmarks(a.getBookmarkIds(), a.getCategoryId());
                    executed++;
                    log.info("[书签AI分类] assign 完成 categoryId={} bookmarkCount={}",
                            a.getCategoryId(), a.getBookmarkIds().size());
                }
                case "rename" -> {
                    BookmarkCategory c = categoryMapper.selectById(a.getCategoryId());
                    if (c != null) {
                        c.setName(a.getName().trim());
                        c.setUpdateTime(LocalDateTime.now());
                        categoryMapper.updateById(c);
                        executed++;
                        log.info("[书签AI分类] rename 完成 categoryId={} name={}", c.getId(), c.getName());
                    }
                }
                case "merge" -> {
                    for (Long fromId : a.getFromCategoryIds()) {
                        bookmarkMapper.update(null, new LambdaUpdateWrapper<Bookmark>()
                                .set(Bookmark::getCategoryId, a.getCategoryId())
                                .set(Bookmark::getUpdateTime, LocalDateTime.now())
                                .eq(Bookmark::getCategoryId, fromId));
                        categoryMapper.deleteById(fromId);
                    }
                    executed++;
                    log.info("[书签AI分类] merge 完成 target={} sources={}", a.getCategoryId(), a.getFromCategoryIds());
                }
                case "delete" -> {
                    bookmarkMapper.update(null, new LambdaUpdateWrapper<Bookmark>()
                            .set(Bookmark::getCategoryId, null)
                            .set(Bookmark::getUpdateTime, LocalDateTime.now())
                            .eq(Bookmark::getCategoryId, a.getCategoryId()));
                    categoryMapper.deleteById(a.getCategoryId());
                    executed++;
                    log.info("[书签AI分类] delete 完成 categoryId={}", a.getCategoryId());
                }
                default -> log.warn("[书签AI分类] 执行跳过未知动作 type={}", a.getType());
            }
        }
        return executed;
    }

    /** 批量更新书签分类（null=未分类）。 */
    private void assignBookmarks(List<Long> ids, Long categoryId) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        bookmarkMapper.update(null, new LambdaUpdateWrapper<Bookmark>()
                .set(Bookmark::getCategoryId, categoryId)
                .set(Bookmark::getUpdateTime, LocalDateTime.now())
                .in(Bookmark::getId, ids));
    }

    // ===== 私有 helper =====

    /** 构建 LLM 上下文：现有分类清单 + 书签字段（id/title/url/summary/当前分类，note 不给）。 */
    private List<Map<String, Object>> buildClassifyMessages(List<Bookmark> bookmarks, List<BookmarkCategory> categories) {
        Map<Long, String> catNameById = categories.stream()
                .collect(Collectors.toMap(BookmarkCategory::getId, BookmarkCategory::getName, (a, b) -> a));
        String categoryList = categories.isEmpty() ? "（暂无自定义分类，可新建）"
                : categories.stream().map(c -> "id=" + c.getId() + " " + c.getName()).collect(Collectors.joining("；"));
        StringBuilder sb = new StringBuilder();
        sb.append("现有分类：").append(categoryList).append("\n\n书签清单（id / 标题 / 网址 / 简介 / 当前分类）：\n");
        for (Bookmark b : bookmarks) {
            String cat = b.getCategoryId() == null ? "未分类" : catNameById.getOrDefault(b.getCategoryId(), "未分类");
            sb.append("- id ").append(b.getId())
                    .append(" 标题「").append(StringUtils.hasText(b.getTitle()) ? b.getTitle() : "(无标题)").append("」")
                    .append(" 网址 ").append(b.getUrl());
            if (StringUtils.hasText(b.getSummary())) {
                sb.append(" 简介：").append(b.getSummary());
            }
            sb.append(" 当前分类：").append(cat).append("\n");
        }
        Map<String, Object> sys = new HashMap<>();
        sys.put("role", "system");
        sys.put("content", "你是书签整理助手，根据书签清单智能分类。要求：优先复用现有分类，确实没有合适分类时才新建，"
                + "新建分类数量越少越好，分类名简洁（2-8 字）。必须调用 " + PLAN_TOOL_NAME + " 工具提交完整方案，一个动作不得遗漏书签。");
        Map<String, Object> user = new HashMap<>();
        user.put("role", "user");
        user.put("content", sb.toString());
        return List.of(sys, user);
    }

    /** submit_bookmark_plan 工具定义：OpenAI 兼容 JSON Schema，参数即方案结构。 */
    private Map<String, Object> planToolDefinition() {
        return Map.of(
                "type", "function",
                "function", Map.of(
                        "name", PLAN_TOOL_NAME,
                        "description", "提交书签分类方案。书签分类任务必须以本工具输出结构化方案，方案即参数。"
                                + "动作类型：create=新建分类并指派书签（name 必填，bookmarkIds 为该分类下的书签）；"
                                + "assign=书签归入已有分类（categoryId 必填，bookmarkIds 必填）；"
                                + "rename=重命名已有分类（categoryId+name）；"
                                + "merge=把若干分类合并进目标分类（categoryId=目标，fromCategoryIds=源分类，源分类删除）；"
                                + "delete=删除分类（categoryId，其下书签归入未分类）。",
                        "parameters", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "actions", Map.of(
                                                "type", "array",
                                                "description", "动作列表",
                                                "items", Map.of(
                                                        "type", "object",
                                                        "properties", Map.of(
                                                                "type", Map.of("type", "string",
                                                                        "enum", List.of("create", "assign", "rename", "merge", "delete"),
                                                                        "description", "动作类型"),
                                                                "name", Map.of("type", "string",
                                                                        "description", "新建/重命名后的分类名（create/rename 必填）"),
                                                                "categoryId", Map.of("type", "integer",
                                                                        "description", "目标分类 id：assign/merge 目标、rename/delete 操作对象"),
                                                                "fromCategoryIds", Map.of("type", "array",
                                                                        "description", "merge 的源分类 id 列表",
                                                                        "items", Map.of("type", "integer")),
                                                                "bookmarkIds", Map.of("type", "array",
                                                                        "description", "受影响书签 id（create/assign 必填）",
                                                                        "items", Map.of("type", "integer"))
                                                        ),
                                                        "required", List.of("type")
                                                )
                                        )
                                ),
                                "required", List.of("actions")
                        )
                )
        );
    }

    /** 从 LLM 响应提取 submit_bookmark_plan 的 arguments 反序列化为方案。 */
    private BookmarkClassifyPlanVO extractPlan(JsonNode resp) {
        JsonNode toolCalls = resp.path("choices").path(0).path("message").path("tool_calls");
        if (!toolCalls.isArray()) {
            return null;
        }
        for (JsonNode tc : toolCalls) {
            if (!PLAN_TOOL_NAME.equals(tc.path("function").path("name").asText(""))) {
                continue;
            }
            String argsStr = tc.path("function").path("arguments").asText("{}");
            try {
                return objectMapper.readValue(argsStr, BookmarkClassifyPlanVO.class);
            } catch (Exception e) {
                log.warn("[书签AI分类] 方案 JSON 解析失败 toolCallId={}: {}", tc.path("id").asText(""), e.getMessage());
                return null;
            }
        }
        return null;
    }

    /** 分类名唯一索引（trim + lowercase，供复用判定）。 */
    private Map<String, BookmarkCategory> buildNameIndex(List<BookmarkCategory> categories) {
        return categories.stream()
                .collect(Collectors.toMap(c -> c.getName().trim().toLowerCase(), Function.identity(), (a, b) -> a));
    }

    private void normalizeNulls(BookmarkClassifyPlanVO.PlanAction a) {
        if (a.getBookmarkIds() == null) {
            a.setBookmarkIds(new ArrayList<>());
        }
        if (a.getFromCategoryIds() == null) {
            a.setFromCategoryIds(new ArrayList<>());
        }
    }

    /** 仅保留选中的真实书签 id；未知（已删/不存在）id 静默丢弃，避免整动作失效。 */
    private void filterBookmarkIds(BookmarkClassifyPlanVO.PlanAction a, Set<Long> bookmarkIds) {
        a.setBookmarkIds(a.getBookmarkIds().stream()
                .filter(bookmarkIds::contains)
                .distinct()
                .collect(Collectors.toList()));
    }

    private void markInvalid(BookmarkClassifyPlanVO.PlanAction a, String reason) {
        a.setStatus("invalid");
        a.setReason(reason);
        log.debug("[书签AI分类] 动作标记无效 type={} reason={}", a.getType(), reason);
    }

    /** 计划移动去重书签数。 */
    private int countPlannedBookmarks(List<BookmarkClassifyPlanVO.PlanAction> actions) {
        return (int) actions.stream()
                .filter(a -> "ok".equals(a.getStatus()))
                .flatMap(a -> a.getBookmarkIds().stream())
                .distinct().count();
    }
}