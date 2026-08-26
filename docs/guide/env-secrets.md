# Env & Secrets

- `application-local.yml` gitignored，存真实 DB/Redis 凭证，勿拷入 `application.yml`（占位符）
- DBX MCP 凭证在 DBX 存储 `%APPDATA%\com.dbx.app\dbx.db`，用 `dbx_add_connection` 添加，不写入 `opencode.json`
- 部署 `.env` gitignored，模板 `.env.example`；`REDIS_DATABASE` 必须显式
- 日志文件 `*.log` gitignored
- 外部服务密钥（AI 供应商 API key、Qdrant API key 等）存 `sys_setting`/业务表，库内明文、管理接口脱敏不回显——刻意不加主密钥环境变量，控制部署配置数量
