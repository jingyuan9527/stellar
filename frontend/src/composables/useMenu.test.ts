import { describe, expect, it } from 'vitest'
import { generateMenus, type ShellMenuItem } from './useMenu'

function flatten(items: ShellMenuItem[]): string[] {
  return items.flatMap((item) => [item.key, ...flatten(item.children)])
}

describe('generateMenus', () => {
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
