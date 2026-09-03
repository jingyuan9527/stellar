import type { Bookmark } from '@/types/api'
import { formatTime } from './format'

/**
 * 书签链接健康度：管理页与密藏页共用，保证两处判定口径与配色一致。
 * <p>绿=正常 / 黄=检测中或未检测 / 红=失效，配色走设计 token，暗色自动生效。
 */

/** 健康档位：ok=正常 pending=检测中或未检测 bad=失效 */
export type HealthLevel = 'ok' | 'pending' | 'bad'

export interface LinkHealth {
  level: HealthLevel
  /** 短标签，用于卡片元信息行 */
  label: string
  /** 悬浮说明，含上次检测时间 */
  tip: string
  /** 上次检测时间文案；未检测/检测中为空 */
  checkedAt: string
}

const BASE_TIP: Record<HealthLevel, string> = {
  ok: '链接正常',
  pending: '尚未检测链接有效性',
  bad: '链接失效（资源已删除、服务端故障或无法访问）',
}

/**
 * 依据 `check_status` 与 `is_valid` 推导健康度。
 * 三态优先级：检测中 > 失效 > 正常 > 未检测（is_valid 为 null 时）。
 */
export function linkHealth(b: Bookmark): LinkHealth {
  if (b.checkStatus === 1) {
    return { level: 'pending', label: '检测中…', tip: '链接检测中，稍后自动刷新结果', checkedAt: '' }
  }
  if (b.isValid === 0) {
    return withCheckedAt(b, 'bad', '失效')
  }
  if (b.isValid === 1) {
    return withCheckedAt(b, 'ok', '正常')
  }
  return { level: 'pending', label: '未检测', tip: BASE_TIP.pending, checkedAt: '' }
}

function withCheckedAt(b: Bookmark, level: HealthLevel, label: string): LinkHealth {
  const checkedAt = b.validCheckedAt ? formatTime(b.validCheckedAt) : ''
  return {
    level,
    label,
    tip: checkedAt ? `${BASE_TIP[level]}，检测于 ${checkedAt}` : BASE_TIP[level],
    checkedAt,
  }
}
