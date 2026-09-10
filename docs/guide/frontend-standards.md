# 前端开发规范（Frontend Standards）

> 适用范围：`frontend/`（Vue3 + Vite + TS + Pinia + UnoCSS + NaiveUI）。
> 来源：`work/ui-refactor-spec.md`（2026-08-22 UI 重构）落地后沉淀，为**永久规范**。冲突时以 [`RULES.md`](../../RULES.md) 为准。
> 违反本规范的 PR 视为不合格 PR。

## 零、全局风格基调：Bento Grid（便当盒）+ Admin-Panel 后台壳

> 来源：`work/bento-grid-migration.md`（2026-09-03 全站风格迁移）落地后固化，为永久约定。
> 后续**所有新增页面 / 组件**必须遵循本节，禁止风格漂移。

### 0.1 风格来源

- 视觉风格 = **Bento Grid（便当盒布局）**，定义见 stylekit `/styles/bento-grid`。
- 后台布局 = **StyleKit admin-panel 模板**（侧栏导航 + 顶栏 + 内容区），多标签页栏（`LayoutTabs`）保留并融入风格。

### 0.2 Bento 翻译进 token 体系（唯一落地方式）

**禁止**在模板中直接铺 Tailwind 类（`bg-zinc-50`、`grid-cols-4`、`hover:-translate-y-1` 等）。Bento 已翻译为语义 token，页面一律走 CSS 变量 / 工具类：

| Bento 元素 | 落点 |
|---|---|
| zinc 中性背景 / 卡片底 | `--c-bg`（`#fafafa`）/ `--c-fill` / `--c-fill-2` 微调为 zinc 灵魂 |
| 文字三级 zinc-900/600/500 | `--c-text-1/2/3` |
| 圆角 rounded-xl/2xl | `--r-xl`(16px) / `--r-2xl`(20px)；卡片统一 `--r-xl` |
| 渐变强调卡 blue→purple | `--c-grad-a/--c-grad-b`（默认蓝紫，暗色提亮）或 `--c-grad-sunset-*`、`--c-grad-mint-*` |
| hover 宽柔阴影（widget 手感） | `--sh-card`(静)→`--sh-hover`(`0 8px 30px` 扩撒) |
| Bento 卡基类 | global.css `.bento-card` / `.bento-card-grad` / `.bento-grid` / `.bento-icon` |
| 网格列与跨度 | `.bento-grid`（1/2/4 列响应式）+ CSS Grid `grid-column: span 2` |
| 主题色 | `--c-brand` 跟随 `store/theme.ts`（默认 `#3b82f6` 蓝紫，可切换） |

### 0.3 卡片硬性规则（Bento）

- 使用 CSS Grid（`.bento-grid`），卡片大小不一（大卡 `span 2`、小卡 1x1），间隙一致（`--sp-4/5`）。
- 卡片圆角 `--r-xl`（16px）起；**禁止** `rounded-none` / `rounded-sm` / `border-radius: 4-6px` 于卡片（内嵌图标/胶囊/文本高亮可小圆角）。
- hover 上浮微放大：`translateY(-4px) scale(1.01)` + `box-shadow: var(--sh-hover)`，过渡 `ease-out` 0.2s。
- 卡片内图标 group-hover 独立响应：`scale(1.1)` + 变色（`--c-brand-bg` 底）。
- 大卡放主内容，小卡放图标/数字/标签；卡片内不堆砌过多内容；整页留白充足。
- 所有可交互卡片面板需 `prefers-reduced-motion` 降级（关停 transform/shadow 过渡）。

### 0.4 禁项（出现即改）

- 单侧粗边框装饰（`border-left: 4px solid --c-brand` 竖条）——区块标题改为品牌方块标记 + pill 样式（见 `PageHeader.vue`）。
- 渐变色文字（background-clip: text）、bounce/elastic 缓动、砸玻璃态堆叠。
- 直接写 Bento 色彩 hex 于组件（必须走 token）。

### 0.5 新增页面自检（Bento 增补）

- [ ] 卡片网格走 `.bento-grid`，卡片尺寸有差异（非全等）
- [ ] 间隙统一 `--sp-4/5`，无 gap-1/2/10/12 式杂乱
- [ ] hover 上浮 + 阴影扩散 + 图标 group-hover 联动
- [ ] 至少一个渐变强调卡（`.bento-card-grad`）承载主内容
- [ ] 暗色下渐变/中性色可读，圆角 `--r-xl` 起

---

## 一、设计 Token（唯一真相源）

所有颜色 / 字号 / 间距 / 圆角 / 阴影必须引用 `src/styles/tokens.css` 的 CSS 变量。

| 类别 | 变量 | 说明 |
|---|---|---|
| 字号 | `--fs-xs/sm/md/lg/xl/2xl/3xl/4xl/5xl` | 12→32px 阶梯，禁止裸 px 字号 |
| 行高 | `--lh-tight/snug/normal` | 1.25 / 1.5 / 1.75 |
| 间距 | `--sp-1…6` | 4→32px |
| 圆角 | `--r-xs/sm/md/lg/xl` | 4→16px |
| 阴影 | `--sh-card` 等 | 禁止自造 box-shadow |
| 文字 | `--c-text-1/2/3` | 主/次/弱三级 |
| 背景 | `--c-bg / --c-fill / --c-fill-2 / --c-border` | 页面底/卡片底/次级填充/边框 |
| 语义色 | `--c-success/warning/error/info(-bg)` | 暗色自动提亮 |
| 品牌 | `--c-brand(-bg)` | 跟随主题色（store/theme.ts） |
| 代码高亮 | `--code-key/string/number/boolean/null/punct/accent/row-hover` | JSON 树等代码视图专用 |

- 新增颜色先定义语义变量，再在 `themeOverrides` 中引用，不得双轨并行。
- 布局高度用 `--content-height`（BasicLayout 按 游客态 `100vh-56px` / 登录态 `100vh-96px` 定义），禁止 `calc(100vh - 魔法数字)`。
- 例外：NaiveUI 组件变量回退值（如 `var(--n-border-color, rgba(...))`）不算违规。

## 二、主题与组件

- NaiveUI 全局外观统一由 **`src/utils/themeOverrides.ts` 的 `buildThemeOverrides()`** 生成；`App.vue` 与 `utils/discrete.ts` 共用此单一来源，禁止另写一份覆盖。
- 默认主色 `#6366f1`（靛紫），绿色保留为 success 语义；`primaryColorHover/Pressed` 必须与主色区分。
- 主题状态唯一来源 `store/theme.ts`（localStorage key `stellar-theme`），禁止页面私自读写 `dataset.theme` 或 `--primary-color`。

## 三、三态必现（加载 / 空 / 错误）

所有异步列表 / 表格 / 详情视图必须实现三态：

- **加载**：表格用内置 `:loading`，卡片流用 `SkeletonList`。
- **空**：`NDataTable` 必须配 `#empty` slot 用 `BrandEmpty`（含引导文案与可选动作按钮）。
- **错误**：页面级 `loadError ref` + `<StateError @retry="loadXxx" />`，提供重试入口。

禁止静默 `catch { // 错误已由拦截器提示 }` 后空白——拦截器 toast 只做即时反馈，页面仍需占位与重试。样板见 `ai/knowledge`、`system/log`、`ai/memory`。

## 四、表单校验

- 一律 `NForm :model :rules` + `NFormItem path`，字段下方红字反馈；提交前 `await formRef.value?.validate()`，catch 即阻断。
- 校验后接 API 的入参若 TS 无法收窄（如 `id: number | null`），validate 通过后补显式守卫。
- 禁止 `message.warning('xx不能为空')` 手搓校验与无效 `return false`。
- 「请先选择供应商」等**流程前置条件**（非字段校验）允许保留 message 提示。

## 五、路由驱动与导航

- 导航项 / 工具卡 / 菜单均由 `router meta` 生成：公开页标 `requiresAuth: false`，管理员页标 `requiresAdmin: true`（非管理员菜单隐藏 + 守卫拦截），隐藏页标 `hidden: true`，工具卡需 `description`。
- 游客顶栏 `PublicHeader.vue` 从路由收集公开叶子并按一级类目分组；高亮用前缀最长匹配。
- 禁止在组件中硬编码路由清单或导航数组。

## 六、响应式

- 双断点体系：`≤768px` 移动（`useIsMobile`）、`769–1024px` 平板（`useIsTablet`）、`≥1025px` 桌面。
- 移动端列裁剪统一用 `useResponsiveColumns(allColumns, hiddenKeys, isMobile)`，禁止再写 computed filter 三段拷贝。
- 新页面必须适配移动端（铁律 4）；游客态与登录态导航可达性对等（游客有汉堡 Drawer）。

## 七、复用抽象（≥2 次必须抽取）

| 抽象 | 位置 | 用途 |
|---|---|---|
| `useProfileLinks()` | `composables/` | 社交链接解析（home/about/footer 共用） |
| `useResponsiveColumns()` | `composables/` | 表格移动端列裁剪 |
| `usePagedTable()` | `composables/` | 远端分页表格 pagination+query 联动（file/log/memos 共用） |
| `useBookmarkFavicon()` | `utils/` | 书签 favicon 多源降级（管理/公开/密藏共用） |
| `HeroSection.vue` | `components/` | 双光斑 Hero（home 全尺寸 / about inner+`#body` 插槽） |
| `AppFooter.vue` | `components/` | 全站页脚（挂载于 BasicLayout 游客分支，页面内禁写 footer） |
| `PageHeader.vue` | `components/` | 区块标题（品牌方块标记 + pill）；页面内小节用全局 `.section-title`（同语言基础版，见 `global.css`） |
| `sanitizeHtml()` | `utils/sanitize.ts` | v-html 白名单净化 |
| `buildThemeOverrides()` | `utils/themeOverrides.ts` | NaiveUI 主题覆盖唯一来源 |
| `BrandEmpty / SkeletonList / StateError` | `components/` | 三态组件 |

## 八、安全底线

- 任何外部内容进 `v-html` 前必须过 `sanitizeHtml()`（含管理端实时预览）。
- 外链统一 `target="_blank" rel="noopener"`。
- Secrets 不入前端代码与提交。

## 九、图标与其他

- 图标一律经 `utils/icons.ts` 的 `iconMap` 引用，新增图标先进 iconMap；禁止错用语义（如齿轮当密码锁）。
- UnoCSS 仅保留 `presetUno + shortcuts`（方案①精简），不使用 Attributify/Icons preset。
- 组件 PascalCase、组合式函数 `useXxx.ts`、CSS class kebab-case；TS 严格模式禁止 `any`。
- 无障碍：交互对比度 ≥ WCAG AA 4.5:1、可键盘操作、焦点环可见、保留 `prefers-reduced-motion` 降级。

## 十、工程规约（TS / Pinia / API 层）

> 2026-09 审计后增补，与 UI 各章同效力。

- **API 层**：所有 HTTP 请求走 `api/request.ts` 的 `request()` 封装，类型统一声明在 `src/api/*.ts`（出参类型进 `types/api.d.ts`），组件禁止直接 axios/fetch。允许的例外仅限：SSE 流（`api/ai.ts`/`api/chat.ts`/`store/aiNotify.ts`）、连外部 LLM 端点（`views/ai/lib/llm.ts`）、错误上报（`utils/clientError.ts`）。
- **SSE**：EventStream 消费统一走 `utils/sse.ts`（`ensureSseOk` + `consumeSse`），禁止再复制粘贴 reader/decoder/`data:` 解析循环；401 由 `ensureSseOk` 与 `request.ts` 同等处理（触发登录跳转）。
- **类型**：严格模式禁止 `any` / `as any`（第九节重申）。路由 meta 自定义字段（`requiresAdmin/group/description/hidden` 等）必须先补进 `types/route.d.ts` 的 `RouteMeta` 声明，再使用，禁止 `(r.meta as any)` 强转。
- **Markdown 渲染**：`markdown-it` 实例与 `renderMarkdown()` 统一在 `utils/markdown.ts`（内建 sanitize），页面禁止自建实例；输出进 `v-html` 前必须过 `sanitizeHtml()`（第八节）。
- **存储收口**：localStorage/sessionStorage 读写只允许出现在 Pinia store（或注释说明的页面级会话状态，如密藏页 sid），组件禁止散落直读写。
- **三态**：新增 `NDataTable`/卡片流必须接三态组件（第三节），`StateError` 已覆盖 24 个 view，新页面不掉队。

## 十一、验收命令

```bash
pnpm typecheck   # vue-tsc --noEmit（勿用 vue-tsc -b：构建模式与 --noEmit 组合非法，且依赖 tsbuildinfo 增量态易出陈旧问题）
pnpm build       # 含 typecheck
```

grep 自检（应归零或仅剩 token 定义处）：
- `font-size: 1[0-9]px` / `2[0-9]px`（裸字号）
- `rgba(128, 128, 128`
- `JetBrains Mono`（散落硬编码）
- `calc(100vh - <数字>px)`（布局魔法数字）
