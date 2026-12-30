import { describe, expect, it } from 'vitest'
import type { MemosNote } from '@/types/api'
import { MEMOS_DEFAULT_PAGE_SIZE, memoMatchesSyncState, memoPreviewText, syncAttentionTagsOf } from './memosList'

function note(overrides: Partial<MemosNote>): MemosNote {
  return {
    id: 1,
    uid: 'uid',
    content: '',
    tags: [],
    tagsSynced: 1,
    conflict: 0,
    localEdited: 0,
    remoteDeleted: 0,
    status: 0,
    createTime: '',
    updateTime: '',
    ...overrides,
  } as MemosNote
}

describe('memos list', () => {
  it('defaults to a denser page without shrinking body typography', () => {
    expect(MEMOS_DEFAULT_PAGE_SIZE).toBe(20)
  })

  it('turns markdown blocks into a continuous preview', () => {
    expect(memoPreviewText('第一段\n\n- 第二段\n- 第三段')).toBe('第一段 第二段 第三段')
  })

  it('keeps only actionable sync states in list rows', () => {
    expect(syncAttentionTagsOf(note({ conflict: 1, localEdited: 1, tagsSynced: 0 }))).toEqual([
      { label: '冲突', type: 'error' },
      { label: '本地编辑', type: 'warning' },
      { label: '待写回', type: 'warning' },
    ])
    expect(syncAttentionTagsOf(note({ tagsSynced: 1 }))).toEqual([])
  })

  it('matches the triage queue states on the client', () => {
    expect(memoMatchesSyncState(note({ tagsSynced: 0 }), 'pending')).toBe(true)
    expect(memoMatchesSyncState(note({ conflict: 1 }), 'conflict')).toBe(true)
    expect(memoMatchesSyncState(note({ localEdited: 1 }), 'edited')).toBe(true)
    expect(memoMatchesSyncState(note({ remoteDeleted: 1 }), 'deleted')).toBe(true)
    expect(memoMatchesSyncState(note({ tagsSynced: 1, localEdited: 0, conflict: 0 }), 'synced')).toBe(true)
  })
})
