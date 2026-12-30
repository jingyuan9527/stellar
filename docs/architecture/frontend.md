# Frontend

> UI/编码规范详见 [`guide/frontend-standards.md`](../guide/frontend-standards.md)（Token、三态、表单校验、响应式双断点、复用抽象）。本页只记架构事实。

- Dev proxy：Vite `/api`、`/file`、`/memos/webhook`（dev 补齐 webhook 回调地址，生产走 nginx）→ `:8080`，axios `baseURL=/api`
- Messages：全局 `feedback.ts` + `FeedbackViewport.vue` 提供 `window.$message` 兼容入口；错误仍由 axios 拦截器处理，页面需提供错误占位与重试
- 主题：`store/theme.ts` 单一来源；`themeBridge.ts` 同步 CSS 变量，`tailwind.css` 以 `--ui-*` 语义 token 供 Tailwind 消费；默认主色可切换
- UI 层：Tailwind CSS + `components/ui` 本地组件，交互底层复用 Reka UI；页面不直接依赖 headless 库
- 全局错误兜底：`utils/clientError.ts` + `components/ErrorBoundary.vue` → `POST /system/client-error` 落 `sys_log`
- 路由即菜单：`src/router/index.ts` + `composables/useMenu.ts`，`meta.title/icon/order`；`generateMenus(isLogin, publicKeys, isAdmin)` 三层过滤——游客按 `requiresAuth:false` + `/public/menu-config`，登录非管理员再滤掉 `meta.requiresAdmin:true`；子项全带 `meta.group` 的节点渲染为分组菜单，不产生中间级菜单；守卫对应三态：游客命中 publicKeys 放行否则跳登录、非管理员访问 requiresAdmin 跳 `/home`（后端 `@AdminOnly` 兜底）；游客顶栏导航同样由 meta 驱动（`PublicHeader.vue`）
- 区块标题：使用页面语义标题和 `components/ui` 的明确层级，不依赖全局标题类
- Icons：`meta.icon` 字符串 → `utils/icons.ts` Lucide `iconMap`
- Mobile：768/1024 双断点（`useBreakpoint.ts`）；游客态移动端为汉堡 + Drawer
- 富文本：`v-html` 前必过 `utils/sanitize.ts` 白名单净化

## 页面模式

- JSON 格式化 `/tools/json`：纯前端，`fixedWorkbench` 固定单屏工作台（游客与登录布局均隐藏公共页脚、外层不滚动），输入与结果双栏 + `JsonNode.vue` 树，右侧为实时文档摘要和本次页面会话处理记录；移动端上下布局
- 封面工具 `/tools/cover`：`views/tools/cover/`（`CoverCanvas.vue` 预览画布 + `tabs/` 五个参数页 + `lib/` 模板/字号/阴影工具 + `store/cover.ts` 本地草稿持久化，导出走 `html-to-image` 的 `toPng`）。标题/副标题是「行 → 片段」两层结构（`CoverLine { id, segments }`、`CoverSegment { id, text, size, color }`）：外层数组顺序即从上到下的行序，行内片段顺序即从左往右；`size` 是相对基准字号的倍率（如 `1` / `1.9`），`color` 为预设色值或 CSS 渐变（渐变按 `background-clip: text` 铺在文字上）。基准字号由 `lib/fitText.ts` 的 `fitSegmentsToBox()` 按当前模板与比例二分求解，约束为每行不超宽、所有行总高不超块高；片段字号走 CSS 变量 `--base × --seg-size`。文案与排版在「模板」页编辑（`components/CoverLinesEditor.vue`），颜色为 16 个纯色 + 12 个渐变混色（`lib/textColors.ts`）。旧版单字符串草稿由 `lib/segments.ts` 的 `migrateCoverState()` 按换行拆成行，旧整段字号无法换算倍率，迁移后回到自适应基准（改动此处需同时验证预览与导出图）
- 周报 `/weekly`：`api/weekly.ts`，`views/weekly/index.vue`（登录用户单页四区：状态卡 weekKey/已记条数/下次自动生成/「立即生成本周周报」二次确认、速记输入（Ctrl+Enter 提交，≤2000 字）、本周记录时间线（日期分组、悬停显示删除）、历史周报列表（生成状态+定时/手动标签）→ Drawer 内 Markdown 详情（MarkdownIt html:false + `sanitizeHtml` 双保险）；aiNotify SSE `type=weekly` 事件驱动自动刷新，三态占位 + 768 断点单列）
- 收集箱 `/inbox`（admin）：`api/inbox.ts`，`views/inbox/index.vue`（灵感速记单页：页头展示待处理/全部计数，右上角「丢入内容」Dialog 内自动聚焦并支持 Ctrl+Enter，全局仍可用 `Alt+I` 快速丢入；状态过滤 tabs + stats 徽标（全部/整理中/待审核/失败/已推送）；分页卡片网格 4/3/2/1 列，默认每页 8 条且可选 8/16/32；卡片固定 200px 高，标题/目的/原文各最多 2 行，超长内容只截断不撑高网格，分页栏固定在列表底部；审核 Drawer 原始内容只读 + 本地表单编辑标题/目的/标签/整理正文（Markdown 预览走 `renderMarkdown`），重新整理/保存/推送 Memos（有变更先保存再推送）；整理中条目 3s 轮询自动刷新完成即停）+ 全局快速丢入 `components/QuickCaptureModal.vue`（挂 App.vue，任意页面 `Alt+I` 唤起，仅 admin 监听，丢入成功派发 `inbox:captured` 事件供收集箱页即时刷新）
- `/home` + `/about`：公开，读 `/public/profile`，头像上传走 `/file/upload`
- 游戏/海螺：公开，`api/game.ts` / `api/conch.ts`。`/game/conch` 使用 `fullScreen` 隐藏公共页脚，桌面端锁定浏览器单屏，移动端由页面自身内部滚动；视觉是“海风占卜机”，读数盘海螺为 CSS/SVG 线稿，不使用实物照片。提问返回的 `audioUrl` 统一为 `/game/conch/answer/{id}/audio`，与音频读取接口一致。`/game/conch-admin` 为紧凑管理台：顶部汇总 AI 匹配策略与回答库指标，预设回答采用表格/移动卡片列表并通过右侧抽屉新增编辑，提问历史独立页签并保留加载、空态与错误重试。
- 模型配置 `/ai/config`（菜单名「模型配置」）：供应商+模型两级，`api/ai.ts`
- AI 生成器历史表：统一使用本地语义 `Table` 外壳，内部横向滚动兜底；移动端切换为紧凑列表，保留查看和删除操作
- Memos 同步 `/memos`（admin，固定高度工作区）：`api/memos.ts`，`views/memos/index.vue`（桌面为三栏审阅台：左侧按全部/待写回/冲突/本地编辑/远端已删/已同步筛选并显示统计，中间紧凑列表支持搜索、全选、勾选批量 AI 打标签和固定底部分页，右侧直接阅读、复制、本地编辑、冲突处理与以远端为准；批量 AI 打标签提交后保留配置弹窗并切换为不可关闭的处理中状态，显示已选条数与加载指示，完成或失败后恢复；移动端将状态栏改为横向筛选、列表单独滚动、点击笔记打开详情抽屉。顶部保留同步状态、立即同步、同步记录/写回/重建 RAG 更多菜单与设置；默认每页 20 条，分页可选 10/20/50 条，后端 `syncState` 统一筛选，统计与列表同口径）
- 文案/图片/视频/TTS：`AiGeneratorLayout.vue` 公共骨架（左 360 sticky + 右历史 + Drawer，<1024 栈叠），历史 remote 分页 + 抽屉回看
- 文件管理 `/system/file`：分页+过滤+抽屉+批量删；来源列标注用途，删除被引用文件时弹窗展示引用明细可强制删除
- TTS：Edge+AI Tab，`constants/tts-voices.ts`，`api/tts.ts`
- 虚拟商品 `/shop`：`api/shop.ts`，商品浏览（游客卡片+下单弹窗需登录）/ 我的订单（卡密回看+复制+待支付订单可自助取消+已核销订单展示商品兑换内容）/ 卡密兑换（自助表单，成功后展示商品兑换内容）/ 商品管理（admin Tab 页：商品 CRUD 含兑换内容文本+图片上传、卡密文本导入+订单交付+核销登记）；内容展示组件 `views/shop/components/ProductContent.vue`（兑换成功页与订单页共用）
- 书签 `/bookmarks`：`api/bookmarks.ts`，管理页 `views/bookmarks/index.vue`（admin：整屏卡片墙，顶部紧凑工具栏含分类 chips、搜索、视图筛选、新增书签与更多操作；分类编辑/新建、批量新增、两种 HTML 导入、全局检测与刷新收进更多菜单；批量选择后展示操作条，移动端批量与单卡操作收更多菜单；卡片固定 164px、响应式网格内部滚动，底部分页固定；新增/编辑弹窗 URL 即时抓取预览；链接健康指示：判定收敛在 `utils/bookmarkHealth.ts` 的 `linkHealth()`（绿=正常/黄=检测中或未检测/红=失效，管理页与密藏页共用同一口径），页面用 Tailwind 语义色 `bg-success`/`bg-warning`/`bg-destructive` 展示圆点并配文字标签；健康度与「公开/私有/密藏」可见性标签分离，批量检测结果按 有效/失效/异常 三计数提示）+ 游客公开页 `views/bookmarks/public.vue`（`requiresAuth:false`，`fullScreen` 整屏卡片墙：紧凑页头含真实分类 chips、搜索与服务端排序；卡片固定 164px、网格内部滚动、底部分页固定；仅公开且有效书签；分类计数走 `GET /bookmarks/public/categories`）+ 密藏页 `views/bookmarks/secret.vue`（`requiresAuth:false`+`hidden`，`/bookmarks/secret/:token?` 独立全屏只读陈列页（token 可选，`password` 模式走固定入口无 token，合法性统一由后端按模式裁决）：五态状态机 loading/locked/unlocked/notfound/expired、sid 存 sessionStorage 关标签即失效、借阅期由后端 expireAt 下发、设口令时可在顶栏主动上锁；Raindrop 式大卡网格 = 16:9 域名哈希渐变封面 + 标题/简介/域名-健康度-时间元信息行（健康度复用 `linkHealth()`，圆点+文字标签，`title` 显示检测时间），顶栏搜索（`/` 聚焦、`Esc` 清空）+ 分类 chips + 纯前端排序（置顶优先/最新/最早/标题），加载态用骨架卡占位）。Favicon：三页均走 yandex CDN 主源，密藏页额外配置 Google s2（128px）作二级降级、再失败降级首字母色块，均 `<img onerror>` 驱动，零存储
