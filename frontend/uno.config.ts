import { defineConfig, presetUno } from 'unocss'

// 方案①精简：仅保留 presetUno + shortcuts；Attributify/Icons 全项目零使用，删除以减构建负担
export default defineConfig({
  presets: [presetUno()],
  theme: {
    colors: {
      primary: 'var(--c-brand)',
      info: 'var(--c-info)',
      'text-1': 'var(--c-text-1)',
      'text-2': 'var(--c-text-2)',
      'text-3': 'var(--c-text-3)',
      bg: 'var(--c-bg)',
      fill: 'var(--c-fill)',
      'fill-2': 'var(--c-fill-2)',
      border: 'var(--c-border)',
    },
    boxShadow: {
      card: 'var(--sh-card)',
      hover: 'var(--sh-hover)',
    },
  },
  shortcuts: {
    'flex-center': 'flex items-center justify-center',
    'flex-between': 'flex items-center justify-between',
    'wh-full': 'w-full h-full',
  },
})
