import { describe, expect, it } from 'vitest'
import { routes } from '@/router'
import { generateMenus, type ShellMenuItem } from './useMenu'

function flatten(items: ShellMenuItem[]): string[] {
  return items.flatMap((item) => [item.key, ...flatten(item.children)])
}

describe('generateMenus', () => {
  it('gives every visible leaf route menu metadata', () => {
    const pending: Array<{ children?: readonly unknown[]; path?: string; meta?: Record<string, unknown> }> = []
    const walk = (items: Array<Record<string, unknown>>) => {
      for (const item of items) {
        if (item.meta && (item.meta as Record<string, unknown>).hidden) continue
        const children = item.children as Array<Record<string, unknown>> | undefined
        if (children?.length) walk(children)
        else if (item.component && !(item.meta as Record<string, unknown> | undefined)?.requiresAuth && !(item.path as string)?.startsWith('/:')) pending.push(item)
      }
    }
    walk((routes.find((route) => route.name === 'Root')?.children ?? []) as unknown as Array<Record<string, unknown>>)
    const missing = pending.filter((item) => !item.meta?.navGroup).map((item) => item.path)
    expect(missing).toEqual([])
  })

  it('keeps the five Studio Light groups for admin', () => {
    const menus = generateMenus(true, [], true)
    expect(menus.map((menu) => menu.label)).toEqual(['总览', '知识', '创作', '工具', '系统'])
    expect(menus.find((menu) => menu.label === '系统')?.children.map((item) => item.label)).toEqual(['AI 管理', '管理中心'])
  })

  it('hides admin-only pages from a normal user', () => {
    const keys = flatten(generateMenus(true, [], false))
    expect(keys).toContain('/ai/chat')
    expect(keys).not.toContain('/ai/sessions')
    expect(keys).not.toContain('/system/users')
  })

  it('only exposes public pages and configured public keys to guests', () => {
    const keys = flatten(generateMenus(false, ['/ai/chat'], false))
    expect(keys).toContain('/home')
    expect(keys).toContain('/about')
    expect(keys).toContain('/ai/chat')
    expect(keys).not.toContain('/ai/copy')
    expect(keys).not.toContain('/system/log')
  })

  it('keeps bookmarks submenu under its parent', () => {
    const knowledge = generateMenus(true, [], true).find((menu) => menu.label === '知识')
    const bookmarks = knowledge?.children.find((item) => item.label === '书签')
    expect(bookmarks?.children.map((item) => item.key)).toEqual(['/bookmarks/public', '/bookmarks/manage'])
  })
})
