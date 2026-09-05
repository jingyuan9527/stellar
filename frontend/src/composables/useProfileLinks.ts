import type { ComputedRef, Ref } from 'vue'
import { computed } from 'vue'

export interface ProfileLink {
  key: string
  label: string
  href: string
}

const LABEL_MAP: Record<string, string> = {
  github: 'GitHub',
  email: '邮箱',
  site: '个人站点',
  wechat: '微信',
  weibo: '微博',
  x: 'X',
  twitter: 'Twitter',
}

/**
 * 社交链接统一解析：profile.links 为 {key: url} JSON 字符串。
 * home 页脚与 about 页 Hero/联系方式共用，禁止再各写一份解析。
 */
export function useProfileLinks(profile: Ref<{ links?: string | null } | null | undefined>): ComputedRef<ProfileLink[]> {
  return computed<ProfileLink[]>(() => {
    const raw = profile.value?.links
    if (!raw) return []
    let obj: Record<string, string> = {}
    try {
      obj = JSON.parse(raw)
    } catch {
      return []
    }
    return Object.entries(obj)
      .filter(([, v]) => v)
      .map(([k, v]) => ({
        key: k,
        label: LABEL_MAP[k] || k,
        href: k === 'email' ? `mailto:${v}` : v,
      }))
  })
}

/** 技能标签拆分：profile.skills 为逗号分隔字符串。home 与 about 共用，禁止再各写一份 split。 */
export function splitSkills(raw?: string | null): string[] {
  return raw ? raw.split(',').map((s) => s.trim()).filter(Boolean) : []
}
