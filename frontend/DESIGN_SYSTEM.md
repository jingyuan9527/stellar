# Stellar 前端设计系统索引

> 设计系统的事实来源是 `src/styles/tailwind.css`、`src/styles/tokens.css`、`src/components/ui` 和 `docs/guide/frontend-standards.md`。本文件说明如何组合这些资产。

## 1. 视觉原则

- 页面服从任务：表达型页面有一个焦点，工作台优先阅读和操作，管理页优先扫描和批量处理，内容展示优先封面和信息。
- 颜色、圆角、阴影和动效使用 Tailwind 语义 token (`bg-background`, `text-foreground`, `border-border`, `bg-muted`, `text-primary` 等)；不在业务页重复写色值或 `@apply`。
- 不在所有卡片上使用相同 hover 上浮、渐变强调或入场动画。动效只用于状态变化、展开和明确操作反馈。
- 暗色通过根节点 `data-theme="dark"`；主色由 `store/theme.ts` 驱动并同步到 `--ui-*`，页面不直接读写主题状态。
- 所有页面支持移动端、键盘焦点和 `prefers-reduced-motion`。

## 2. 基础组件

`src/components/ui` 是页面唯一应使用的基础组件目录。它包含 Button、Input、Textarea、Select、Dialog、Drawer、Tabs、DropdownMenu、Tooltip、Badge、Card、Skeleton、Empty、ErrorState、Table 和 FeedbackViewport。复杂交互的底层使用 Reka UI，但页面不直接 import Reka UI。

跨页面视觉变化优先做成组件变体；一次性布局留在页面内。不要让业务页复制一套弹层、表格或按钮样式。

## 3. 共享业务组件

- `Chart.vue`：ECharts 封装，颜色通过 `utils/chartColors.ts` 适配主题。
- `BrandEmpty.vue` / `StateError.vue` / `SkeletonList.vue`：列表与详情三态，保留既有 props 和事件以兼容领域页面。
- `ErrorBoundary.vue`：捕获渲染错误并上报。
- `AppFooter.vue`：应用壳页脚，页面内不重复写。
- `QuickCaptureModal.vue` / `CommandPalette.vue`：全局操作入口，挂在 `App.vue`。
- `FeedbackViewport.vue`：全局反馈，`utils/feedback.ts` 提供 `window.$message` 兼容调用。

## 4. 图标与工具

- 图标统一通过 `utils/icons.ts` 的 `iconMap` 引入 Lucide；新增图标先登记。
- `utils/chartColors.ts` 负责 ECharts 的 CSS 变量取色。
- `utils/themeBridge.ts` 负责将主题色写入 Tailwind 的 `--ui-*` 变量。
- `utils/markdown.ts` 与 `utils/sanitize.ts` 必须用于 Markdown/富文本渲染。

## 5. 页面原型

| 原型 | 页面 | 组合方式 |
|---|---|---|
| 表达型 | home / about / game / 404 / cover 舞台 | 一个记忆点，局部主题，避免堆叠背景与动效 |
| 工作台 | AI chat / copy / image / video / tts / dashboard / json / weekly / inbox | 固定操作区、清晰内容区、真实状态反馈 |
| 管理型 | system / memos / bookmarks manage / shop admin | 紧凑筛选、桌面表格、移动列表、明确操作与确认 |
| 内容展示 | books public / shop products | 封面与内容优先，不套后台密集卡片 |

## 6. 新增页面自检

- 颜色、圆角、阴影、动效是否走现有语义类和 token？
- 是否使用 `components/ui`，且未直接依赖 Reka 或图标库？
- 桌面/移动端、暗色、加载/空/错误、键盘焦点和 reduced motion 是否验证？
- 是否保留 API、Store、SSE、权限、路由 meta 和业务语义？
- 是否避免旧 Bento/Naive 规则，且没有新增并行主题或组件体系？
