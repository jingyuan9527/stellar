import { ref } from 'vue'

/** favicon 多源逐级降级：主源 yandex（国内可达性更好），失败再试 Google s2 高清源 */
const FAVICON_SOURCES: ((host: string) => string)[] = [
  (host) => `https://favicon.yandex.net/favicon/v2/${host}`,
  (host) => `https://www.google.com/s2/favicons?domain=${host}&sz=128`,
]

export function hostnameOf(url: string): string {
  try {
    return new URL(url).hostname
  } catch {
    return ''
  }
}

/**
 * 书签 favicon 多源降级：faviconUrl(url) 取当前级地址，onFaviconError(url) 升一级；
 * 全部失败后返回 ''，模板据此降级为首字母色块。书签管理/公开/密藏三页共用。
 */
export function useBookmarkFavicon() {
  const faviconLevel = ref<Record<string, number>>({})

  function faviconUrl(url: string): string {
    const host = hostnameOf(url)
    if (!host) return ''
    const level = faviconLevel.value[url] ?? 0
    return level < FAVICON_SOURCES.length ? FAVICON_SOURCES[level](host) : ''
  }

  function onFaviconError(url: string) {
    faviconLevel.value[url] = (faviconLevel.value[url] ?? 0) + 1
  }

  return { faviconUrl, onFaviconError }
}
