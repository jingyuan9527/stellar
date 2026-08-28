import { routes } from '@/router'
import type { RouteRecordRaw } from 'vue-router'

/**
 * 路由叶子工具提取：home 卡片 / 后台游客访问配置共用同一套推导，
 * 避免两处各自遍历 routes 导致口径漂移（过滤、路径拼接、hidden 忽略只写一次）。
 * 分组粒度由调用方决定：home 按一级菜单，后台配置按二级菜单（父级标题）。
 */

export interface RouteToolLeaf {
  /** 完整路径 key，如 /tools/cover */
  key: string
  title: string
  icon?: string
  description?: string
  /** 天然公开（meta.requiresAuth === false） */
  natural: boolean
  /** 仅管理员（meta.requiresAdmin === true） */
  admin: boolean
  /** 二级父节点路径（空串表示顶级叶子） */
  parentKey: string
  /** 二级父节点标题 */
  parentName: string
  /** 一级父节点路径（工具卡分组用） */
  topKey: string
  /** 一级父节点标题 */
  topName: string
  /** 一级父节点图标 */
  topIcon?: string
}

function joinPath(parent: string, child: string): string {
  if (child.startsWith('/')) return child
  const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
  return `${base}/${child}`
}

export function getRouteToolLeaves(): RouteToolLeaf[] {
  const leaves: RouteToolLeaf[] = []
  const root = routes.find((r) => r.name === 'Root')
  if (!root?.children) return leaves

  const walk = (
    records: RouteRecordRaw[],
    parentKey: string,
    parentName: string,
    topKey: string,
    topName: string,
    topIcon?: string,
  ) => {
    for (const r of records) {
      if (r.meta?.hidden) continue
      const key = joinPath(parentKey, r.path)
      const visibleChildren = r.children?.filter((c) => !c.meta?.hidden) ?? []
      if (visibleChildren.length > 0) {
        const tKey = topKey || key
        const tName = topName || ((r.meta?.title as string) ?? tKey)
        const childRecords = r.children as RouteRecordRaw[]
        walk(childRecords, key, (r.meta?.title as string) || parentName, tKey, tName, topIcon || r.meta?.icon)
      } else {
        leaves.push({
          key,
          title: (r.meta?.title as string) || String(r.name) || key,
          icon: r.meta?.icon,
          description: r.meta?.description as string | undefined,
          natural: r.meta?.requiresAuth === false,
          admin: r.meta?.requiresAdmin === true,
          parentKey: parentKey || '',
          parentName: parentName || key,
          topKey: topKey || key,
          topName: topName || ((r.meta?.title as string) ?? key),
          topIcon: topIcon || r.meta?.icon,
        })
      }
    }
  }

  walk(root.children, '', '', '', '')
  return leaves
}