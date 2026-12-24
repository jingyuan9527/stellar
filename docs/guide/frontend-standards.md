# 前端开发规范（Frontend Standards）

> 适用范围：`frontend/`（Vue 3 + Vite + TS + Pinia + Tailwind CSS + Reka UI）。
> 冲突时以 [`RULES.md`](../../RULES.md) 为准。违反本规范的 PR 视为不合格 PR。

## 一、技术与组件边界

- 业务栈保留 Vue 3、Vite、TypeScript、Pinia、Vue Router。
- 基础交互使用 `src/components/ui` 下的本地组件；其底层可复用 Reka UI，页面不直接依赖第三方 headless 库。
- 视觉以 Tailwind 工具类为主，跨页面复用的外观收进 `components/ui` 的变体，不在业务页反复写 `@apply` 或全局选择器。
- 不使用 Naive UI、UnoCSS 或重建一套并行组件体系；旧技术相关样式和配置不得回流。
- 复杂展示（ECharts、Markdown、`html-to-image`）沿用现有库和业务封装，UI 迁移不改变其行为。

## 二、Token 与主题

- 语义色以 `src/styles/tailwind.css` 的 `--ui-*` 为准，默认使用 `bg-background`、`text-foreground`、`text-muted-foreground`、`border-border`、`bg-card`、`text-primary` 等语义类，不写裸色值。
- 主题状态唯一来源是 `store/theme.ts`；明暗通过根节点 `data-theme` 切换，主色通过 `themeBridge.ts` 写入 CSS 变量。页面不得自行读写主题状态。
- 字号、间距和布局优先使用 Tailwind 的默认尺度；圆角、阴影和动效时长使用现有 UI token。不要为某页再造一套 token。
- 页面必须有移动端、暗色、键盘焦点和 `prefers-reduced-motion` 降级。

## 三、页面原型

视觉必须服从页面任务，不要求全站使用同一种装饰：

- 表达型：首页、关于、游戏、404、封面舞台。可以有一个明确的视觉焦点，但不要堆叠背景、渐变、光斑和多套动画。
- 工作台：AI 对话、创作、音频、仪表盘、JSON、周报、收集箱。信息密度和可达性优先，动效只服务状态变化。
- 管理型：系统、日志、商品、订单、书签、Memos、配置。紧凑、可扫描、操作明确；移动端优先用列表或内部滚动。
- 内容展示：商品浏览、公开书签。封面、标题、状态和操作优先，不照搬后台卡片密度。

页面可以复用 `src/components/ui` 的 Button、Input、Select、Dialog、Drawer、Tabs、DropdownMenu、Tooltip、Card、Skeleton、Empty、ErrorState 和 Table。页面内不要直接 import Reka UI。

## 四、三态与表单

- 异步列表和详情必须提供加载、空、错误三种反馈；错误状态提供重试入口。请求拦截器 toast 不能替代页面级错误占位。
- 表单保留字段级校验和明确的提交阻断。原生表单或本地 UI 组件均可，不强制使用特定 Form 组件。
- 删除、清空、覆盖等破坏性操作必须确认，并保留原 API 语义。

## 五、路由、响应式与复用

- 路由 meta 驱动导航和工具目录；公开页 `requiresAuth: false`，管理员页 `requiresAdmin: true`，隐藏页 `hidden: true`，工具卡有 `description`。不要在组件中硬编码路由清单。
- 断点沿用 `≤768px` 移动、`769–1024px` 平板、`≥1025px` 桌面；新页面必须验证游客和登录态的移动导航可达性。
- `usePagedTable` 等分页/路由/业务 composable 不因 UI 迁移改写；新表格可使用 `components/ui/table`，不得把 Naive 类型重新带入。
- 图标统一通过 `utils/icons.ts` 的 `iconMap`（Lucide）；新增图标先登记，页面不直接依赖图标库。
- 两个以上页面复用的视觉结构提取到 `components/ui` 或对应领域组件；一次性结构保留在页面内。

## 六、安全与工程规约

- 任何外部内容进 `v-html` 前必须过 `sanitizeHtml()`；外链使用 `target="_blank" rel="noopener noreferrer"`。
- 所有 HTTP 请求走 `api/request.ts` 的封装；SSE 走 `utils/sse.ts`。
- localStorage/sessionStorage 读写收口到 Pinia store 或有注释的页面级会话状态。
- Markdown 由 `utils/markdown.ts` 统一渲染；组件内不另建 Markdown 实例。
- 代码使用 TypeScript 严格模式，禁止 `any` / `as any`；组件用 PascalCase，组合式函数用 `useXxx`。
- 图标可交互区、弹层和抽屉必须键盘可达、焦点可见；动效尊重减少动态效果。

## 七、依赖与验收

```bash
pnpm typecheck
pnpm build
```

提交前检查：

- 禁止新增 Naive UI、UnoCSS、旧 `--n-*` / `.n-*`、Bento 全局样式或新的并行组件体系。
- 页面不能直接 import Reka UI 或图标库；新增通用能力先放 `components/ui` 并保持 API 简洁。
- 任何 UI 改动必须覆盖桌面/移动端、暗色、加载/空/错、键盘焦点和 reduced motion。
