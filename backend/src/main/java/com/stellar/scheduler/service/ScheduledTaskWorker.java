package com.stellar.scheduler.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.stellar.ai.service.AiChatService;
import com.stellar.ai.entity.SysAiTemplate;
import com.stellar.ai.mapper.SysAiTemplateMapper;
import com.stellar.ai.tool.WebPageFetchTool;
import com.stellar.common.BusinessException;
import com.stellar.infra.EmailGateway;
import com.stellar.infra.RedisMutex;
import com.stellar.scheduler.entity.ScheduledTask;
import com.stellar.scheduler.entity.ScheduledTaskLog;
import com.stellar.scheduler.mapper.ScheduledTaskLogMapper;
import com.stellar.scheduler.mapper.ScheduledTaskMapper;
import com.stellar.system.service.SysSettingService;
import com.stellar.weekly.service.WeeklyReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Iterator;
import java.util.List;

/**
 * 定时任务调度执行器：DB 驱动单调度（@Scheduled 默认单线程，天然串行不重叠）。
 * <p>每分钟扫描 next_run 到期且启用的任务，逐项加 RedisMutex 防多实例重复触发，
 * 按 type 分发到三类动作（AI 模板 / 网页抓取 / 简报邮件），执行结果落 scheduled_task_log，
 * 并用 cron 计算下次执行时间写回 next_run。单任务失败不影响其他任务与后续扫描。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduledTaskWorker {

    private static final long LOCK_TTL_MS = 5 * 60 * 1000;
    private static final long POLL_INTERVAL_MS = 60_000;

    private final ScheduledTaskMapper taskMapper;
    private final ScheduledTaskLogMapper logMapper;
    private final AiChatService aiChatService;
    private final SysAiTemplateMapper templateMapper;
    private final WebPageFetchTool webPageFetchTool;
    private final EmailGateway emailGateway;
    private final SysSettingService settingService;
    private final RedisMutex redisMutex;
    private final ObjectMapper objectMapper;
    private final WeeklyReportService weeklyReportService;

    @Scheduled(fixedRate = POLL_INTERVAL_MS)
    public void scan() {
        try {
            List<ScheduledTask> due = taskMapper.selectDue(LocalDateTime.now());
            for (ScheduledTask task : due) {
                String lockKey = "stellar:scheduler:task:" + task.getId();
                if (!redisMutex.tryAcquire(lockKey, Duration.ofMillis(LOCK_TTL_MS))) {
                    continue;
                }
                try {
                    execute(task);
                } finally {
                    redisMutex.release(lockKey);
                }
            }
        } catch (Exception e) {
            log.error("[定时任务] 扫描异常: {}", e.getMessage(), e);
        }
    }

    /** 执行单个任务（定时扫描与手动立即执行共用）。 */
    public void execute(ScheduledTask task) {
        task.setStatus("running");
        task.setLastRun(LocalDateTime.now());
        taskMapper.updateById(task);

        long start = System.currentTimeMillis();
        ScheduledTaskLog taskLog = new ScheduledTaskLog();
        taskLog.setTaskId(task.getId());
        try {
            String output = switch (task.getType()) {
                case "AI_TEMPLATE" -> runAiTemplate(task.getPayload());
                case "FETCH_URL" -> runFetchUrl(task.getPayload());
                case "REPORT" -> runReport(task.getPayload());
                case "WEEKLY_REPORT" -> runWeeklyReport();
                default -> throw new BusinessException("未知任务类型: " + task.getType());
            };
            taskLog.setStatus("success");
            taskLog.setOutput(truncate(output, 4000));
            task.setStatus("success");
            task.setErrorMsg(null);
        } catch (Exception e) {
            taskLog.setStatus("failed");
            taskLog.setErrorMsg(truncate(e.getMessage(), 1000));
            task.setStatus("failed");
            task.setErrorMsg(truncate(e.getMessage(), 500));
            log.warn("[定时任务] 执行失败 taskId={}: {}", task.getId(), e.getMessage());
        } finally {
            taskLog.setDurationMs(System.currentTimeMillis() - start);
            taskLog.setCreateTime(LocalDateTime.now());
            logMapper.insert(taskLog);
            task.setNextRun(computeNext(task.getCron()));
            task.setUpdateTime(LocalDateTime.now());
            taskMapper.updateById(task);
        }
    }

    private LocalDateTime computeNext(String cron) {
        try {
            CronExpression ce = CronExpression.parse(cron);
            LocalDateTime next = ce.next(LocalDateTime.now());
            return next != null ? next : LocalDateTime.now().plusDays(1);
        } catch (Exception e) {
            log.warn("[定时任务] cron 解析失败 cron={}: {}", cron, e.getMessage());
            return LocalDateTime.now().plusDays(1);
        }
    }

    private String runAiTemplate(String payload) throws Exception {
        JsonNode node = objectMapper.readTree(payload);
        Long templateId = node.get("templateId").asLong();
        SysAiTemplate tpl = templateMapper.selectById(templateId);
        if (tpl == null) {
            throw new BusinessException("模板不存在: " + templateId);
        }
        String prompt = tpl.getPrompt();
        if (node.has("vars") && node.get("vars").isObject()) {
            for (Iterator<String> it = node.get("vars").fieldNames(); it.hasNext(); ) {
                String k = it.next();
                prompt = prompt.replace("{{" + k + "}}", node.get("vars").get(k).asText());
            }
        }
        return aiChatService.chatCompletion(prompt);
    }

    private String runFetchUrl(String payload) throws Exception {
        JsonNode node = objectMapper.readTree(payload);
        String url = node.get("url").asText();
        ObjectNode toolCall = objectMapper.createObjectNode();
        toolCall.put("id", "scheduler");
        ObjectNode fn = toolCall.putObject("function");
        fn.put("name", "fetch_url");
        fn.put("arguments", "{\"url\":\"" + url.replace("\"", "\\\"") + "\"}");
        return webPageFetchTool.execute(toolCall).content();
    }

    /** 周报 Agent：汇总各用户本周速记，LLM 总结成周报并投递（站内 + 邮件）。 */
    private String runWeeklyReport() {
        int ok = weeklyReportService.generateWeeklyReports("AUTO");
        return "已为 " + ok + " 位用户生成周报";
    }

    private String runReport(String payload) throws Exception {
        JsonNode node = objectMapper.readTree(payload);
        String prompt = "请生成一份今日站点运营简报，涵盖 AI 任务、备忘同步、商城订单的概览与异常提醒。";
        if (node.has("templateId") && !node.get("templateId").isNull()) {
            SysAiTemplate tpl = templateMapper.selectById(node.get("templateId").asLong());
            if (tpl != null) {
                prompt = tpl.getPrompt();
            }
        }
        String body = aiChatService.chatCompletion(prompt);
        String to = node.has("email") && !node.get("email").asText().isEmpty()
                ? node.get("email").asText()
                : settingService.get("scheduler.report_email", "");
        String subject = node.has("subject") ? node.get("subject").asText() : "Stellar 定时简报";
        if (to != null && !to.isEmpty() && emailGateway.isEnabled()) {
            emailGateway.send(to, subject, body);
            return "已发送简报至 " + to + "\n\n" + truncate(body, 2000);
        }
        return "未配置收件人或邮件未启用，简报内容如下：\n" + truncate(body, 2000);
    }

    private String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() > max ? s.substring(0, max) + "…(已截断)" : s;
    }
}
