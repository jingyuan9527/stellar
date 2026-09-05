import service, { request } from './request'
import type { PageResult, TtsRecord, TtsRecordQuery } from '@/types/api'

export interface TtsSynthesizeParams {
  text: string
  voice: string
  rate: number
  pitch: number
  volume: number
}

/**
 * 调用 Edge TTS 合成语音，返回 MP3 Blob。
 */
export function synthesizeEdgeTts(data: TtsSynthesizeParams): Promise<Blob> {
  return service
    .post('/tts/edge/synthesize', data, {
      responseType: 'blob',
      timeout: 60000,
    })
    .then((res) => res as unknown as Blob)
}

export interface AiTtsParams {
  modelId: number
  text: string
  voice: string
  style?: string
}

/**
 * 调用 AI TTS（MiMo-V2.5-TTS）合成语音，返回 WAV Blob。需登录。
 */
export function synthesizeAiTts(data: AiTtsParams): Promise<Blob> {
  return service
    .post('/tts/ai/synthesize', data, {
      responseType: 'blob',
      timeout: 120000,
    })
    .then((res) => res as unknown as Blob)
}

/**
 * 分页查询合成历史。
 */
export function getTtsRecordPage(params: TtsRecordQuery) {
  return request<PageResult<TtsRecord>>({ url: '/tts/record/page', method: 'get', params })
}

/**
 * 删除一条合成记录（管理员）。
 */
export function deleteTtsRecord(id: number) {
  return request<void>({ url: `/tts/record/${id}`, method: 'delete' })
}

/**
 * 按记录 ID 获取音频 Blob（用于试听与下载）。
 */
export function getTtsRecordAudio(id: number): Promise<Blob> {
  return service
    .get(`/tts/record/${id}/audio`, { responseType: 'blob', timeout: 30000 })
    .then((res) => res as unknown as Blob)
}

// ===== 批量合成 / 播放列表（06） =====
export interface TtsPlaylistSummary {
  id: number
  title: string
  userId: number
  createTime: string
}

export interface TtsTrackItem {
  id: number
  title: string | null
  fileId: number
  sortOrder: number
  audioUrl: string
}

export interface TtsPlaylistDetail {
  id: number
  title: string
  userId: number
  createTime: string
  tracks: TtsTrackItem[]
}

/** 批量合成：多段文本逐条 Edge TTS，归入播放列表。需登录。 */
export function batchSynthesizeTts(data: {
  title?: string
  texts: string[]
  voice?: string
  rate?: number
  pitch?: number
  volume?: number
}) {
  return request<number>({ url: '/tts/playlist/batch', method: 'post', data, timeout: 300000 })
}

/** 我的播放列表分页。 */
export function getTtsPlaylists(pageNum = 1, pageSize = 50) {
  return request<PageResult<TtsPlaylistSummary>>({ url: '/tts/playlist/page', method: 'get', params: { pageNum, pageSize } })
}

/** 播放列表详情（含有序音轨）。 */
export function getTtsPlaylist(id: number) {
  return request<TtsPlaylistDetail>({ url: `/tts/playlist/${id}`, method: 'get' })
}

/** 删除播放列表。 */
export function deleteTtsPlaylist(id: number) {
  return request<void>({ url: `/tts/playlist/${id}`, method: 'delete' })
}

/** 音轨音频 Blob（登录用户专属通道）。 */
export function getTtsTrackAudio(id: number): Promise<Blob> {
  return service
    .get(`/tts/playlist/track/${id}/audio`, { responseType: 'blob', timeout: 30000 })
    .then((res) => res as unknown as Blob)
}
