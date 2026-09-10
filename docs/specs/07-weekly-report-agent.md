# 07 周报 Agent：工作速记 + 每周五自动总结

> 状态：已实现 / 2026-09-05 / 关联：`weekly/`（新增模块）、`scheduler/service/ScheduledTaskWorker.java`(WEEKLY_REPORT case)、`config/WeeklyTaskInitializer.java`、`frontend/api/weekly.ts`、`frontend/views/weekly/index.vue`
> 方向：新增特性模块

## 背景
用户需要一个周报 Agent：工作日（周一到周五）随手把工作内容"发给"Agent，每周五下午系统自动把本周记录用 LLM 总结成一份周报，投递给用户（站内 + 邮件）。多用户隔离，本周有记录的每个用户各生成一份。

## 决策
- **记录形态为速记式**（非对话式）：输入框提交即存 `weekly_record`（content + record_date），页面展示本周时间线，可删除本人记录。不做多轮对话（`/ai/chat` 已有），实现简单可靠。
- **调度复用定时任务中心**：`ScheduledTaskWorker` 新增 `WEEKLY_REPORT` 任务类型（经 service 缝调 `WeeklyReportService.generateWeeklyReports("AUTO")`），任务行由 `WeeklyTaskInitializer` 启动播种，默认 cron `0 0 17 ? * FRI`（周五 17:00，容器 TZ=Asia/Shanghai）。cron/启用/手动执行/日志全部复用 `/system/scheduler` 管理页，无新管理界面。**自动生成启停为单一开关**：唯一控制点为该任务行 enabled（停用后 `selectDue` 不再触发）；任务曾在任务中心被删除则重启不再重播（播种计数含已删除墓碑 `countByTypeIncludingDeleted`）。
- **生成**：聚合窗口 = 本周一 00:00 ~ 生成时刻（`WeekKeys` 按 ISO 周，week-based-year 防跨年错周）；逐用户拼 prompt（默认模板可被 `sys_setting: weekly.report.prompt` 覆盖，`{{weekKey}}`/`{{records}}` 占位；`GET /weekly/reports/default-prompt` `@AdminOnly` 下发内置默认模板，设置页加载时未自定义即展示该模板供直接编辑，「重置为默认模板」按钮可回填）→ `AiChatService.chatCompletion`（`weekly.report.model_id` 可指定模型，空=默认文本模型）→ 落 `weekly_report`（user_id+week_key 唯一，重复生成 upsert 覆盖，首行 `# 标题` 解析为 title）。
- **投递**：邮件走 `EmailGateway`（收件人 `sys_user.email`，开关关/无邮箱/发送失败均静默降级只站内）；站内实时提醒复用 aiNotify SSE 通道（`AiNotifyMessage.type="weekly"`，subject=`account:<userId>`），前端 `store/aiNotify` 事件分支 + 周报页监听刷新。
- **失败隔离**：单用户失败落 `status=failed + error_msg`（同样可站内查看并手动重试），不影响其他用户。
- **手动生成**：`POST /weekly/reports/generate`，controller 主线程解析 userId 后 `@Async("aiTaskExecutor")` 执行（gotcha：异步线程无 StpUtil 上下文）；手动生成不受开关限制（自动启停唯一开关在定时任务中心 WEEKLY_REPORT 行 enabled）。
- **模块依赖**：weekly → infra(EmailGateway) / ai(AiChatService、AiNotifyPublisher) / system(UserService、SysSettingService)；查询任务下次执行时间走端口缝 `weekly/port/SchedulerInfoPort`（实现 `scheduler/port/WeeklySchedulerAdapter`，依赖方向 scheduler→weekly.port 无环）。`com.stellar.weekly.mapper` 已加入 `@MapperScan`。

## 影响
- 新表 `weekly_record` / `weekly_report`（schema.sql 尾部幂等追加）；新配置键 `weekly.report.model_id` / `weekly.report.prompt`（sys_setting 热加载，无需代码改动；自动启停不再走 sys_setting，收敛到定时任务中心任务行 enabled）。
- 前端新路由 `/weekly`（order 4，登录可见，菜单自动出现），单页 = 状态卡（weekKey/已记条数/下次生成时间/立即生成）+ 速记输入 + 本周时间线 + 历史周报列表 + Drawer Markdown 详情（html:false + sanitize）。
- 单测：`WeeklyReportServiceTest`（prompt/标题拆分/upsert/失败隔离/开关/模型解析）、`WeekKeysTest`（含跨年周）。

## 已知边界
- 周五 17:00 之后补记的内容会归入**下周**聚合；需要的话在任务中心把 cron 调晚（如 18:00）。
- 自动生成启停只认任务中心该任务行 enabled，设置页「周报生成」卡为只读展示（`GET /weekly/schedule`），不再有第二个开关。
- 邮件为纯文本（现有 EmailGateway 能力），Markdown 排版以站内 Drawer 渲染为准。
- 自动生成依赖容器时区为 Asia/Shanghai（部署既有约定）。
