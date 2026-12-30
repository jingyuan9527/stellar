export interface TextColorOption {
  name: string
  value: string
}

export interface TextColorGroup {
  title: string
  items: TextColorOption[]
}

/** 文字颜色预设：纯色与渐变混色分组展示，value 直接作为 CSS color 或 background-image 使用 */
export const textColorGroups: TextColorGroup[] = [
  {
    title: '纯色',
    items: [
      { name: '纯白', value: '#ffffff' },
      { name: '象牙', value: '#fef9e7' },
      { name: '暖黄', value: '#fde68a' },
      { name: '琥珀', value: '#fbbf24' },
      { name: '蜜橘', value: '#fdba74' },
      { name: '珊瑚', value: '#fb7185' },
      { name: '樱粉', value: '#fbcfe8' },
      { name: '玫红', value: '#f472b6' },
      { name: '葡萄紫', value: '#c4b5fd' },
      { name: '薄荷', value: '#99f6e4' },
      { name: '青柠', value: '#bef264' },
      { name: '冰蓝', value: '#bfdbfe' },
      { name: '天蓝', value: '#7dd3fc' },
      { name: '亮青', value: '#67e8f9' },
      { name: '墨黑', value: '#0b1220' },
      { name: '正红', value: '#ef4444' },
    ],
  },
  {
    title: '渐变混色',
    items: [
      { name: '彩虹·横', value: 'linear-gradient(90deg,#ff3b30,#ff9500,#ffcc00,#34c759,#00c7ff,#5856d6,#af52de)' },
      { name: '彩虹·斜', value: 'linear-gradient(135deg,#ff3b30,#ffcc00,#34c759,#00c7ff,#af52de)' },
      { name: '日落', value: 'linear-gradient(90deg,#f97316,#fb7185,#c084fc)' },
      { name: '海洋', value: 'linear-gradient(90deg,#67e8f9,#3b82f6,#8b5cf6)' },
      { name: '霓虹', value: 'linear-gradient(90deg,#22d3ee,#a78bfa,#f472b6)' },
      { name: '极光', value: 'linear-gradient(90deg,#34d399,#22d3ee,#818cf8)' },
      { name: '火焰', value: 'linear-gradient(90deg,#fde047,#f97316,#ef4444)' },
      { name: '糖果', value: 'linear-gradient(90deg,#fbcfe8,#f9a8d4,#c4b5fd)' },
      { name: '金箔', value: 'linear-gradient(90deg,#fff7cc,#facc15,#d97706,#fde68a)' },
      { name: '紫霞', value: 'linear-gradient(90deg,#e879f9,#a855f7,#6366f1)' },
      { name: '薄荷汽水', value: 'linear-gradient(90deg,#a7f3d0,#67e8f9,#e0f2fe)' },
      { name: '樱花', value: 'linear-gradient(90deg,#ffe4e6,#fbcfe8,#e9d5ff)' },
    ],
  },
]

export const textColorOptions: TextColorOption[] = textColorGroups.flatMap((group) => group.items)

export function isGradientText(value: string): boolean {
  return value.includes('gradient(')
}

export function textColorName(value: string): string {
  return textColorOptions.find((option) => option.value === value)?.name ?? (isGradientText(value) ? '渐变' : value)
}
