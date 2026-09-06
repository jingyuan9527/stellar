/**
 * SSE 流消费统一入口：fetch Response → 逐行解析 event/data，回调给调用方。
 * 三处 SSE 长连接（ai/chat 流、聊天会话流、AI 通知推送）共用，禁止再复制解析循环。
 * 401 与 request.ts 对齐：触发登录跳转而非裸报错。
 */
import { useAuthStore } from '@/store/auth'

export interface SseMessage {
  /** event: 行的事件名，无则空串 */
  event: string
  /** data: 行的原始字符串（JSON 解析由调用方按各自协议处理） */
  data: string
}

/**
 * 校验 SSE 响应可用：401 时与 request.ts 同等处理（跳登录）并抛错，
 * 其余非 2xx 抛 HTTP 状态码错误。
 */
export function ensureSseOk(res: Response): void {
  if (res.status === 401) {
    useAuthStore().handleUnauthorized()
    throw new Error('登录已过期，请重新登录')
  }
  if (!res.ok) throw new Error(`HTTP ${res.status}`)
}

/** 持续读取 response body，每收到一条完整 event/data 回调一次；回调返回 false 时立即停止（如协议 done 标记）；流结束或 abort 时返回。 */
export async function consumeSse(
  res: Response,
  onMessage: (msg: SseMessage) => void | false,
): Promise<void> {
  const reader = res.body!.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  let currentEvent = ''
  while (true) {
    const { done, value } = await reader.read()
    if (done) return
    buf += decoder.decode(value, { stream: true })
    const lines = buf.split('\n')
    buf = lines.pop()!
    for (const line of lines) {
      const trimmed = line.trim()
      if (trimmed.startsWith('event:')) {
        currentEvent = trimmed.slice(6).trim()
      } else if (trimmed.startsWith('data:')) {
        if (onMessage({ event: currentEvent, data: trimmed.slice(5).trim() }) === false) return
        currentEvent = ''
      }
    }
  }
}
