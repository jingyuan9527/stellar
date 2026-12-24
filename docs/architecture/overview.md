# Overview

> 定位与结构总览。细节见 `frontend.md / backend.md`。

## 定位

Stellar 是**个人知识/实验沉淀池**，非纯后台。游客免登录浏览 `/home` 落地页 + `/about` + 工具（受 IP 限流）；管理功能登录后可见。公开页与管理后台共用 `BasicLayout`，按登录态切换菜单/入口。

- `/home`：hero + 公开工具卡片 + 关于我入口，`/` 指向此处
- `/about`：简历式主页（Hero/富文本/技能/项目卡片/联系方式），后台 `system/profile` 编辑
- 公开菜单可配置：`sys_menu_visibility` + `GET /public/menu-config` 动态过滤
- `@PublicAccess` 放行游客接口，方法内 `StpUtil.isLogin()` 区分游客/登录
- 限流：Redis INCR + 当日过期，429，游客按 IP / 登录用户按 userId 双档配额，多实例共享；IP 取自可信代理白名单校验后的解析（防 XFF 伪造）
- 计费/统计：`sys_ai_usage`（account/ip + provider_id/model_type）+ `@RateLimit`，仪表盘展示环比
- 游戏/海螺/TTS/备忘等见 `backend.md`

## Repo Shape

```
stellar/
├─ frontend/  Vue3 + Vite + TS + Pinia + Tailwind CSS + Reka UI (pnpm)
├─ backend/   Spring Boot 3.5 Java21 Maven MyBatis-Plus PG + Sa-Token + Redis
├─ docs/      分层文档（本目录）
├─ work/      AI 中间态（gitignored，不提交）
├─ scripts/backup/  pg_dump 备份
├─ Dockerfile + entrypoint.sh + docker-compose.yml + nginx.conf
└─ README.md / RULES.md / AGENTS.md
```

- 后端包：`com.stellar.{ai,tts,game,system,memos,shop,weekly,dashboard,inbox}` + `infra` + 公共 `common/config/interceptor/aspect/protocol/port`
- Mappers 扫描：`com.stellar.{ai,tts,game,system,memos,shop,bookmark,scheduler,weekly,inbox}.mapper`
- 前后端独立进程，无根构建

## 导航结构（阶段12后）

- `AI创作 /ai` (3)：子路由绝对路径直接挂叶子（`/ai/chat|copy|image|video|tts` + `/ai/template|sessions|memory|knowledge|persona|rag-eval|config|vector`），无中间级路由；侧栏经叶子 `meta.group`（创作/管理）在 `useMenu.ts` 渲染为分组标题；`AI 配置` 页菜单名「模型配置」
- `实用工具 /tools` (5)：封面工具/JSON 格式化
- `游戏 /game` (6)：数学游戏/神奇海螺/海螺管理
- `虚拟商品 /shop` (8)：商品浏览（游客）/ 我的订单（卡密回看）/ 卡密兑换 / 商品订单兑换管理（admin）
- `书签 /bookmarks` (9)：书签管理（admin，站主收藏池）/ 公开书签（游客只读浏览）
- `Memos /memos` (7)：菜单名 Memos（管理功能页）：备份 + AI 打标签 + 写回 + 本地编辑/冲突裁决
- `收集箱 /inbox` (7.5)：随手丢入（GitHub 地址/网址/一段话，任意页面 Alt+I 快速丢入）→ AI 整理 → 审核推送 Memos（admin）
- `周报 /weekly` (4)：工作速记（登录用户）+ 本周时间线 + 每周五定时 LLM 总结周报（站内/邮件投递，spec 07；模型/提示词模板在系统设置页「周报生成」卡配置，自动生成启停唯一开关在定时任务中心）
- `系统管理 /system` (99)：账号安全/日志/游客访问配置/个人主页/文件管理/系统监控

历史归档：[`archive/STAGES.md`](../archive/STAGES.md)，行为变更同步 `docs/`（铁律 8）。
