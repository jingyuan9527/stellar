package com.stellar.weekly.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.stellar.ai.service.AiChatService;
import com.stellar.ai.service.AiNotifyPublisher;
import com.stellar.ai.vo.AiNotifyMessage;
import com.stellar.common.BusinessException;
import com.stellar.infra.EmailGateway;
import com.stellar.system.entity.SysUser;
import com.stellar.system.service.UserService;
import com.stellar.weekly.entity.WeeklyRecord;
import com.stellar.weekly.entity.WeeklyReport;
import com.stellar.weekly.mapper.WeeklyRecordMapper;
import com.stellar.weekly.mapper.WeeklyReportMapper;
import com.stellar.weekly.util.WeekKeys;
import com.stellar.system.service.SysSettingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 周报生成：汇总本周速记 → LLM 总结成 Markdown 周报 → 落库 → 邮件投递 + 站内 SSE 通知。
 * <p>定时（ScheduledTaskWorker WEEKLY_REPORT）与手动触发共用 {@link #generateForUser}；
 * 逐用户生成、单用户失败落 failed 记录不影响其他用户。异步执行须由调用方在主线程
 * 解析 userId 传入（异步线程无 StpUtil 上下文）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyReportService {

    /** sys_setting 开关：自动生成总开关（仅 gate 定时路径，手动不受限） */
    private static final String SETTING_ENABLED = "weekly.report.enabled";
    /** sys_setting：指定生成模型 ID（空 = 默认文本模型） */
    private static final String SETTING_MODEL_ID = "weekly.report.model_id";
    /** sys_setting：prompt 模板可覆盖，{{weekKey}} 与 {{records}} 为占位符 */
    private static final String SETTING_PROMPT = "weekly.report.prompt";

    private static final String DEFAULT_PROMPT_TEMPLATE = """
            你是我的周报助理。以下是我本周（%s）提交的工作速记，请汇总成一份结构化周报。

            要求：
            1. 第一行输出「# 一句话标题」，概括本周工作主题；
            2. 之后用 Markdown 分节：## 本周完成 / ## 进行中 / ## 问题与风险 / ## 下周计划；
            3. 忠实基于速记内容归纳，不要虚构事实，零散条目可合并同类项；
            4. 语言简练，每条一句话以内；「下周计划」仅在速记有明确线索时写，否则写"暂无线索"。

            工作速记：
            %s""";

    private static final DateTimeFormatter RECORD_DATE_FMT =
            DateTimeFormatter.ofPattern("MM-dd E", Locale.CHINA);

    private final WeeklyRecordMapper recordMapper;
    private final WeeklyReportMapper reportMapper;
    private final UserService userService;
    private final AiChatService aiChatService;
    private final EmailGateway emailGateway;
    private final AiNotifyPublisher aiNotifyPublisher;
    private final SysSettingService settingService;

    /** 我的周报分页（创建时间倒序）。 */
    public Page<WeeklyReport> page(Long userId, int pageNum, int pageSize) {
        return reportMapper.selectPage(new Page<>(pageNum, pageSize),
                new LambdaQueryWrapper<WeeklyReport>()
                        .eq(WeeklyReport::getUserId, userId)
                        .orderByDesc(WeeklyReport::getCreateTime));
    }

    /** 我的周报详情（仅本人可见）。 */
    public WeeklyReport detail(Long userId, Long id) {
        WeeklyReport report = reportMapper.selectById(id);
        if (report == null || !report.getUserId().equals(userId)) {
            throw new BusinessException("周报不存在");
        }
        return report;
    }

    /**
     * 定时入口：给本周所有有速记的用户各生成一份周报。返回成功份数。
     * <p>weekly.report.enabled=false 时直接跳过（手动触发生成不受此开关限制）。
     */
    public int generateWeeklyReports(String generateType) {
        if (!settingService.getAsBoolean(SETTING_ENABLED, true)) {
            log.info("[周报] weekly.report.enabled=false，跳过自动生成");
            return 0;
        }
        LocalDate monday = WeekKeys.weekStart(LocalDate.now());
        String weekKey = WeekKeys.of(LocalDate.now());
        List<Long> userIds = recordMapper.selectUserIdsBetween(monday, monday.plusDays(6));
        int ok = 0;
        for (Long userId : userIds) {
            try {
                generateForUser(userId, weekKey, monday, generateType);
                ok++;
            } catch (Exception e) {
                log.warn("[周报] 用户 {} 周报生成失败: {}", userId, e.getMessage());
                markFailed(userId, weekKey, generateType, e.getMessage());
            }
        }
        log.info("[周报] 本轮生成完成 weekKey={} 成功 {}/{} 人", weekKey, ok, userIds.size());
        return ok;
    }

    /** 手动触发入口：controller 在主线程解析 userId 后调用，异步执行避免阻塞请求。 */
    @Async("aiTaskExecutor")
    public void generateForUserAsync(Long userId, String generateType) {
        LocalDate monday = WeekKeys.weekStart(LocalDate.now());
        String weekKey = WeekKeys.of(LocalDate.now());
        try {
            generateForUser(userId, weekKey, monday, generateType);
        } catch (Exception e) {
            log.warn("[周报] 用户 {} 手动生成失败: {}", userId, e.getMessage());
            markFailed(userId, weekKey, generateType, e.getMessage());
        }
    }

    void generateForUser(Long userId, String weekKey, LocalDate monday, String generateType) {
        List<WeeklyRecord> records = recordMapper.selectList(new LambdaQueryWrapper<WeeklyRecord>()
                .eq(WeeklyRecord::getUserId, userId)
                .ge(WeeklyRecord::getRecordDate, monday)
                .orderByAsc(WeeklyRecord::getRecordDate)
                .orderByAsc(WeeklyRecord::getCreateTime));
        if (records.isEmpty()) {
            throw new BusinessException("本周暂无工作记录");
        }

        Long modelId = resolveModelId();
        String prompt = buildPrompt(weekKey, records);
        // 走无 maxOutputTokens 上限的多消息重载：周报是长 Markdown，chatCompletion 的 100 token
        // 短输出上限会截断；异步线程无 StpUtil 上下文，subject 由主线程解析的 userId 显式传入
        String raw = aiChatService.chatCompletionWithMessages(
                List.of(Map.of("role", "user", "content", prompt)),
                modelId, "account", String.valueOf(userId));

        WeeklyReport report = upsertReport(userId, weekKey, raw, records.size(), modelId, generateType);
        sendEmailQuietly(userId, weekKey, report);
        aiNotifyPublisher.publish(new AiNotifyMessage("account:" + userId, "weekly", report.getId(), "completed"));
        log.info("[周报] 用户 {} 周报已生成 id={} weekKey={} type={}", userId, report.getId(), weekKey, generateType);
    }

    private WeeklyReport upsertReport(Long userId, String weekKey, String raw, int recordCount,
                                      Long modelId, String generateType) {
        String[] titleAndBody = splitTitle(raw, weekKey);
        WeeklyReport report = reportMapper.selectOne(new LambdaQueryWrapper<WeeklyReport>()
                .eq(WeeklyReport::getUserId, userId)
                .eq(WeeklyReport::getWeekKey, weekKey));
        boolean isNew = report == null;
        if (isNew) {
            report = new WeeklyReport();
            report.setUserId(userId);
            report.setWeekKey(weekKey);
            report.setDeleted(0);
            report.setCreateTime(LocalDateTime.now());
        }
        report.setTitle(titleAndBody[0]);
        report.setContent(titleAndBody[1]);
        report.setRecordCount(recordCount);
        report.setStatus(WeeklyReport.STATUS_GENERATED);
        report.setGenerateType(generateType);
        report.setModelId(modelId);
        report.setErrorMsg(null);
        report.setUpdateTime(LocalDateTime.now());
        if (isNew) {
            reportMapper.insert(report);
        } else {
            reportMapper.updateById(report);
        }
        return report;
    }

    /** 邮件投递：开关关/无邮箱/发送失败均只记日志降级，不影响周报落库状态。 */
    private void sendEmailQuietly(Long userId, String weekKey, WeeklyReport report) {
        try {
            if (!emailGateway.isEnabled()) {
                return;
            }
            SysUser user = userService.getById(userId);
            if (user == null || user.getEmail() == null || user.getEmail().isBlank()) {
                log.info("[周报] 用户 {} 未绑定邮箱，跳过邮件投递", userId);
                return;
            }
            emailGateway.send(user.getEmail(), "Stellar 周报 · " + weekKey, report.getContent());
        } catch (Exception e) {
            log.warn("[周报] 用户 {} 邮件投递失败: {}", userId, e.getMessage());
        }
    }

    private void markFailed(Long userId, String weekKey, String generateType, String errorMsg) {
        try {
            WeeklyReport report = reportMapper.selectOne(new LambdaQueryWrapper<WeeklyReport>()
                    .eq(WeeklyReport::getUserId, userId)
                    .eq(WeeklyReport::getWeekKey, weekKey));
            boolean isNew = report == null;
            if (isNew) {
                report = new WeeklyReport();
                report.setUserId(userId);
                report.setWeekKey(weekKey);
                report.setDeleted(0);
                report.setCreateTime(LocalDateTime.now());
            }
            report.setStatus(WeeklyReport.STATUS_FAILED);
            report.setGenerateType(generateType);
            report.setErrorMsg(errorMsg != null && errorMsg.length() > 1000
                    ? errorMsg.substring(0, 1000) : errorMsg);
            report.setUpdateTime(LocalDateTime.now());
            if (isNew) {
                reportMapper.insert(report);
            } else {
                reportMapper.updateById(report);
            }
            aiNotifyPublisher.publish(new AiNotifyMessage("account:" + userId, "weekly", report.getId(), "failed"));
        } catch (Exception e) {
            log.error("[周报] 落失败记录异常 userId={} weekKey={}", userId, weekKey, e);
        }
    }

    String buildPrompt(String weekKey, List<WeeklyRecord> records) {
        StringBuilder lines = new StringBuilder();
        for (WeeklyRecord record : records) {
            lines.append("[").append(record.getRecordDate().format(RECORD_DATE_FMT)).append("] ")
                    .append(record.getContent()).append('\n');
        }
        String template = settingService.get(SETTING_PROMPT, "");
        if (template.isBlank()) {
            return String.format(DEFAULT_PROMPT_TEMPLATE, weekKey, lines);
        }
        return template.replace("{{weekKey}}", weekKey).replace("{{records}}", lines.toString());
    }

    /** LLM 输出首行「# 标题」拆分：无标题行时以周标识兜底。 */
    String[] splitTitle(String raw, String weekKey) {
        String normalized = raw == null ? "" : raw.strip();
        int idx = normalized.indexOf('\n');
        String firstLine = idx >= 0 ? normalized.substring(0, idx).strip() : normalized;
        String body = idx >= 0 ? normalized.substring(idx + 1).strip() : "";
        if (firstLine.startsWith("# ")) {
            return new String[]{firstLine.substring(2).strip(), body};
        }
        return new String[]{"周报 " + weekKey, normalized};
    }

    private Long resolveModelId() {
        String raw = settingService.get(SETTING_MODEL_ID, "");
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException e) {
            log.warn("[周报] weekly.report.model_id 配置非法: {}", raw);
            return null;
        }
    }
}
