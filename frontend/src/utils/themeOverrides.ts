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
      // Bento：圆角档对齐 rounded-xl（12px）语义
      borderRadius: 'var(--r-lg)',
    },
    Button: {
      borderRadiusMedium: 'var(--r-md)',
      borderRadiusSmall: 'var(--r-sm)',
    },
    Card: { borderRadius: 'var(--r-xl)' },
    Input: { borderRadius: 'var(--r-md)' },
    DataTable: { borderRadius: 'var(--r-xl)' },
    Dialog: { borderRadius: 'var(--r-xl)' },
  }
}
