import type { Config } from 'tailwindcss'
import animate from 'tailwindcss-animate'

const color = (name: string) => `rgb(var(--ui-${name}) / <alpha-value>)`

export default {
  content: ['./index.html', './src/**/*.{vue,ts}'],
  darkMode: ['class', '[data-theme="dark"]'],
  corePlugins: {
    // 页面依赖稳定的基础表单与排版；关闭完整 preflight，基础重置由 styles/global.css 最小化提供。
    preflight: false,
  },
  theme: {
    extend: {
      colors: {
        background: color('background'),
        foreground: color('foreground'),
        card: color('card'),
        'card-foreground': color('card-foreground'),
        popover: color('popover'),
        'popover-foreground': color('popover-foreground'),
        primary: color('primary'),
        'primary-foreground': color('primary-foreground'),
        secondary: color('secondary'),
        'secondary-foreground': color('secondary-foreground'),
        muted: color('muted'),
        'muted-foreground': color('muted-foreground'),
        accent: color('accent'),
        'accent-foreground': color('accent-foreground'),
        destructive: color('destructive'),
        'destructive-foreground': color('destructive-foreground'),
        success: color('success'),
        warning: color('warning'),
        border: color('border'),
        input: color('input'),
        ring: color('ring'),
      },
      borderRadius: {
        lg: 'var(--ui-radius-lg)',
        md: 'var(--ui-radius-md)',
        sm: 'var(--ui-radius-sm)',
      },
      boxShadow: {
        ui: 'var(--ui-shadow)',
      },
      transitionDuration: {
        ui: 'var(--ui-motion)',
      },
    },
  },
  plugins: [animate],
} satisfies Config
