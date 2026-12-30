export interface SegmentLineFit {
  /** 该行内各片段的最大字号倍率，决定这一行需要占多高 */
  maxSize: number
}

export interface SegmentFitOptions {
  min: number
  max: number
  lineHeight: number
  maxWidth: number
  maxHeight: number
  lines: SegmentLineFit[]
}

/**
 * 为「行 → 片段」结构求基准字号：每行宽度不超过 maxWidth、所有行总高度不超过 maxHeight。
 *
 * 基准字号越大，每行宽度与总高度都单调不减，因此仍可二分。
 * 片段字号通过 CSS 变量 --base 乘以自身倍率得到，所以这里只改 wrap 上的 --base。
 */
export function fitSegmentsToBox(wrap: HTMLElement, opts: SegmentFitOptions): { base: number; cramped: boolean } {
  const { min, max, lineHeight, maxWidth, maxHeight, lines } = opts
  const rows = Array.from(wrap.children) as HTMLElement[]

  wrap.style.maxWidth = `${maxWidth}px`
  wrap.style.setProperty('--cover-line-height', String(lineHeight))

  const fits = (base: number): boolean => {
    wrap.style.setProperty('--base', `${base}px`)
    for (let i = 0; i < rows.length; i += 1) {
      if (rows[i].scrollWidth > maxWidth + 1) return false
    }
    const height = lines.reduce((sum, line) => sum + line.maxSize * base * lineHeight, 0)
    return height <= maxHeight + 1
  }

  let low = min
  let high = Math.max(max, min)
  let best = 0
  while (low <= high) {
    const mid = Math.floor((low + high) / 2)
    if (fits(mid)) {
      best = mid
      low = mid + 1
    } else {
      high = mid - 1
    }
  }

  const base = best || min
  wrap.style.setProperty('--base', `${base}px`)
  return { base, cramped: best === 0 }
}
