# Backend Review 2025-08（三轮审查与修复归档）

> 状态：已完成归档 ｜ 日期：2025-08-21 ~ 08-23 ｜ 关联代码：`backend/src/main/java/com/stellar/**`
> 三轮静态审查 + 精读的累计发现与处置结论。过程流水账见本地 work/（gitignored，不提交）。

## 背景

对后端做三轮递进审查：第一轮全量安全扫描（P0-P3 分级），第二轮验证 P0/P1 修复未回退并复核误报，第三轮确认收敛质量并发现新引入风险（fetch_url 工具）。共产出 30+ 项，全部处置完毕。

## 决策（按主题归纳）

### 安全（P0/P1，全部真修）
- **CORS**：`SaTokenConfig` 显式域名白名单，拒通配符（凭据型跨域），启动时校验。
- **文件 IDOR**：`GET /file/{id}` 免登录但仅 `is_public=1` 游客可读，私有文件仅上传者可读。
- **限流主体**：登录用户按 userId、游客按 IP 双档；IP 解析唯一实现 `WebUtils.getClientIp`，仅可信代理白名单命中才采信 XFF。
- **日志脱敏**：新增 `newPassword/confirmPassword` 进 LogAspect 脱敏清单。
- **SSRF 重定向绕过**（fetch_url 引入）：关闭 Jsoup 自动跳转，重定向手动跟随且每跳目标重新过 `SafeUrlValidator`（上限 5 跳）；回传 LLM 的异常消息经 `maskIps` 屏蔽 IPv4 防内网拓扑外泄。
- **DNS rebinding TOCTOU**：每跳建连前立即二次解析复检（轻量缓解落地）；彻底修需钉住 IP 直连（SNI/TLS 复杂度），评估后不做。`SafeUrlValidator` 放行公网直连 IP 字面量为有意设计。

### 架构（P2/P3）
- **A8 上帝类**：`AiKnowledgeService` 496→241 行读写分离——检索拆 `KbSearchService`（读路径 + 缓存失效广播），分块算法拆纯函数 `TextChunker`。
- **A11 双 RAG 索引**：知识库与备忘两份复制收敛为共用骨架 `rag/RagIndexCache<K,T>`（稠密+BM25 同源同序、单飞加载、一键失效）；重复的"维度防御余弦 top-k"收编 `VectorOps.topKCosine`。
- **A9 裸 JdbcTemplate**：三 Service 全部 SQL 下沉 Mapper 层（`updateEmbedding` / `clearEmbeddingByKbId` 等），消除同表双持久化路径；复核确认相关表无 deleted 列，无历史正确性 bug。
- **A14 统一 HttpClient**：8 处独立实例收敛为 `infra.SharedHttpClient.CLIENT`（10s 连接超时 + NEVER 重定向单点收口）。
- **A27 封装粒度**：ai/tts 上游 HTTP 内联样板收口 `infra.AiUpstreamHttp`（postJson/get/downloadFile）；状态码裁决与错误文案留调用方（各上游有定制转译）。落 infra 包避免 tts→ai 模块环（ArchUnit 抓出后迁移）。
- **A17/A18 配置强类型化**：`RagProperties` 收编 15 处 `@Value`。
- **A28 架构守卫**：引入 ArchUnit——infra 禁依赖特性模块、mapper 归属规则、顶层切片无环；配套解开 `WebUtils` 迁 infra、Dashboard 直插 Mapper 穿透。
- **A26 审计**：MonitorController 补 `@Log`；Public/SSE 高频/客户端错误上报三处豁免（合理）。
- **C7 参数校验 / C8 异常纪律**：复核大半不适用或已规范；实修流式构建失败路径补堆栈日志与 `safeOnComplete` 对齐。

### 复核为不适用（记录理由防止重查）
- A10 多表事务：不存在需原子的多表写单元；同步日志必须失败也落库，事务包裹远程调用属反模式。
- C7 大半 controller 无 `@RequestBody` DTO 入参，`@Valid` 不适用。
- fetch_url UA（`StellarBot; +https://booksy.cf`）：booksy.cf 为真实根域名，标准 bot UA 写法，无需改。

## 影响

- 行为语义不变的前提下消除了 SSRF 跳转绕过、IDOR、限流绕过等硬伤；出站 HTTP 与 RAG 索引获得单点收口，第三个知识源接入即复用骨架。
- ArchUnit 使模块依赖方向成为受测约束，回归即红。
- 测试基线 752/752；长期约束已沉淀至 [architecture/backend.md](../architecture/backend.md)（出站 HTTP 规范、URL 安全、模块依赖方向）。
