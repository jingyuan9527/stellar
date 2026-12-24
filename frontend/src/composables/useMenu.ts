import type { RouteRecordRaw } from 'vue-router'
import { routes } from '@/router'

export interface ShellMenuItem {
  label: string
  key: string
  icon?: string
  iconComponent?: import('vue').Component
  group: boolean
  children: ShellMenuItem[]
}

interface NavRoute {
  label: string
  key: string
  icon?: string
  order: number
  group: string
  parent?: string
}

const parentIcons: Record<string, string> = {
  书签: 'bookmark',
  知识图谱: 'knowledge',
  笔记与收集: 'notebook',
  'AI 创作': 'create',
  封面工具: 'image',
  效率工具: 'tools',
  商品与兑换: 'shop',
  'AI 管理': 'sparkles',
  管理中心: 'system',
}

function joinPath(parent: string, child: string) {
  if (child.startsWith('/')) return child
  const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
  return `${base}/${child}`
}

function isRoutePublic(route: RouteRecordRaw, fullPath: string, publicKeys: string[]) {
  return route.meta?.requiresAuth === false || publicKeys.includes(fullPath)
}

function leafRoutes(records: RouteRecordRaw[], parent = ''): Array<{ route: RouteRecordRaw; path: string }> {
  return records.flatMap((route) => {
    if (route.meta?.hidden) return []
    const path = joinPath(parent, route.path)
    if (route.children?.length) return leafRoutes(route.children, path)
    return route.component ? [{ route, path }] : []
  })
}

function navPlacement(route: RouteRecordRaw, title: string, order: number): Omit<NavRoute, 'key' | 'icon'> | null {
  const meta = route.meta
  if (!meta?.navGroup) return null
  return {
    label: meta.navTitle || title,
    order: meta.navOrder ?? order,
    group: meta.navGroup,
    parent: meta.navParent,
  }
}

/** 路由仍是菜单唯一数据源；这里只负责把真实页面按使用意图归组，不改变权限。 */
export function generateMenus(isLogin = true, publicKeys: string[] = [], isAdmin = true): ShellMenuItem[] {
  const root = routes.find((route) => route.name === 'Root')
  if (!root?.children) return []

  const routesForMenu = leafRoutes(root.children)
    .filter(({ route, path }) => isLogin ? !(route.meta?.requiresAdmin && !isAdmin) : isRoutePublic(route, path, publicKeys))
    .flatMap(({ route, path }) => {
      const placement = navPlacement(route, String(route.meta?.title || route.name || path), route.meta?.order ?? 999)
      return placement ? [{ ...placement, key: path, icon: route.meta?.icon }] : []
    })

  const groupOrder = ['总览', '知识', '创作', '工具', '系统']
  const groups = new Map<string, ShellMenuItem>()
  for (const name of groupOrder) {
    groups.set(name, { label: name, key: `#${name}`, group: true, children: [] })
  }

  for (const entry of routesForMenu) {
    const group = groups.get(entry.group) ?? { label: entry.group, key: `#${entry.group}`, group: true, children: [] }
    groups.set(entry.group, group)
    const item: ShellMenuItem = { label: entry.label, key: entry.key, icon: entry.icon, group: false, children: [] }
    if (!entry.parent) {
      group.children.push({ ...item, label: entry.label })
      continue
    }
    let parent = group.children.find((child) => child.label === entry.parent)
    if (!parent) {
      parent = {
        label: entry.parent,
        key: `#${entry.group}/${entry.parent}`,
        icon: parentIcons[entry.parent],
        group: false,
        children: [],
      }
      group.children.push(parent)
    }
    parent.children.push(item)
  }

  return [...groups.values()]
    .map((group) => ({
      ...group,
      children: group.children
        .map((child) => ({ ...child, children: child.children.sort((a, b) => a.label.localeCompare(b.label, 'zh-CN')) }))
        .sort((a, b) => {
          const firstA = routesForMenu.find((entry) => entry.key === a.key || entry.parent === a.label)?.order ?? 999
          const firstB = routesForMenu.find((entry) => entry.key === b.key || entry.parent === b.label)?.order ?? 999
          return firstA - firstB
        }),
    }))
    .filter((group) => group.children.length > 0)
}
