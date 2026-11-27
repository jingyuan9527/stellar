import { request } from './request'
import type { InboxCapture, InboxNote, InboxQuery, InboxStats, InboxUpdate } from '@/types/api'

/** 丢入内容（GitHub 地址/网址/一段话），落库后异步 AI 整理 */
export function captureInbox(data: InboxCapture) {
  return request<InboxNote>({ url: '/inbox/capture', method: 'post', data })
}

/** 收集箱分页（status=0/1 合并为整理中） */
export function getInboxPage(params: InboxQuery) {
  return request<{ records: InboxNote[]; total: number }>({ url: '/inbox/page', method: 'get', params })
}

/** 各状态计数（过滤 tabs 徽标） */
export function getInboxStats() {
  return request<InboxStats>({ url: '/inbox/stats', method: 'get' })
}

/** 重新 AI 整理（仅待整理/待审核/失败可重试，沿用原模型） */
export function reorganizeInbox(id: number) {
  return request<InboxNote>({ url: `/inbox/${id}/reorganize`, method: 'post' })
}

/** 审核编辑（仅待审核/失败可编辑） */
export function updateInboxNote(id: number, data: InboxUpdate) {
  return request<InboxNote>({ url: `/inbox/${id}`, method: 'put', data })
}

/** 推送到远端 Memos（远端 HTTP 耗时，加大超时） */
export function pushInboxNote(id: number) {
  return request<InboxNote>({ url: `/inbox/${id}/push`, method: 'post', timeout: 120000 })
}

/** 删除收集箱记录（仅本地，不影响远端已推送 memo） */
export function deleteInboxNote(id: number) {
  return request<void>({ url: `/inbox/${id}`, method: 'delete' })
}
