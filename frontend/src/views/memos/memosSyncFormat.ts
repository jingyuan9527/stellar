import { formatTime } from '@/utils/format'

/** 同步状态 → 标签元数据（同步状态卡与同步日志抽屉共用） */
export const syncStatusMeta: Record<string, { type: 'success' | 'warning' | 'error' | 'default'; label: string }> = {
  success: { type: 'success', label: '成功' },
  partial: { type: 'warning', label: '部分失败' },
  failed: { type: 'error', label: '失败' },
  skipped: { type: 'default', label: '未配置跳过' },
}

/** 触发方式 → 中文标签 */
export const syncTriggerLabel: Record<string, string> = { scheduled: '定时', manual: '手动' }

/** 相对时间：1 小时内分钟/小时级，超出回落绝对时间 */
export function relativeTime(input?: string | null) {
  if (!input) return ''
  const d = new Date(String(input).replace(' ', 'T'))
  if (Number.isNaN(d.getTime())) return ''
  const diff = Date.now() - d.getTime()
  const min = Math.floor(diff / 60000)
  if (min < 1) return '刚刚'
  if (min < 60) return `${min} 分钟前`
  const h = Math.floor(min / 60)
  if (h < 24) return `${h} 小时前`
  return formatTime(input)
}

/** 耗时展示：秒级一位小数，否则毫秒 */
export function formatDuration(ms: number | null) {
  if (ms == null) return '-'
  return ms >= 1000 ? `${(ms / 1000).toFixed(1)}s` : `${ms}ms`
}
