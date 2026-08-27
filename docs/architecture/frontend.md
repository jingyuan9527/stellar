# Frontend

> UI/编码规范详见 [`guide/frontend-standards.md`](../guide/frontend-standards.md)（Token、三态、表单校验、响应式双断点、复用抽象）。本页只记架构事实。

- Dev proxy：Vite `/api` → `:8080`，axios `baseURL=/api`
- Messages：组件外 `window.$message/$dialog`（`utils/discrete.ts`），组件内 `useMessage()`；错误统一 axios 拦截器处理（页面仍需 StateError 三态占位）
- 主题：`store/theme.ts` 单一来源；NaiveUI 覆盖统一 `utils/themeOverrides.ts`（App.vue 与 discrete 共用）；默认主色 `#6366f1`
- 全局错误兜底：`utils/clientError.ts` + `components/ErrorBoundary.vue` → `POST /system/client-error` 落 `sys_log`
- 路由即菜单：`src/router/index.ts` + `composables/useMenu.ts`，`meta.title/icon/order`；`generateMenus(isLogin, publicKeys, isAdmin)` 三层过滤——游客按 `requiresAuth:false` + `/public/menu-config`，登录非管理员再滤掉 `meta.requiresAdmin:true`；守卫对应三态：游客命中 publicKeys 放行否则跳登录、非管理员访问 requiresAdmin 跳 `/home`（后端 `@AdminOnly` 兜底）；游客顶栏导航同样由 meta 驱动（`PublicHeader.vue`）
- Icons：`meta.icon` 字符串 → `utils/icons.ts` `@vicons/ionicons5`
- Mobile：768/1024 双断点（`useBreakpoint.ts`）；游客态移动端为汉堡 + Drawer
- 富文本：`v-html` 前必过 `utils/sanitize.ts` 白名单净化

## 页面模式

- JSON 格式化 `/tools/json`：纯前端，双栏 + `JsonNode.vue` 树，移动端上下布局
- `/home` + `/about`：公开，读 `/public/profile`，头像 `NUpload` + `/file/upload`
- 游戏/海螺：公开，`api/game.ts` / `api/conch.ts`
- AI 配置 `/ai/config`：供应商+模型两级，`api/ai.ts`
- 文案/图片/视频/TTS：`AiGeneratorLayout.vue` 公共骨架（左 360 sticky + 右历史 + Drawer，<1024 栈叠），历史 remote 分页 + 抽屉回看
- 文件管理 `/system/file`：分页+过滤+抽屉+批量删；来源列标注用途，删除被引用文件时弹窗展示引用明细可强制删除
- TTS：Edge+AI Tab，`constants/tts-voices.ts`，`api/tts.ts`
- 虚拟商品 `/shop`：`api/shop.ts`，商品浏览（游客卡片+下单弹窗需登录）/ 我的订单（卡密回看+复制+待支付订单可自助取消+已核销订单展示商品兑换内容）/ 卡密兑换（自助表单，成功后展示商品兑换内容）/ 商品管理（admin Tab 页：商品 CRUD 含兑换内容文本+图片上传、卡密文本导入+订单交付+核销登记），NaiveUI auto-import；内容展示组件 `views/shop/components/ProductContent.vue`（兑换成功页与订单页共用）
- 书签 `/bookmarks`：`api/bookmarks.ts`，管理页 `views/bookmarks/index.vue`（admin：顶栏搜索+视图筛选+批量操作条+全局 AI 检测/刷新、左分类侧栏含虚拟分组与自定义分类计数角标、响应式卡片网格 4/3/2/1 列、新增/编辑弹窗 URL 即时抓取预览、移动端分类收右抽屉+批量收更多菜单）+ 游客公开页 `views/bookmarks/public.vue`（`requiresAuth:false`，只读卡片+搜索，仅公开且有效书签）。Favicon 用 Google s2 CDN `<img>`，onerror 降级首字母占位，零存储
