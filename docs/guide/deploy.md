# Deploy & Ops

## 镜像

单镜像多阶段：node22 构建 dist + maven temurin21 构建 jar → jlink 裁剪 musl JRE（`eclipse-temurin:21-jdk-alpine` jlink）→ alpine + Nginx + `entrypoint.sh`。后端 Maven 构建走 `backend/settings-docker.xml` 阿里云镜像源（规避构建机直连 Maven Central 429 限流），`dependency:go-offline` 失败自动重试 3 次；本地/IDE 构建不受影响（用户级 `~/.m2/settings.xml`）。

- `entrypoint.sh` PID1 托管双进程，崩溃自拉起，`docker stop` 信号转发；`JAVA_OPTS` 由 `.env` 注入（默认 `-XX:MaxRAMPercentage=60 -XX:MaxMetaspaceSize=256m`）
- 镜像 ~274MB；前后端构建合并单 stage 串行防 BuildKit 并发峰值；低内存加 swap
- Tomcat max 40 / Hikari 15/5 / Redis 池 4，见 `application.yml`

## CI

`.github/workflows/docker-build-push.yml`：push master / `v*` tag / 手动触发 → `ghcr.io/jingyuan9527/stellar`（latest + 版本 tag，GHA 缓存）。首次推包默认 private，需设 Public。

- 部署：`docker compose pull && up -d`，回滚指定 tag
- Nginx 安全头：`frontend/nginx.conf`（CSP/X-Frame-Options 等），`curl -I` 验收
- Nginx 传输与缓存：文本资源 gzip；带 hash 静态资产 `max-age=31536000, immutable`，入口 HTML `no-cache`（发版换版靠它）
- 字体：无外链 Google Fonts（会被 CSP `font-src 'self'` 拦截），封面工具字体经 `@fontsource/*` 自托管并随页面懒加载

## 安全部环境变量（.env）

| 变量 | 说明 | 生产建议 |
| --- | --- | --- |
| `CORS_ALLOWED_ORIGINS` | 前端源白名单（逗号分隔，禁通配） | 同源反代不触发 CORS，设为实际域名兜底跨域调试 |
| `TRUSTED_PROXIES` | 可信反代白名单（精确 IP 或 IPv4 CIDR） | 后端经 Docker 网桥访问时追加网段（如 `172.17.0.0/16`），否则限流按网关 IP 计数 |

限流阈值（`rate_limit.default_daily` / `rate_limit.default_user_daily`）不在 `.env`，改由后台「系统管理 → 系统设置」页配置（`sys_setting` 表，热加载，默认 50/200）。

配置错误会在启动日志暴露：`[CORS] 白名单源: [...]` 可验证 CORS 生效值。

## 数据库迁移

无 Flyway/Liquibase，schema 演进靠 `backend/src/main/resources/schema.sql` 幂等脚本：启动时 `spring.sql.init.mode=always` 自动执行，全量 `CREATE TABLE IF NOT EXISTS` + `ADD COLUMN IF NOT EXISTS`。

**重要：应用启动会自动跑 schema.sql，但仅当镜像内置的是最新 schema.sql。误旧镜像部署时新迁移不会生效**，需手动补或在库上单跑迁移片段（全部幂等，重复执行无害）。

### 手动执行方式

- DBX MCP 默认**拦截 DDL**（`SQL_BLOCKED: High-risk SQL`）。要代跑需在 DBX 设置放开 high-risk/DDL，否则用 psql 等客户端手执。
- 手动执行时逐条跑（客户端常见不支持一条连接多条语句）；`ADD COLUMN` 与 `COMMENT ON` 分开，先加列再注释。

### 历史迁移片段（生产补跑记录）

以下为生产部署后排查发现的补跑迁移，均已执行，与 schema.sql 收紧对齐：

| 表 | 补的列 | 说明 |
| --- | --- | --- |
| `sys_user` | `role VARCHAR(20)` | 权限模型收敛（管理员唯一来源 `sys_user.role`）。加列后按旧 `shop.admin.users` 一次性回填；存量 NULL 补 `user` |
| `sys_file` | `source VARCHAR(32) DEFAULT ''` | 文件来源标注，删除引用提示依赖此列 |

随后已全量校验：生产 32 张业务表全部存在，schema.sql 全部迁移列（`must_change_password`/`email`/`role`/`conch_ai_enabled`/`available_models`/`title`/`about`/`location`/`user_id`/`is_public`/`source`/`embedding`/`local_edited`/`conflict`/`conflicts`/`provider_id`/`model_type`/`attachment_*`/`rag_refs`/`mode`/`content_*`）与生产一致。遗留：生产多 `sys_ai_copy_result` 表（旧版本建，schema 当前无，属历史存量）。

**排查手法**（以后怀疑迁移没跟上时可复用）：
```sql
-- 生产每列核对：把 schema.sql 的 ADD COLUMN 名单换成 IN 值跑
SELECT column_name FROM information_schema.columns
WHERE table_name = 'sys_file' ORDER BY ordinal_position;
-- 表全集
SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename;
```

## 备份

`scripts/backup/backup.sh`：`pg_dump -Fc`，支持 `KEEP / RCLONE_TARGET / VALIDATE`，连接用 `PGHOST...` 或 `DB_URL` 解析，见 `scripts/backup/README.md`。
