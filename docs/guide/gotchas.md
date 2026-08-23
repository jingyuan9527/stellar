# Gotchas

## JDK 21 Agent

JDK21 禁止动态加载 agent（JEP 451），Mockito/jacoco 需 `-XX:+EnableDynamicAgentLoading -Djdk.attach.allowAttachSelf=true`，`pom.xml` 已配勿删。`JAVA_HOME` 可能指向 JDK8，注意切 21。

## Auto-import dts

`src/types/auto-imports.d.ts` / `components.d.ts` 由 `unplugin-*` 生成，`pnpm typecheck` 报 `Cannot find name X` 时跑 `pnpm dev` 重生成，勿手改。

## PowerShell

` -Dspring-boot.run.profiles=local` 会被 PowerShell 拆参，用 `$env:SPRING_PROFILES_ACTIVE="local"`。

## local Profile

`application.yml` 仅占位符，真实 DB/Redis 在 gitignored `application-local.yml`（`spring.sql.init.mode=always` 执行 `schema.sql`）。无 local  profile 起于 localhost 会连失败；Redis 空 URL 懒连接，首次使用才暴露。

`spring.data.redis.database` 必须显式设（url 末段 `/db` Lettuce 可能不解析），local 固定 1，部署用 `REDIS_DATABASE`。

## Layout 高度

`BasicLayout` 用 `100vh`，登录页 `100dvh`，勿改 `100%`（Naive UI provider 链不传高度会坍缩）。

## 字体与 CSP

CSP `style-src/font-src 'self'` 会拦截 Google Fonts 等外链字体（线上静默失效）。需要 web 字体一律经 `@fontsource/*` 自托管，且 import 写在使用页面（如 cover 工具），随路由懒加载不进首屏。

## Sa-Token 升级

sa-token-redis-jackson 各版本 Session 序列化格式不兼容（如 1.38 的 `SaSessionForJacksonCustomized` 在 1.46 已删除），升级后旧会话反序列化会抛 `InvalidTypeIdException` 且**登录接口直接 500**。升级 sa-token 后需清理 Redis 中 `Authorization:login:session:*` 旧键（token 映射键为纯字符串不受影响）。

## 行为变更须迁移存量数据

IDOR 加固（`FileController` 私有文件仅上传者可读）上线时未回填历史数据的 `user_id`，导致全部旧私有图片 403 裂图。凡新增"按归属校验/按字段过滤"类逻辑，上线前先 `UPDATE` 回填存量行，否则新旧数据行为不一致。

## 无界查询护栏

- 日志导出 `/log/export` 上限 5 万行（`SysLogService.list` LIMIT），超量请按时间范围分段导出。
- 聊天消息单次加载上限最近 500 条（`AiChatSessionService.selectLatestMessages`），更早历史不回显。
- AI 用量统计 `stats()` 结果 Redis 缓存 60s（cache 名 `ai-usage-stats`，TTL 档见 `RedisConfig`），新记录最多延迟 1 分钟可见。
- 备忘搜索依赖 `pg_trgm` GIN 索引（`idx_memos_note_content_trgm`），schema.sql 幂等创建；手工建库需确认扩展可建。
