# 03 站内定时任务中心（cron 式）

> 状态：已实现 / 2026-09-03 / 关联：`ai/service/AiVideoTaskWorker.java`(DB 驱动调度)、`infra/RedisMutex.java`、`scheduler/*` / 待 `mvn compile` + `pnpm build` 验证
> 方向：自己的效率/自动化

## 背景
用户要站内定时任务：定时跑 AI 模板、定时抓某 URL、定时发简报。项目已有成熟 DB 驱动单调度范式（`AiVideoTaskWorker`：`@Scheduled` 单线程扫表、串行不重叠、异常不中断整轮），多实例防重用 `RedisMutex`。

## 决策（已实现）
- 新增 `scheduled_task` + `scheduled_task_log` 两表（cron / type / payload / enabled / last_run / next_run / status）。
- `ScheduledTaskWorker`：`@Scheduled(fixedRate=60s)` 扫 `next_run<=now & enabled` 的任务，RedisMutex 防重，按 type 分发三类动作，结果落 log，CronExpression 算下次 next_run。
- 动作：AI_TEMPLATE（取模板 prompt → `AiChatService.chatCompletion`）、FETCH_URL（`WebPageFetchTool.execute().content()`）、REPORT（AI 生成简报 → `EmailGateway.send`）。
- `ScheduledTaskService`（CRUD/分页/立即执行/历史）+ `ScheduledTaskController`（`@AdminOnly`）。

## 影响
- 新增 scheduler 包（entity/mapper/service/worker/controller）+ 两表 + 前端 `/system/scheduler`。
- 复用 DB 驱动调度、AiChatService、WebPageFetchTool、EmailGateway、RedisMutex。

## 开放问题（已按默认决策，2026-09-03）
- 简报内容：首版用固定提示词（或指定 templateId），不聚合多数据源；收件人取 payload.email 或 `sys_setting` 的 `scheduler.report_email`，未配置则仅记录内容不发送。
- 手动立即执行：支持（`POST /scheduler/{id}/run`）。
- cron 编辑：文本输入（crontab 6 字段表达式）。

## 实现记录（2026-09-03）
- `scheduler/entity`：`ScheduledTask` / `ScheduledTaskLog`；`scheduler/mapper`：两 Mapper（+ `selectDue`）。
- `scheduler/service/ScheduledTaskWorker`：单调度扫描 + RedisMutex 防重 + 三类动作执行 + 下次 cron 计算；`execute` 公开供手动触发。
- `scheduler/service/ScheduledTaskService`：分页/增改删/runNow/logs（cron 创建时即校验并算 next_run）。
- `scheduler/controller/ScheduledTaskController`：`@AdminOnly` 的 6 个端点。
- 前端 `views/system/scheduler/index.vue` + 路由注册到 System 下（菜单自动出现）。
- payload 示例：AI_TEMPLATE=`{"templateId":1,"vars":{"date":"2026-09-03"}}`；FETCH_URL=`{"url":"https://..."}`；REPORT=`{"templateId":2,"email":"me@x.com","subject":"每日简报"}`。
