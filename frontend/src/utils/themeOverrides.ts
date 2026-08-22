import type { GlobalThemeOverrides } from 'naive-ui'

/** 主色明度微调：amount >0 提亮（hover），<0 压暗（pressed） */
export function colorMix(hex: string, amount: number): string {
  const m = /^#([0-9a-f]{6})$/i.exec(hex)
  if (!m) return hex
  const num = Number.parseInt(m[1], 16)
  const clamp = (v: number) => Math.max(0, Math.min(255, v))
  const delta = Math.round(255 * (amount / 100))
  const r = clamp((num >> 16) + delta)
  const g = clamp(((num >> 8) & 0xff) + delta)
  const b = clamp((num & 0xff) + delta)
  return `#${((r << 16) | (g << 8) | b).toString(16).padStart(6, '0')}`
}

/**
 * 全站唯一的 NaiveUI 主题覆盖来源。
 * App.vue 与 discrete API（脱离组件树的 message/dialog）共用，禁止两处各写一份。
 */
export function buildThemeOverrides(primary: string): GlobalThemeOverrides {
  return {
    common: {
      primaryColor: primary,
      // hover/pressed 必须与主色区分，保证按钮交互反馈可见
      primaryColorHover: colorMix(primary, 12),
      primaryColorPressed: colorMix(primary, -12),
      primaryColorSuppl: colorMix(primary, 12),
      borderRadius: 'var(--r-sm)',
    },
    Button: {
      borderRadiusMedium: 'var(--r-sm)',
      borderRadiusSmall: 'var(--r-xs)',
    },
    Card: { borderRadius: 'var(--r-md)' },
    Input: { borderRadius: 'var(--r-sm)' },
    DataTable: { borderRadius: 'var(--r-md)' },
    Dialog: { borderRadius: 'var(--r-lg)' },
  }
}
