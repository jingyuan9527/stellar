# Backend

## Auth

Sa-Token `Authorization: Bearer`，`AuthInterceptor` 默认全拦仅 `@PublicAccess` 放行，未登录 401。`excludePathPatterns`：`/auth/login /error /actuator/health`。登录爆破：`stellar:login-attempt:{ip}` + `stellar:login-fail:{username}`。首登强制改密：`must_change_password` + 会话 `mustChangePassword` 硬阻断，仅放行改密/用户信息/登出。会话 7 天绝对有效期。

自助注册：`POST /auth/register`（`@PublicAccess` + 单日 IP 限流 10），开关 `sys_setting system.register.enabled`（默认开，热生效）；用户名唯一按含逻辑删除行口径查（username 有 UNIQUE 约束软删不释放），邮箱在用账号内唯一；`sys_user.email` 注册必填/老账号经 `POST /user/email` 补绑。找回密码：`POST /auth/forgot-password/code|reset`（`@PublicAccess`+限流），验证码 6 位 Redis 10 分钟有效、发码冷却 60s、验证失败 5 次作废；邮件走 `infra.EmailGateway` 缝（`SmtpEmailSender` 实现，未启用直接拒绝不静默丢码），重置成功踢全部会话并清失败锁定。

用户管理：`POST /user/create`（密码留空用 `system.user.init-password` 并强制首登改密，可指定角色）、`PUT /user/{id}/status/{status}`（禁用踢会话）、`PUT /user/{id}/role/{role}`（admin/user 互转，降级踢会话）、`POST /user/{id}/reset-password`（重置为初始口令+强制改密，明文一次性返回）、`DELETE /user/{id}`（逻辑删）——均 `@AdminOnly`；不能操作自己，最后一个可用管理员禁删禁停禁降级（防管理入口自锁）。前端 `/system/users` 管理页 + 登录页注册/忘记密码入口 + `/register`、`/forgot-password` 公开页。

权限模型（两级）：游客 → 登录用户 → 管理员。管理员唯一来源 `sys_user.role='admin'`，`@AdminOnly` 切面按此判定（403），`/user/info` 返回 role、前端 `authStore.isAdmin` 驱动菜单过滤与路由守卫 `meta.requiresAdmin`。管理类接口统一 `@AdminOnly`：日志/系统设置/监控/菜单可见性/个人主页(含项目)/文件管理(page+删除)/海螺预设/备忘同步全量/RAG评估/AI供应商与模型写操作/AI会话管理与跨用户长期记忆/向量库/商城后台/用户管理。存量迁移：schema.sql 幂等加 `role` 列并按旧 `sys_setting shop.admin.users` 名单一次性回填（仅 NULL 行）。

## Redis

Lettuce + `sa-token-redis-jackson` + Spring Cache。`RedisConfig`：`RedisTemplate` JSON + `RedisCacheManager` 前缀 `stellar:`，关 `defaultTyping`（防 gadget），旧格式存量条目已随 TTL 自然过期（一次性启动清理类已移除）。pub/sub：`stellar:ai:notify` / `stellar:cache:invalidate` 用类级 `Jackson2JsonRedisSerializer`。`CacheConstants` 统一前缀；`@Cacheable` 返回 `List` 需 `collect(Collectors.toList())`。落点：`dict / menu-visibility / profile-project / ai-model / ai-provider / setting`。

## 常规

- 密码 BCrypt；响应 `Result<T>` + `GlobalExceptionHandler` + MDC `traceId`
- MyBatis-Plus：`sys_user.deleted` 逻辑删除，`BlockAttackInnerInterceptor` 防全表
- 操作日志：`@Log` + `LogAspect` `@Async("logTaskExecutor")` 异步落 `sys_log`，脱敏 `password/oldPassword/newPassword/confirmPassword/token/apiKey/secretKey`
- 外部调用：`ExternalCallLogger`（infra，只做上下文捕获/截断）+ `CallLogSink` 缝，system 侧 `SysLogCallLogSink` 落 `sys_log` module=外部调用
- 运行日志：`logback-spring.xml`，`stellar.log` 归档，`LOG_LEVEL` 控制，MDC traceId

## AI / 文件 / 限流 / 其他

- AI 多供应商多模型：`sys_ai_provider/model` + 字典 `model_type`，全局开关 `sys_setting`，`AiProviderService/AiModelService` + `AiResolvedConfig`，SSE `SseEmitter` 代理，`ai_task` 统一历史，内置模板 3 套
- LLM 编排层：传输走 langchain4j（`dev.langchain4j`，接入收敛在 `ai/langchain4j/`）——`LlmModelFactory` 把 DB 驱动 `AiResolvedConfig` 动态构建并缓存模型实例（聊天/流式/嵌入模型，业务方唯一入口，特性模块不直用 langchain4j API）；OpenAI 形状消息/工具与 langchain4j 类型互转在 `AiToolMapper`，工具/Agent 循环仍以 OpenAI 形状过桥。`AiChatService` 只做编排（三条流式管线共用流式回调模板 + `StreamFlow` 钩子注入变体动作，客户端断开后停转发并跳过计费/落库、不再主动中断上游流），SSE 写通道在 `SseEmitterChannel`，token 计费/历史落库在 `AiUsageRecorder`；非流式 agent 循环在 `AiAgentLoopService`（工具定义与执行由调用方注入，上限 5 轮），首个工具 `ai.tool.WebPageFetchTool`（fetch_url，jsoup 抓正文，SafeUrlValidator 防 SSRF，关闭自动跳转、重定向手动跟随且每跳重新校验 + 建连前二次解析复检缓解 DNS rebinding（上限 5 跳），超时 10s/正文 2MB/回传截断 4000 字符）；保留旁路（langchain4j 不覆盖的供应商私有协议走 `AiUpstreamHttp`）：视频 `/v1/videos` 轮询、MiMo chat-audio TTS、图片生成（供应商自定义 size/ratio 参数与 5xx/4xx 友好文案）
- 出站 HTTP 规范：客户端统一 `infra.SharedHttpClient.CLIENT`（10s 连接超时 + NEVER 重定向，禁再 new HttpClient/OpenAPI 客户端自带实例）；**例外**：langchain4j 模型使用其自带 JDK HttpClient（`langchain4j-http-client-jdk`，全局唯一，目标 URL 来自 DB 配置且经 `SafeUrlValidator` 前置校验）；ai/tts 上游 JSON 调用与生成物下载走 `infra.AiUpstreamHttp`（postJson/get/downloadFile，后者内含 SafeUrlValidator 校验与限量），状态码裁决与错误文案留调用方
- URL 安全：`SafeUrlValidator` 限公开 http/https、禁本机/私网地址（公网直连 IP 字面量放行为有意设计），禁重定向，限长读取（图 20MB/视频 200MB）
- 计费：`sys_ai_usage`，`stream_options.include_usage` 精确否则估算，仪表盘聚合
- 任务通知：`SseEmitterManager` + `AiNotify` Redis pub/sub，30s 心跳，前端 `store/aiNotify` 重连
- RAG：检索骨架 `rag/RagIndexCache<K,T>`（稠密+BM25 双缓存同源同序、单飞加载、一键失效）供知识库 `KbSearchService` 与备忘 `MemosRagService` 共用；余弦 top-k 统一 `VectorOps.topKCosine`（维度防御：跳过不匹配向量并告警）；检索/融合经 langchain4j SPI——`rag/RagContentAdapter` 做 `RagHit`↔`Content` 互转并产出 `ContentRetriever`（KB/备忘 × 稠密/BM25 每源一实例），`rag/RRFContentAggregator` 实现 RRF 融合+阈值过滤；管线编排 `RagSearchService` 保留（改写→多源检索→融合→跨轮重排→判定 loop、相关性闸门与对外 `RetrievalResult/RagHit` 契约不变）；知识库写读分离（`AiKnowledgeService` 只管 CRUD 与文档编排）；缓存失效 Caffeine + `CacheInvalidation` 广播
- 外部向量库（可选）：全局配置存 `sys_setting rag_vector_*`，页面 `/ai/vector` 切换内存余弦（默认）/外部 Qdrant，配置接口全部 `@AdminOnly`。缝在 `ai/service/vector/`：端口 `ExternalVectorStore` + REST 实现 `QdrantVectorStore`（走 SharedHttpClient，不引 SDK；点 ID=业务键确定性 UUID，collection 按维度隔离 `stellar_{source}_{dim}`；host 强校验主机名字符集防 URL 注入 SSRF，私网地址放行系自托管有意设计），网关 `RagVectorGateway` 收口读降级（失败返回 null→回退内存余弦）与写静默双写（PG embedding 列为主、外部库 best-effort，rebuild 兜底灌数据）；BM25 通道恒在内存不受影响；API key 与 AI 供应商同口径存 `sys_setting`（库内明文、接口只写不读，零新增部署配置）
- 文件：`sys_file` BYTEA，`POST /file/upload` 白名单（`isPublic` 参数标记游客可见，`source` 标注来源 profile-avatar/conch-audio/shop-content/ai-* ）；`GET /file/{id}` 免登录但仅 `is_public=1` 游客可读，私有文件仅上传者本人可读（防 IDOR 枚举下载），存量头像/海螺预设音频由 schema.sql 幂等回填；删除走引用校验：`FileReferenceProvider` SPI（system 头像 / game 海螺 / ai 任务产物 / shop 商品图各自上报），被引用时 `DELETE /file/{id}` 返回 `deleted=false`+引用明细阻断，前端二次确认后带 `force=true` 强删
- 限流：`@RateLimit(daily, loginDaily)` + `RateLimitInterceptor` + Redis Lua 原子化；游客按 IP、登录用户按 userId 双档计数。未显式指定时阈值热读 `sys_setting`（后台「系统设置」页可配，默认 50/200）。
- IP 解析：`WebUtils.getClientIp` 唯一实现，仅当 remoteAddr 命中可信代理白名单（`stellar.security.trusted-proxies`，精确 IP 或 IPv4 CIDR）才采信 XFF/X-Real-IP，防伪造头绕过限流
- CORS：`stellar.cors.allowed-origins` 显式域名白名单（逗号分隔，凭据型跨域禁止通配，启动时校验）
- 游戏/海螺/健康/备忘/Memos/Webhook/监控/TTS：见源码分包 `com.stellar.{ai,tts,game,system,memos,monitor,infra,dashboard}`，`ai_task` 统一历史，`WebUtils.getClientIp` 唯一 IP 解析
- 虚拟商品 `com.stellar.shop`：下单→支付→交付→核销全流程学习模块。四表 `shop_product/shop_card_key/shop_order/shop_consume`，`shop_card_key.card_no` 全局唯一（核销以卡号为对外标识，防跨商品重卡捡错行）。下单（登录+表单邮箱）建待支付订单，admin `POST /shop/order/{id}/mark-paid` 模拟支付网关 = 交付触发点：事务内 `FOR UPDATE` 原子取一条未售卡密绑定订单置已交付（下单不预扣库存，交付才扣，防两个订单撞卡）；前台 `POST /shop/consume/mine` 自助兑换或 admin `POST /shop/consume/admin` 兜底登记核销 → 卡密置已核销+订单置已核销（Q10 状态机：0待支付→1已交付→2已核销；0→3已取消，买家可 `POST /shop/order/{id}/cancel-mine` 自助取消自己的待支付订单）。商品下架语义=只拦新订单，存量待支付订单仍可正常 mark-paid 履约；商品删除校验：存在非已取消订单或已有售出卡密即禁删。兑换接口 `POST /shop/consume/mine` 挂 `@RateLimit(daily = 20)` 防猜卡密爆破。邮件：`EmailSender` 缝 + `SmtpEmailSender` 唯一实现（开关关=日志兜底，开且发件人非空=真发，From 必须等于 SMTP 授权账号），SMTP 页面可配存 `sys_setting shop.mail.*` 热加载（管理员已改由 `sys_user.role` 承担，邮件配置页不再维护名单）；两封=下单确认+交付含卡密（支持已交付订单补发）。权限：`@AdminOnly` 切面按 `sys_user.role='admin'` 判定。游客浏览商品 `GET /shop/product/on-shelf` 受 IP 限流。商品可配兑换内容 `content_text/content_image`（文本如链接 / 图片 URL），仅核销后下发：游客上架列表脱敏不返回，兑换单据 VO 与订单 VO 均在核销成功/已核销状态才附内容。
- 模块依赖方向（单向，禁环）：`infra` 不依赖任何特性模块；特性模块间经 service/端口缝访问（如 `ai→tts` 走 `tts.port`、RAG 外部检索走 `ExternalRetriever` 缝），不直连他模块 Mapper；`dashboard` 为聚合包可依赖各特性模块；跨模块文件落库走 `FileService.create/deleteById`
- Memos：验签在 infra `HmacWebhookVerifier` + `MemosWebhookGuard`（去重），同步互斥 `RedisMutex`，状态记录 `MemosSyncLogStore`，标签文本处理 `MemosTagCodec`；AI 打标签经 `AiAgentLoopService` + `WebPageFetchTool`（fetch_url）支持链接笔记先抓网页再打标，模型不支持 tools 自动降级纯文本。冲突裁决：本地可编辑正文（`local_edited=1` 待同步，`PUT /memos/note/{id}/content`）；拉取合并时若远端也有更新 → 置 `conflict=1` 跳过自动覆盖（定时/webhook 同样跳过），用户经 `GET /memos/conflicts` + `POST /memos/conflict/resolve` 逐条/批量选「以本地为准」（正文+缺失标签写回覆盖远端）或「以远端为准」（GetMemo 拉取最新覆盖本地）后恢复同步；列表行对有分歧的笔记（待写回/本地编辑/冲突）另提供单条 `POST /memos/note/{id}/apply-remote` 以远端为准（丢弃全部本地标签与未同步编辑）
- 书签 `com.stellar.bookmark`：站主（管理员）个人收藏池，无 owner 维度。两表 `bookmark_category`（自定义分类，sort_order 拖拽排序）+ `bookmark`（url/title/summary/note/category_id/is_public/is_valid/is_pinned）。管理接口全部 `@AdminOnly`+`@Log`；游客公开页 `GET /bookmarks/public` `@PublicAccess`+`@RateLimit(daily=120)` 仅返回公开且有效书签（脱敏不含 note）。URL 业务层规范化（无 scheme 补 https://）+ 查重（已存在抛异常），无 DB 唯一约束。新增抓取标题（jsoup+SafeUrlValidator 防 SSRF）后落库，AI 简介经 `BookmarkAiService`（独立 bean 保证 `@Async("aiTaskExecutor")` 生效，复用 `AiAgentLoopService`+`WebPageFetchTool`，走 `sys_ai_usage` 计费）异步生成，失败仅 summary 空可手动刷新；新增时 `skip_ai_summary=true` 跳过 AI 简介（标题照抓、健康检测仍执行）。链接失效检测为纯 HTTP（`SharedHttpClient` HEAD→GET 降级，2xx/3xx 正常，其余/超时/DNS 失效），不耗 AI。批量刷新简介/检测链接/全局一键均为串行同步 + `BookmarkJobResultVO` 汇总，前端长超时。删分类书签自动归入未分类（category_id=null）。**批量新增 `POST /bookmarks/batch`**：一行一 URL（空行/`#` 注释行跳过、批内重复合并，上限 50），无效/已收藏行记入失败明细 `BookmarkBatchCreateResultVO{inserted,failed[]}` 好行照存；标题抓取+健康检测+AI 简介全部挪入 `BookmarkAiService.postCreateBatchAsync`（单线程串行，避免并发外部请求打满 `aiTaskExecutor`）异步后置，落库即返回。**AI 智能分类 `BookmarkAiClassifyService`**：`POST /bookmarks/ai/classify/suggest`（每日限流 50，单次 ≤50 书签）取选中书签组上下文（id/title/url/summary/当前分类名，note 不给 + 现有分类名清单）→ 单次 `chatCompletionWithTools` 用 function-calling 约束 `submit_bookmark_plan` tool 产出动作方案（create/assign/rename/merge/delete，护栏：动作 ≤20、新建分类 ≤10）→ 前端只读差异树确认；`POST /bookmarks/ai/classify/apply` 对 DB 现状重新校验（create 撞既有名自动转复用、虚拟组名/未知 id 动作标记 invalid 跳过、冲突动作拒绝）后单事务执行，全成或全失。AI suggest 不入库，apply 才落库。

DBX：`opencode.json` `dbx` MCP，改后重启 opencode 生效。
