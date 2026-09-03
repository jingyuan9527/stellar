import service, { request } from './request'
import type { ConchAnswer, ConchAnswerQuery, ConchAskResult, ConchRecord, PageResult } from '@/types/api'

/**
 * 神奇海螺提问，返回命中的回答文本 + 音频地址。
 */
export function askConch(question: string) {
  return request<ConchAskResult>({ url: '/game/conch/ask', method: 'post', data: { question } })
}

/**
 * 按预设 ID 获取音频 Blob（用于自动播放/下载）。
 */
export function getConchAnswerAudio(id: number): Promise<Blob> {
  return service
    .get(`/game/conch/answer/${id}/audio`, { responseType: 'blob', timeout: 30000 })
    .then((res) => res as unknown as Blob)
}

/**
 * 预设回答分页（管理后台）。
 */
export function getConchAnswerPage(params: ConchAnswerQuery) {
  return request<PageResult<ConchAnswer>>({ url: '/game/conch/answer/page', method: 'get', params })
}

/**
 * 新增预设回答。
 */
export function createConchAnswer(data: { answerText: string; matchDescription?: string; fileId: number }) {
  return request<void>({ url: '/game/conch/answer', method: 'post', data })
}

/**
 * 编辑预设回答。
 */
export function updateConchAnswer(data: { id: number; answerText: string; matchDescription?: string; fileId: number }) {
  return request<void>({ url: '/game/conch/answer', method: 'put', data })
}

/**
 * 删除预设回答。
 */
export function deleteConchAnswer(id: number) {
  return request<void>({ url: `/game/conch/answer/${id}`, method: 'delete' })
}

/**
 * 切换预设启用状态。
 */
export function toggleConchAnswerEnabled(id: number, enabled: number) {
  return request<void>({
    url: `/game/conch/answer/${id}/enabled`,
    method: 'put',
    params: { enabled },
  })
}

/**
 * 提问历史分页（管理后台）。
 */
export function getConchRecordPage(pageNum: number, pageSize: number) {
  return request<PageResult<ConchRecord>>({
    url: '/game/conch/record/page',
    method: 'get',
    params: { pageNum, pageSize },
  })
}

export interface ConchFavorite {
  id: number
  answerId: number
  answerText: string
  audioUrl: string | null
  remark: string | null
  createTime: string
}

export interface ConchShareResult {
  answerId: number | null
  answerText: string
  audioUrl: string | null
}

/** 收藏某个海螺回答（登录用户）。 */
export function favoriteConch(answerId: number, remark?: string) {
  return request<void>({ url: '/game/conch/favorite', method: 'post', params: { answerId, remark } })
}

/** 取消收藏（登录用户）。 */
export function unfavoriteConch(answerId: number) {
  return request<void>({ url: `/game/conch/favorite/${answerId}`, method: 'delete' })
}

/** 我的收藏列表（登录用户）。 */
export function getMyFavorites(pageNum: number, pageSize: number) {
  return request<PageResult<ConchFavorite>>({ url: '/game/conch/favorite/page', method: 'get', params: { pageNum, pageSize } })
}

/** 创建分享令牌（登录用户），返回令牌串。 */
export function createConchShare(answerId: number, expireHours?: number, maxViews?: number) {
  return request<string>({ url: '/game/conch/share', method: 'post', params: { answerId, expireHours, maxViews } })
}

/** 公开读取分享内容。 */
export function getConchShare(token: string) {
  return request<ConchShareResult>({ url: `/game/conch/share/${token}`, method: 'get' })
}
