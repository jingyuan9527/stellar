# Gotchas

## JDK 21 Agent

JDK21 禁止动态加载 agent（JEP 451），Mockito/jacoco 需 `-XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true`，`pom.xml` 已配勿删。`JAVA_HOME` 可能指向 JDK8，注意切 21。

## Auto-import dts

`src/types/auto-imports.d.ts` / `components.d.ts` 由 `unplugin-*` 生成，`pnpm typecheck` 报 `Cannot find name X` 时跑 `pnpm dev` 重生成，勿手改。

## PowerShell

` -Dspring-boot.run.profiles=local` 会被 PowerShell 拆参，用 `$env:SPRING_PROFILES_ACTIVE="local"`。

## local Profile

`application.yml` 仅占位符，真实 DB/Redis 在 gitignored `application-local.yml`（`spring.sql.init.mode=always` 执行 `schema.sql`）。无 local  profile 起于 localhost 会连失败；Redis 空 URL 懒连接，首次使用才暴露。

前端本地开发可能以 `http://localhost:5173` 或 `http://127.0.0.1:5173` 打开，二者在浏览器里是不同的 Origin。`local` profile 默认同时放行这两个来源；如果浏览器报登录请求 403，先检查后端启动日志的 `[CORS] 白名单源`。

`spring.data.redis.database` 必须显式设（url 末段 `/db` Lettuce 可能不解析），local 固定 1，部署用 `REDIS_DATABASE`。

## Layout 高度

`BasicLayout` 用 `100vh`，登录页 `100dvh`，勿改 `100%`（滚动容器与移动端地址栏会改变可用高度）。

## 字体与 CSP

CSP `style-src/font-src 'self'` 会拦截 Google Fonts 等外链字体（线上静默失效）。需要 web 字体一律经 `@fontsource/*` 自托管，且 import 写在使用页面（如 cover 工具），随路由懒加载不进首屏。

## Sa-Token 升级

sa-token-redis-jackson 各版本 Session 序列化格式不兼容（如 1.38 的 `SaSessionForJacksonCustomized` 在 1.46 已删除），升级后旧会话反序列化会抛 `InvalidTypeIdException` 且**登录接口直接 500**。升级 sa-token 后需清理 Redis 中 `Authorization:login:session:*` 旧键（token 映射键为纯字符串不受影响）。

## 异步线程无 web 上下文

`@Async` 任务跑在 `aiTaskExecutor` 上，没有 `RequestContextHolder`，Sa-Token 拿不到 `HttpServletRequest`：
**`StpUtil.isLogin()` 会抛 `SaTokenException("非 web 上下文无法获取 HttpServletRequest")`**（不是返回 false）。
凡异步线程可达的代码路径都要么 try/catch 降级（`ExternalCallLogger`、`GameScoreService`、`AiChatService.currentSubject`），
要么在主线程解析好主体再传参（`AiChatService` 的"异步线程版"重载、`ExternalCallLogger` 的 operator 重载）。
典型故障：书签新增后 `AiChatService.currentSubject()`（位于 try 之外）抛异常 → AI 简介立刻置"生成失败"，手动重试走请求线程却正常。

**两种修复都已落地：**
- 兜底降级：`AiChatService.currentSubject()` 已 try/catch，无 web 上下文时降级为 `ip:unknown`，保证不阻断 AI 调用（但丢失归属）。
- 精确归属：`BookmarkService.resolveSubject()` 在主线程用 `SubjectUtils.subjectType()/subjectId()` 解析 `{type,id}`，经 `BookmarkAiService.postCreateAsync(..., subjectType, subjectId)` → `doSummary` → `generateSummary` → `AiAgentLoopService.runWithDegrade(..., subjectType, subjectId)` → `AiChatService.chatCompletionWithTools/chatCompletionWithMessages` 的"异步线程版"重载一路透传，最终落到 `sys_ai_usage` 的 `subject_type/subject_id`。
  新增异步 AI 调用时照此模式：主线程解析主体 + 加异步版重载，勿依赖 `currentSubject()` 的兜底（会变 anonymous）。
  若不想透传两串参数，也可借 `AiChatSessionService` 的做法在异步任务内用 `RequestContextHolder.setRequestAttributes(...)` 临时复现 web 上下文。

## 事务未提交就发异步任务

`@Transactional` 方法内直接调 `@Async` 后置任务，异步线程是独立连接（READ COMMITTED），
`selectById` 会读到 **null** 而静默跳过整批后置处理（状态永久停在"进行中"，前端轮询不停）。
必须挂 afterCommit 再发：`BookmarkService.afterCommit(Runnable)`，已用于新增/批量新增/编辑改 URL 三处。

## 行为变更须迁移存量数据

IDOR 加固（`FileController` 私有文件仅上传者可读）上线时未回填历史数据的 `user_id`，导致全部旧私有图片 403 裂图。凡新增"按归属校验/按字段过滤"类逻辑，上线前先 `UPDATE` 回填存量行，否则新旧数据行为不一致。

## 无界查询护栏

- 日志导出 `/log/export` 上限 5 万行（`SysLogService.list` LIMIT），超量请按时间范围分段导出。
- 聊天消息单次加载上限最近 500 条（`AiChatSessionService.selectLatestMessages`），更早历史不回显。
- AI 用量统计 `stats()` 结果 Redis 缓存 60s（cache 名 `ai-usage-stats`，TTL 档见 `RedisConfig`），新记录最多延迟 1 分钟可见。
- 备忘搜索依赖 `pg_trgm` GIN 索引（`idx_memos_note_content_trgm`），schema.sql 幂等创建；手工建库需确认扩展可建。
