import { ref } from 'vue'

export type FeedbackKind = 'success' | 'error' | 'warning' | 'info'

export interface FeedbackItem {
  id: number
  kind: FeedbackKind
  message: string
  count: number
}

export interface FeedbackApi {
  success: (message: string, duration?: number) => number
  error: (message: string, duration?: number) => number
  warning: (message: string, duration?: number) => number
  info: (message: string, duration?: number) => number
  remove: (id: number) => void
  clear: () => void
}

export const feedbackItems = ref<FeedbackItem[]>([])
const timers = new Map<number, ReturnType<typeof setTimeout>>()
let nextId = 0

function remove(id: number) {
  const timer = timers.get(id)
  if (timer !== undefined) clearTimeout(timer)
  timers.delete(id)
  feedbackItems.value = feedbackItems.value.filter((item) => item.id !== id)
}

function push(kind: FeedbackKind, message: string, duration?: number) {
  const existing = feedbackItems.value.find((item) => item.kind === kind && item.message === message)
  if (existing) {
    existing.count += 1
    return existing.id
  }
  const id = ++nextId
  feedbackItems.value.push({ id, kind, message, count: 1 })
  const timeout = duration ?? (kind === 'error' ? 5000 : 3200)
  if (timeout > 0) {
    timers.set(id, setTimeout(() => remove(id), timeout))
  }
  return id
}

export const feedback: FeedbackApi = {
  success: (message, duration) => push('success', message, duration),
  error: (message, duration) => push('error', message, duration),
  warning: (message, duration) => push('warning', message, duration),
  info: (message, duration) => push('info', message, duration),
  remove,
  clear() {
    for (const timer of timers.values()) clearTimeout(timer)
    timers.clear()
    feedbackItems.value = []
  },
}

export function installGlobalFeedback() {
  window.$message = feedback
}
