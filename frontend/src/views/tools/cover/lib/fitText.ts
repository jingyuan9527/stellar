export interface FitOptions {
  min: number
  max: number
  lineHeight: number
  maxWidth: number
  maxHeight: number
  weight: number
  letterSpacing: string
}

/**
 * 二分搜索能塞进文本框的最大字号，用于自适应字号模式。
 *
 * 文本无显式换行时沿用 min 作为下限，保持既有排版观感不变。
 * 存在显式换行（用户回车）时下限必须放开：多行会成倍抬高内容高度，
 * 死守 min 会导致文字溢出 maxHeight 被画布裁掉，因此允许缩到 8px 以保住整段内容。
 * 下限仍可能溢出（用户塞入十几行），此时取可读性下限并由画布裁切，不做无限缩小。
 */
export function fitTextToBox(el: HTMLElement, text: string, opts: FitOptions): void {
  const { min, max, lineHeight, maxWidth, maxHeight, weight, letterSpacing } = opts

  el.textContent = text
  // 与最终渲染保持同一换行策略，否则测量结果（单行高度）和画面（多行高度）不一致
  el.style.whiteSpace = 'pre-line'
  el.style.fontWeight = String(weight)
  el.style.letterSpacing = letterSpacing
  el.style.lineHeight = String(lineHeight)

  const multiline = text.includes('\n')
  const floor = multiline ? Math.min(min, 8) : min
  let low = floor
  let high = Math.max(max, floor)
  let best = floor

  while (low <= high) {
    const mid = Math.floor((low + high) / 2)
    el.style.fontSize = `${mid}px`
    el.style.maxWidth = `${maxWidth}px`

    if (el.scrollWidth <= maxWidth + 1 && el.scrollHeight <= maxHeight + 1) {
      best = mid
      low = mid + 1
    } else {
      high = mid - 1
    }
  }

  el.style.fontSize = `${best}px`
  el.style.maxWidth = `${maxWidth}px`
}
