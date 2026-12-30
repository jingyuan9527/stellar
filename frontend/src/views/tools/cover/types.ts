export type Ratio = 'landscape' | 'landscape32' | 'portrait'
export type TemplateId = 'center' | 'top-left' | 'bottom-impact'

export interface Gradient {
  id: string
  name: string
  value: string
  titleColor?: string
  subtitleColor?: string
}

export interface RatioConfig {
  label: string
  width: number
  height: number
}

export interface LayoutTemplate {
  id: TemplateId
  name: string
  desc: string
}

export interface ExportPreset {
  id: string
  name: string
  desc: string
  width: number
  height: number
}

export interface FontPreset {
  id: string
  name: string
  desc: string
  titleFont: string
  subtitleFont: string
  titleWeight: number
  subtitleWeight: number
  titleSpacingOffset: string
  subtitleSpacingOffset: string
  titleScale: number
  subtitleScale: number
}

/** 封面文字片段：同一行里从左往右排，字号相对基准字号的倍率，颜色为预设色值或 CSS 渐变 */
export interface CoverSegment {
  id: string
  text: string
  size: number
  color: string
}

/** 封面文字行：外层数组顺序即从上到下的行序 */
export interface CoverLine {
  id: string
  segments: CoverSegment[]
}

export interface CoverState {
  ratio: Ratio
  gradientId: string
  templateId: TemplateId
  presetId: string
  fontPresetId: string
  titleLines: CoverLine[]
  subtitleLines: CoverLine[]
  badgeText: string
  badgeVisible: boolean
  strokeColor: string
  strokeWidth: number
  shadowStrength: number
  glowStrength: number
  badgeColor: string
  backgroundImage: string
  backgroundOverride: string
}

export interface CoverDraft {
  id: string
  name: string
  state: CoverState
  savedAt: number
}
