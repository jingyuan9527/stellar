import { h } from 'vue'
import { NIcon } from 'naive-ui'
import type { MenuOption, MenuGroupOption } from 'naive-ui'
import type { RouteRecordRaw } from 'vue-router'
import { routes } from '@/router'
import { iconMap } from '@/utils/icons'

function renderIcon(iconName?: string) {
  if (!iconName) return undefined
  const Icon = iconMap[iconName]
  if (!Icon) return undefined
  return () => h(NIcon, null, { default: () => h(Icon) })
}

function joinPath(parent: string, child: string) {
  if (child.startsWith('/')) return child
  const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
  return `${base}/${child}`
}

/**
 * 判断路由是否对游客公开：天然公开（meta.requiresAuth===false）或后端配置公开（publicKeys 命中）。
 */
function isRoutePublic(r: RouteRecordRaw, fullPath: string, publicKeys: string[]): boolean {
  if (r.meta?.requiresAuth === false) return true
  return publicKeys.includes(fullPath)
}

/**
 * 由静态路由构建侧边菜单。
 * @param isLogin 登录态：未登录时仅展示公开路由（天然公开 + 后端配置 publicKeys）；
 *                登录后展示全部，非管理员过滤 requiresAdmin 路由。子项被过滤空的父分组自动隐藏。
 */
function buildMenu(routeRecords: RouteRecordRaw[], parentPath: string, isLogin: boolean, publicKeys: string[] = [], isAdmin = true): MenuOption[] {
  return routeRecords
    .filter((r) => !r.meta?.hidden)
    .filter((r) => {
      if (!isLogin) {
        // 父菜单：保留，交由递归处理子项，子项过滤后为空则父会被末尾 filter 去掉；
        // 叶子：按公开性判断（天然公开或 publicKeys 命中）。
        const visibleChildren = r.children?.filter((c) => !c.meta?.hidden) ?? []
        if (visibleChildren.length > 0) return true
        return isRoutePublic(r, joinPath(parentPath, r.path), publicKeys)
      }
      // 登录态：管理员路由仅对管理员可见
      return !r.meta?.requiresAdmin || isAdmin
    })
    .sort((a, b) => (a.meta?.order ?? 0) - (b.meta?.order ?? 0))
    .map((r) => {
      const fullPath = joinPath(parentPath, r.path)
      const visibleChildren = (r.children ?? []).filter((c) => !c.meta?.hidden)
      const hasChildren = visibleChildren.length > 0
      const option: MenuOption = {
        label: r.meta?.title || r.name || r.path,
        key: fullPath,
        icon: renderIcon(r.meta?.icon),
      }
      if (hasChildren && r.children) {
        // 子项全部带 group 标记：渲染为分组标题（type: 'group'），折叠纯导航中间级
        const allGrouped = visibleChildren.every((c) => !!c.meta?.group)
        if (allGrouped) {
          const byGroup = new Map<string, RouteRecordRaw[]>()
          for (const c of visibleChildren) {
            const g = c.meta!.group as string
            if (!byGroup.has(g)) byGroup.set(g, [])
            byGroup.get(g)!.push(c)
          }
          const groups: MenuOption[] = []
          for (const [g, records] of byGroup) {
            const children = buildMenu(records, fullPath, isLogin, publicKeys, isAdmin)
            if (children.length > 0) {
              groups.push({ type: 'group', label: g, key: `${fullPath}#group-${g}`, children })
            }
          }
          option.children = groups
        } else {
          option.children = buildMenu(r.children, fullPath, isLogin, publicKeys, isAdmin)
        }
      }
      return option
    })
    .filter((o) => !o.children || o.children.length > 0)
}

export function generateMenus(isLogin = true, publicKeys: string[] = [], isAdmin = true): Array<MenuOption | MenuGroupOption> {
  const root = routes.find((r) => r.name === 'Root')
  if (!root || !root.children) return []
  return buildMenu(root.children, '', isLogin, publicKeys, isAdmin)
}
