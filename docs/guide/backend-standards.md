# 后端开发规范（Backend Standards）

> 适用范围：`backend/`（SpringBoot 3.5 + Java 21 + Maven + MyBatis-Plus + PostgreSQL + Sa-Token + Redis）。
> 来源：2026-09 全量代码审计后沉淀，与 [`frontend-standards.md`](./frontend-standards.md) 平级。冲突时以 [`RULES.md`](../../RULES.md) 为准。
> 现状事实（模块要点、日志切面、AI 链路等）见 [`architecture/backend.md`](../architecture/backend.md)；本文只写**规约（prescriptive）**。
> 违反本规范的 PR 视为不合格 PR。

## 一、分层与命名

```
com.stellar.<module>/
├── controller/   # 只做参数接收 → service → Result 包装，禁止业务逻辑
├── service/      # 业务逻辑唯一归属；接口+实现仅在确有多实现时拆
├── mapper/       # MyBatis-Plus BaseMapper；自定义 SQL 写 XML 或 @Select
├── entity/       # 表实体，BaseEntity 复用 id/create_time/update_time
└── dto/ vo/      # DTO=入参（@Valid 校验标注在字段上），VO=出参
```

- 类名 `XxxController / XxxService / XxxMapper / XxxDTO / XxxVO`；新增模块先建包骨架再填肉。
- Controller 方法一律返回 `Result<T>`（信封见 `common/Result.java`），错误码只用 `common/ResultCode` 已有枚举，不够再加，禁止裸返回 Map。
- 禁止 Controller 直接调 Mapper；禁止 Service 之间循环依赖（出现即抽第三方 Service 或事件）。

## 二、API 约定

| 项 | 约定 |
|---|---|
| 路径 | 模块名词复数小写 `/bookmarks`、动作子路径 `/config/reset-token`；REST 动词对应 GET/POST/PUT/DELETE |
| 分页 | 入参 `page/size`，出参统一 `PageResult<T>`（`common/`）；禁止自造分页结构 |
| 校验 | DTO 字段 `@NotBlank/@NotNull` + Controller `@Valid`，文案中文；跨字段校验进 Service 抛 BusinessException |
| 权限注解 | 默认登录可访问；**管理员专属必须标 `@AdminOnly`**（参照 AiProviderController 全注解覆盖）；游客可达标 `@PublicAccess` 并配 `@RateLimit` |
| 限流 | 登录/注册/AI/游戏/TTS 等公开或高成本端点必须 `@RateLimit`；新增公开端点自检此项 |
| 文档 | 行为变更同步 `docs/architecture/backend.md` 对应模块段（铁律 8） |

## 三、异常与日志

- 业务失败一律 `throw new BusinessException("中文文案")`，由 `GlobalExceptionHandler` 统一转 Result；**禁止** try-catch 后自行组装错误 Result。
- 系统/第三方异常可捕获后包装成 BusinessException 重抛（带原因），禁止静默吞掉；空 catch 出现即改（至少 `log.warn`）。
- 日志统一 `@Slf4j`，禁止 `LoggerFactory` 手写与 `System.out`；级别：正常业务流转 `debug`、外部调用与关键状态变更 `info`、可自动恢复异常 `warn`、需要人处理 `error`。
- 敏感信息（password/token/apiKey/secret）禁止进日志，输出前 mask（参照 `LogAspect` 脱敏与 `AiProviderService` 的 masked 做法）。
- 管理操作标 `@Log(title, type)` 进操作日志；QUERY 类成功不落库（LogAspect 降噪规则），失败必落。
- 关键异步链路（AI 生成、同步任务）必须有开始/成功/失败三条日志，失败落库可见。

## 四、事务与异步

- 多表写入必须在同一 `@Transactional`；**事务内禁止**发邮件/钉钉推送等外部 IO——移到提交后（`TransactionSynchronization.afterCommit`）或方法外。
- 同类自调用会使 `@Transactional` 失效：要么拆类，要么用编程式事务（参照 `AiKnowledgeService`、`AiImageTaskWorker` 现成写法）。
- `@Async` 方法**禁止**读取 Web 上下文（`StpUtil`/Request）：调用方在主线程先解析 userId 等参数显式传入（gotchas「异步线程无 web 上下文」）。
- 异步任务抛事务未提交数据问题：先提交再触发（gotchas「事务未提交就发异步任务」）。
- 涉及资金/库存/卡密的并发扣减用 `FOR UPDATE` 行锁（参照 `ShopOrderService` / `ShopConsumeService`），禁止 check-then-act。

## 五、数据库变更 SOP

无 Flyway/Liquibase，迁移靠 `schema.sql` 幂等脚本 + 生产补跑（机制见 `deploy.md`）。新增/变更表结构必按此 checklist：

1. `schema.sql` 增加幂等 DDL（`IF NOT EXISTS` / 先查后加列），不破坏已有库。
2. 同步新增/修改 `entity/` 实体字段与注释。
3. 有出参变化同步前端 `frontend/src/types/api.d.ts`。
4. 涉及存量数据的行为变更：写兼容回填（gotchas「行为变更须迁移存量数据」），并在 `deploy.md` 补跑记录登记。
5. 新表默认带 `BaseEntity` 四字段与必要索引；查询条件列建索引。

## 六、安全底线

- Secrets 只进 `application-local.yml`（gitignored）或环境变量，**禁止**入 `application.yml` 与任何提交（铁律 9）；外部密钥按设计存 `sys_setting`。
- 对外校验类接口（token/口令/防探测）错误一律 404 不回 403，比较用常量时间比较（参照 `SecretBookmarkService` 模式）。
- 密码存储 bcrypt；管理页敏感配置改动走 `@AdminOnly` + `@Log`。
- CORS 白名单禁通配（启动校验兜底）；新增公开接口必须评估限流与越权（横向：资源归属校验；纵向：注解覆盖）。
- Cookie 会话注意 CSRF 面（sa-token `is-read-cookie: true` 时），跨站写操作优先 header token 路径。

## 七、性能护栏

- 禁止 `selectList(null)` 拉全表做计数/投影——计数用 `GROUP BY` 聚合 SQL，取 ID 用 `select(Entity::getId)` 投影。
- 批量更新禁止循环逐条 `updateById`，用 `update(wrapper)` 一条 SQL（或 `updateBatchById` 有明确上限时）。
- 列表端点必须分页；确无分页的全量接口要在注释说明量级依据。
- 新增查询量大时先 `EXPLAIN`，慢查询进 `gotchas.md` 备案。

## 八、测试规约

- 新增/修改 Service 业务逻辑必须带单测：放置于 `src/test/java/com/stellar/<module>/`，命名 `XxxServiceTest`。
- Mock 手法三条约定见 `commands.md`（mock 注入写法），沿用不另起炉灶。
- 高风险路径（并发扣减、状态机、金额计算）必须测；纯 getter/组装类不强制。
- 提交前 `mvn compile` 全绿；涉及被测模块改动后跑 `mvn test` 该模块用例。

## 九、验收命令

```bash
mvn compile      # 编译零错误
mvn test         # 全量用例（当前基线全绿）
```
