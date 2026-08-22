import { useMediaQuery } from '@vueuse/core'

/** 移动端断点（≤768px） */
export function useIsMobile() {
  return useMediaQuery('(max-width: 768px)')
}

/** 平板断点（769–1024px），与 useIsMobile 构成 768/1024 双断点体系 */
export function useIsTablet() {
  return useMediaQuery('(min-width: 769px) and (max-width: 1024px)')
}
