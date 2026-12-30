import type { CoverLine, CoverSegment, CoverState } from '../types'

/** 片段 id 只用于列表渲染与排序，不参与导出 */
export function newId(): string {
  return `s-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`
}

export function newSegment(color: string, text = ''): CoverSegment {
  return { id: newId(), text, size: 1, color }
}

export function newLine(color: string): CoverLine {
  return { id: newId(), segments: [newSegment(color)] }
}

/** 只保留排版要用的字段，避免把输入中间态写进持久化草稿 */
export function cloneLines(lines: CoverLine[]): CoverLine[] {
  return lines.map((line) => ({
    id: line.id,
    segments: line.segments.map((seg) => ({ ...seg })),
  }))
}

export const TITLE_FALLBACK_COLOR = '#ffffff'
export const SUBTITLE_FALLBACK_COLOR = '#f1f5f9'

/** 旧版单字符串标题按换行拆成行，每行只有一个片段，保留原有换行位置 */
function legacyToLines(raw: string, color: string): CoverLine[] {
  const text = raw.replace(/\r\n?/g, '\n')
  const rows = text.split('\n')
  const lines = rows.map((row) => ({ id: newId(), segments: [newSegment(color, row)] }))
  return lines.length ? lines : [newLine(color)]
}

/**
 * 把旧版「一段字符串 + 一个字号」的草稿迁到「行 → 片段」结构。
 * 旧版字号是整段绝对像素，无法换算成倍率，迁移后回到自适应基准。
 */
export function migrateCoverState(raw: Partial<CoverState> & Record<string, unknown>): CoverState {
  const titleColor = typeof raw.titleColor === 'string' ? raw.titleColor : TITLE_FALLBACK_COLOR
  const subtitleColor = typeof raw.subtitleColor === 'string' ? raw.subtitleColor : SUBTITLE_FALLBACK_COLOR
  const titleLines = Array.isArray(raw.titleLines)
    ? (raw.titleLines as CoverLine[])
    : legacyToLines(typeof raw.title === 'string' ? raw.title : '', titleColor)
  const subtitleLines = Array.isArray(raw.subtitleLines)
    ? (raw.subtitleLines as CoverLine[])
    : legacyToLines(typeof raw.subtitle === 'string' ? raw.subtitle : '', subtitleColor)

  const {
    title: _title,
    subtitle: _subtitle,
    titleColor: _titleColor,
    subtitleColor: _subtitleColor,
    titleFontsize: _titleFontsize,
    subtitleFontsize: _subtitleFontsize,
    ...rest
  } = raw
  void _title
  void _subtitle
  void _titleColor
  void _subtitleColor
  void _titleFontsize
  void _subtitleFontsize

  return { ...(rest as CoverState), titleLines, subtitleLines }
}
