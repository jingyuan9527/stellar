# 02 全局命令面板（Cmd/Ctrl+K）

> 状态：已实现 / 2026-09-03 / 关联：`frontend/src/router/index.ts`、`composables/useMenu.ts`、`components/CommandPalette.vue`、`composables/useCommandPalette.ts` / 待 `pnpm build` 验证
> 方向：自己的效率/自动化（纯前端）

## 背景
全局快捷键唤起命令面板，快捷新建备忘、跑模板、搜内容、跳页。体验提升大、投入小，纯前端无后端改动。当前路由与菜单已由 `generateMenus` 集中管理，具备聚合基础。

## 决策（已实现）
- 新建 `components/CommandPalette.vue` + `composables/useCommandPalette.ts`（模块级单例状态），在 `App.vue` 全局挂载。
- 命令源：路由表（Root 子树叶子 → 跳页）；`api/memos` 等 → 动作命令。
- 全局 `window.keydown` 监听：`metaKey`(mac) / `ctrlKey`(win) + `K` 唤起。
- 复用本地 UI 原语和 `iconMap`（`utils/icons.ts`）；键盘导航 ↑↓/Enter/Esc。

## 影响
- 仅前端；与现有快捷键无冲突（未见 K 键占用）。
- 不新增接口，不触碰后端。

## 开放问题（已按默认决策，2026-09-03）
- 首版命令集范围：**跳页（全部路由页面，按登录态/管理员/游客可见性过滤）+ 新建 AI 对话 + 立即同步备忘**。
- 历史/模糊搜索记忆：首版不做，命令面板输入框本身即搜索过滤。

## 实现记录（2026-09-03）
- 新增 `composables/useCommandPalette.ts`：模块级单例状态（open/query/activeIndex）+ 命令构建。跳页命令遍历 Root 路由子树取叶子（带 `meta.icon/title`）；动作命令含「新建 AI 对话」「立即同步备忘」。
- 新增 `components/CommandPalette.vue`：本地 `components/ui` 弹窗，输入框 + 分组列表 + 键盘导航（↑↓ 移动、Enter 执行、Esc 关闭），聚焦自动管理。
- `App.vue` 全局 `Ctrl/⌘ + K` 唤起并挂载组件；`installCommandPalette()` 在组件 setup（NMessageProvider 子孙）内捕获 router/store/message。
- 备忘为远端同步模型、无本地新建端点，故以「立即同步备忘」替代原「新建备忘」；「聚焦搜索」由面板输入过滤满足。
- 纯前端，零后端改动。
