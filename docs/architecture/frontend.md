# Frontend

> UI/编码规范详见 [`guide/frontend-standards.md`](../guide/frontend-standards.md)（Token、三态、表单校验、响应式双断点、复用抽象）。本页只记架构事实。

- Dev proxy：Vite `/api`、`/file`、`/memos/webhook`（dev 补齐 webhook 回调地址，生产走 nginx）→ `:8080`，axios `baseURL=/api`
- Messages：组件外 `window.$message/$dialog`（`utils/discrete.ts`），组件内 `useMessage()`；错误统一 axios 拦截器处理（页面仍需 StateError 三态占位）
- 主题：`store/theme.ts` 单一来源；NaiveUI 覆盖统一 `utils/themeOverrides.ts`（App.vue 与 discrete 共用）；默认主色 `#3b82f6`（蓝紫，Bento 基调，可切换）
- 全局视觉基调：Bento Grid（见 `guide/frontend-standards.md` §0 与 `frontend/DESIGN_SYSTEM.md` §9）；Bento 全翻译进 token（`tokens.css` 中 `--c-grad-*`、`--sh-hover`、`--r-xl/2xl`）与 `styles/global.css` 工具类（`.bento-grid/.bento-card/.bento-card-grad/.bento-icon`）
- 全局错误兜底：`utils/clientError.ts` + `components/ErrorBoundary.vue` → `POST /system/client-error` 落 `sys_log`
- 路由即菜单：`src/router/index.ts` + `composables/useMenu.ts`，`meta.title/icon/order`；`generateMenus(isLogin, publicKeys, isAdmin)` 三层过滤——游客按 `requiresAuth:false` + `/public/menu-config`，登录非管理员再滤掉 `meta.requiresAdmin:true`；子项全带 `meta.group` 的节点渲染为 NaiveUI 分组标题（type:'group'），不产生中间级菜单；守卫对应三态：游客命中 publicKeys 放行否则跳登录、非管理员访问 requiresAdmin 跳 `/home`（后端 `@AdminOnly` 兜底）；游客顶栏导航同样由 meta 驱动（`PublicHeader.vue`）
- 区块标题：页面内小节统一 `.section-title`（`styles/global.css`，品牌方块标记 + 粗标题），大区块/公开页用 `PageHeader.vue`（同语言放大版）
- Icons：`meta.icon` 字符串 → `utils/icons.ts` `@vicons/ionicons5`
- Mobile：768/1024 双断点（`useBreakpoint.ts`）；游客态移动端为汉堡 + Drawer
- 富文本：`v-html` 前必过 `utils/sanitize.ts` 白名单净化

## 页面模式

- JSON 格式化 `/tools/json`：纯前端，双栏 + `JsonNode.vue` 树，移动端上下布局
- 封面工具 `/tools/cover`：`views/tools/cover/`（`CoverCanvas.vue` 预览画布 + `tabs/` 五个参数页 + `lib/` 模板/字号/阴影工具 + `store/cover.ts` 本地草稿持久化，导出走 `html-to-image` 的 `toPng`）。标题/副标题为多行输入（`type="textarea"`）：文本样式声明 `white-space: pre-line` 保留用户回车、其余空白按普通文本折叠；`lib/multiline.ts` 的 `normalizeCoverText()` 统一 CRLF→LF 并去掉尾随空行，预览渲染与 `fitTextToBox` 字号测量共用同一份结果，保证换行在自适应字号与导出的 PNG 中位置一致（改动此处需同时验证预览与导出图）
- 周报 `/weekly`：`api/weekly.ts`，`views/weekly/index.vue`（登录用户单页四区：状态卡 weekKey/已记条数/下次自动生成/「立即生成本周周报」二次确认、速记输入（Ctrl+Enter 提交，≤2000 字）、本周记录时间线（日期分组、悬停显示删除）、历史周报列表（生成状态+定时/手动标签）→ Drawer 内 Markdown 详情（MarkdownIt html:false + `sanitizeHtml` 双保险）；aiNotify SSE `type=weekly` 事件驱动自动刷新，三态占位 + 768 断点单列）
- 收集箱 `/inbox`（admin）：`api/inbox.ts`，`views/inbox/index.vue`（灵感速记单页：顶部丢入卡进入即自动聚焦输入框、Ctrl+Enter 丢入；状态过滤 pill tabs + stats 徽标（全部/整理中/待审核/失败/已推送）；响应式卡片网格 3/2/1 列展示状态/意图/原文摘要/标签；审核 Drawer 原始内容只读 + NForm 编辑标题/目的/标签/整理正文（Markdown 预览走 `renderMarkdown`），重新整理/保存/推送 Memos（有变更先保存再推送）；整理中条目 3s 轮询自动刷新完成即停）+ 全局快速丢入 `components/QuickCaptureModal.vue`（挂 App.vue，任意页面 `Alt+I` 唤起，仅 admin 监听，丢入成功派发 `inbox:captured` 事件供收集箱页即时刷新）
- `/home` + `/about`：公开，读 `/public/profile`，头像 `NUpload` + `/file/upload`
- 游戏/海螺：公开，`api/game.ts` / `api/conch.ts`
- 模型配置 `/ai/config`（菜单名「模型配置」）：供应商+模型两级，`api/ai.ts`
- AI 生成器历史表：列宽总和收敛 ≤700（去「返回时间」列，留请求时间/提示词/结果/耗时/操作），`scroll-x=700` 兜底移动端，桌面无横向截断
- 文案/图片/视频/TTS：`AiGeneratorLayout.vue` 公共骨架（左 360 sticky + 右历史 + Drawer，<1024 栈叠），历史 remote 分页 + 抽屉回看
- 文件管理 `/system/file`：分页+过滤+抽屉+批量删；来源列标注用途，删除被引用文件时弹窗展示引用明细可强制删除
- TTS：Edge+AI Tab，`constants/tts-voices.ts`，`api/tts.ts`
- 虚拟商品 `/shop`：`api/shop.ts`，商品浏览（游客卡片+下单弹窗需登录）/ 我的订单（卡密回看+复制+待支付订单可自助取消+已核销订单展示商品兑换内容）/ 卡密兑换（自助表单，成功后展示商品兑换内容）/ 商品管理（admin Tab 页：商品 CRUD 含兑换内容文本+图片上传、卡密文本导入+订单交付+核销登记），NaiveUI auto-import；内容展示组件 `views/shop/components/ProductContent.vue`（兑换成功页与订单页共用）
- 书签 `/bookmarks`：`api/bookmarks.ts`，管理页 `views/bookmarks/index.vue`（admin：顶栏搜索+视图筛选+批量操作条+全局 AI 检测/刷新、左分类侧栏含虚拟分组与自定义分类计数角标、响应式卡片网格 4/3/2/1 列、新增/编辑弹窗 URL 即时抓取预览、移动端分类收右抽屉+批量收更多菜单；链接健康指示：判定与配色收敛在 `utils/bookmarkHealth.ts` 的 `linkHealth()`（绿=正常/黄=检测中或未检测/红=失效，管理页与密藏页共用同一口径），样式为全局工具类 `.health-dot`/`.health-text` + `.is-ok|is-pending|is-bad`（见 `styles/global.css`）；管理页卡片头部放圆点（tooltip 说明）、`card-foot` 放文字标签+上次检测时间，健康度与「公开/私有/密藏」可见性标签分离，批量检测结果按 有效/失效/异常 三计数提示）+ 游客公开页 `views/bookmarks/public.vue`（`requiresAuth:false`，只读卡片+搜索，仅公开且有效书签）+ 密藏页 `views/bookmarks/secret.vue`（`requiresAuth:false`+`hidden`，`/bookmarks/secret/:token?` 独立全屏只读陈列页（token 可选，`password` 模式走固定入口无 token，合法性统一由后端按模式裁决）：五态状态机 loading/locked/unlocked/notfound/expired、sid 存 sessionStorage 关标签即失效、借阅期由后端 expireAt 下发、设口令时可在顶栏主动上锁；Raindrop 式大卡网格 = 16:9 域名哈希渐变封面 + 标题/简介/域名-健康度-时间元信息行（健康度复用 `linkHealth()`，圆点+文字标签，`title` 显示检测时间），顶栏搜索（`/` 聚焦、`Esc` 清空）+ 分类 chips + 纯前端排序（置顶优先/最新/最早/标题），加载态用骨架卡占位）。Favicon：三页均走 yandex CDN 主源，密藏页额外配置 Google s2（128px）作二级降级、再失败降级首字母色块，均 `<img onerror>` 驱动，零存储
