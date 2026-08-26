# Env & Secrets

- `application-local.yml` gitignored，存真实 DB/Redis 凭证，勿拷入 `application.yml`（占位符）
- DBX MCP 凭证在 DBX 存储 `%APPDATA%\com.dbx.app\dbx.db`，用 `dbx_add_connection` 添加，不写入 `opencode.json`
- 部署 `.env` gitignored，模板 `.env.example`；`REDIS_DATABASE` 必须显式
- 日志文件 `*.log` gitignored
- `STELLAR_AES_KEY`：敏感配置（外部向量库 API key 等）AES-256-GCM 加密主密钥。推荐 `openssl rand -base64 32` 生成；也兼容任意口令串（内部 SHA-256 派生）。未配置时保存带 API key 的向量库配置会被拒绝（防明文落库）
