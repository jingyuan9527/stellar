import { renderMarkdown } from '@/utils/markdown'
import type { MemosNote, MemosSyncState } from '@/types/api'

/** 默认每页展示量，兼顾一次扫读和远程分页体积。 */
export const MEMOS_DEFAULT_PAGE_SIZE = 20

/** 摘要取渲染后的连续正文，避免原始 Markdown 空行在截断时只剩省略号。 */
export function memoPreviewText(content: string) {
  const holder = document.createElement('div')
  holder.innerHTML = renderMarkdown(content)
  const blockText = [...holder.querySelectorAll('p, li, blockquote, pre')]
    .map((node) => node.textContent?.trim() ?? '')
    .filter(Boolean)
    .join(' ')
    .replace(/\s+/g, ' ')
    .trim()
  return blockText || holder.textContent?.replace(/\s+/g, ' ').trim() || content
}

/** 冲突、本地编辑、待写回需要持续可见；已同步是常态，不应逐条占用空间。 */
export function syncAttentionTagsOf(row: MemosNote) {
  const tags: { label: string; type: 'success' | 'warning' | 'error' }[] = []
  if (row.conflict === 1) tags.push({ label: '冲突', type: 'error' })
  if (row.localEdited === 1) tags.push({ label: '本地编辑', type: 'warning' })
  if (row.tagsSynced !== 1) tags.push({ label: '待写回', type: 'warning' })
  return tags
}

/** 侧栏筛选和服务端同步状态参数共用同一份定义。 */
export const MEMOS_SYNC_FILTERS: { label: string; value: MemosSyncState }[] = [
  { label: '全部笔记', value: 'all' },
  { label: '待写回', value: 'pending' },
  { label: '冲突', value: 'conflict' },
  { label: '本地编辑', value: 'edited' },
  { label: '远端已删', value: 'deleted' },
  { label: '已同步', value: 'synced' },
]

/** 判断一条已加载笔记属于哪个状态分组，用于统计数字与列表交互。 */
export function memoMatchesSyncState(row: MemosNote, state: MemosSyncState) {
  if (state === 'all') return true
  if (state === 'pending') return row.tagsSynced !== 1
  if (state === 'conflict') return row.conflict === 1
  if (state === 'edited') return row.localEdited === 1
  if (state === 'deleted') return row.remoteDeleted === 1
  return row.remoteDeleted === 0 && row.tagsSynced === 1 && row.localEdited === 0 && row.conflict === 0
}
