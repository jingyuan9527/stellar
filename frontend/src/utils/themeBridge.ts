/**
 * 将主题 store 已写入的 CSS 变量转成 Tailwind 可消费的 RGB 通道。
 * 这样新 UI 只需一个变量，不复制一套明暗或主色状态。
 */
export function syncUiTheme(primaryColor: string) {
  const root = document.documentElement
  const normalized = primaryColor.trim().replace('#', '')
  if (!/^[0-9a-f]{6}$/i.test(normalized)) return

  const channels = [0, 2, 4].map((index) => Number.parseInt(normalized.slice(index, index + 2), 16))
  root.style.setProperty('--ui-primary', channels.join(' '))
  root.style.setProperty('--ui-primary-foreground', '255 255 255')
  root.style.setProperty('--ui-ring', channels.join(' '))
}
