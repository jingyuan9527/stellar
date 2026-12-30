<script setup lang="ts">
import { ref, watch, computed, nextTick, onMounted, onBeforeUnmount } from 'vue'
import type { CSSProperties } from 'vue'
import { useCoverStore } from './store/cover'
import { getGradient } from './lib/gradients'
import { ratios } from './lib/ratios'
import { getTemplateConfig } from './lib/templateConfig'
import { getFontPreset } from './lib/fontPresets'
import { fitSegmentsToBox } from './lib/fitText'
import { combineLetterSpacing, normalizeHexColor, buildTextShadow } from './lib/textShadow'
import { isGradientText } from './lib/textColors'
import type { CoverLine } from './types'

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)

const titleRef = ref<HTMLElement | null>(null)
const subtitleRef = ref<HTMLElement | null>(null)
const rootRef = ref<HTMLElement | null>(null)

const gradient = computed(() => getGradient(s.value.gradientId))
const ratio = computed(() => ratios[s.value.ratio])
const tc = computed(() => getTemplateConfig(s.value.templateId, s.value.ratio))
const font = computed(() => getFontPreset(s.value.fontPresetId))

const strokeColor = computed(() => normalizeHexColor(s.value.strokeColor, '#000000'))
const bgValue = computed(() => s.value.backgroundOverride || gradient.value.value)

const canvasStyle = computed<CSSProperties>(() => ({
  width: `${ratio.value.width}px`,
  height: `${ratio.value.height}px`,
  background: bgValue.value,
  position: 'relative',
  display: 'flex',
  overflow: 'hidden',
  borderRadius: '28px',
  flexShrink: 0,
  boxShadow: '0 30px 80px rgba(0,0,0,0.45)',
  border: '1px solid rgba(255,255,255,0.15)',
}))

const hasText = (lines: CoverLine[]) => lines.some((line) => line.segments.some((seg) => seg.text.trim()))

const titleStyle = computed<CSSProperties>(() => ({
  fontFamily: font.value.titleFont,
  textShadow: buildTextShadow(strokeColor.value, s.value.strokeWidth, s.value.shadowStrength, s.value.glowStrength),
  filter: 'drop-shadow(0 8px 24px rgba(0,0,0,0.35))',
  letterSpacing: combineLetterSpacing(tc.value.titleLetterSpacing, font.value.titleSpacingOffset),
  fontWeight: font.value.titleWeight,
  color: '#ffffff',
}))

const subtitleStyle = computed<CSSProperties>(() => ({
  fontFamily: font.value.subtitleFont,
  textShadow: buildTextShadow(
    strokeColor.value,
    Math.max(0, s.value.strokeWidth - 1),
    Math.max(0, s.value.shadowStrength - 8),
    s.value.glowStrength * 0.75,
  ),
  letterSpacing: combineLetterSpacing('-0.01', font.value.subtitleSpacingOffset),
  fontWeight: font.value.subtitleWeight,
  marginTop: `${tc.value.subtitleMarginTop}px`,
  color: '#f1f5f9',
}))

const highlightStyle: CSSProperties = {
  position: 'absolute',
  inset: 0,
  background:
    'radial-gradient(circle at top right, rgba(255,255,255,0.28), transparent 30%), radial-gradient(circle at bottom left, rgba(255,255,255,0.12), transparent 28%)',
}

const overlayStyle: CSSProperties = { position: 'absolute', inset: 0, background: 'rgba(0,0,0,0.12)' }

const topGradientStyle: CSSProperties = {
  position: 'absolute',
  insetInline: 0,
  top: 0,
  height: '144px',
  background: 'linear-gradient(to bottom, rgba(255,255,255,0.1), transparent)',
}

function segmentColorStyle(color: string): CSSProperties {
  if (isGradientText(color)) {
    return {
      backgroundImage: color,
      WebkitBackgroundClip: 'text',
      backgroundClip: 'text',
      color: 'transparent',
      WebkitTextFillColor: 'transparent',
      display: 'inline-block',
    }
  }
  return { color }
}

function fitBlock(wrap: HTMLElement | null, lines: CoverLine[], isTitle: boolean) {
  if (!wrap) return
  if (!hasText(lines)) return
  const cfg = tc.value
  const f = font.value
  const r = ratio.value
  const maxW = r.width * (isTitle ? cfg.titleMaxWidth : cfg.subtitleMaxWidth)
  const maxH = r.height * (isTitle ? cfg.titleMaxHeight : cfg.subtitleMaxHeight)
  const range = isTitle ? cfg.titleRange : cfg.subtitleRange
  const scale = isTitle ? f.titleScale : f.subtitleScale

  fitSegmentsToBox(wrap, {
    min: Math.round(range[0] * scale),
    max: Math.round(range[1] * scale),
    lineHeight: isTitle ? cfg.titleLineHeight : cfg.subtitleLineHeight,
    maxWidth: maxW,
    maxHeight: maxH,
    lines: lines.map((line) => ({
      maxSize: Math.max(1, ...line.segments.map((seg) => seg.size)),
    })),
  })
}

function fitAll() {
  fitBlock(titleRef.value, s.value.titleLines, true)
  fitBlock(subtitleRef.value, s.value.subtitleLines, false)
}

watch(
  () => [
    s.value.titleLines,
    s.value.subtitleLines,
    s.value.templateId,
    s.value.ratio,
    s.value.fontPresetId,
  ],
  fitAll,
  { flush: 'post', deep: true },
)

defineExpose({
  getEl: () => rootRef.value,
})

// 懒加载：画布进入视口附近才渲染内容，离开视口则只留占位，降低内存占用
const isVisible = ref(false)
let observer: IntersectionObserver | null = null

onMounted(() => {
  if (!rootRef.value) return
  observer = new IntersectionObserver(
    ([entry]) => {
      isVisible.value = entry.isIntersecting
    },
    { rootMargin: '100px' },
  )
  observer.observe(rootRef.value)
})

onBeforeUnmount(() => {
  observer?.disconnect()
  observer = null
})

watch(isVisible, (v) => {
  if (v) {
    nextTick(fitAll)
  }
})
</script>

<template>
  <article ref="rootRef" :style="canvasStyle">
    <template v-if="isVisible">
      <div :style="highlightStyle" />
      <div
        v-if="s.backgroundImage"
        :style="{
          position: 'absolute',
          inset: 0,
          backgroundImage: `url(${s.backgroundImage})`,
          backgroundPosition: 'center',
          backgroundRepeat: 'no-repeat',
          backgroundSize: 'cover',
        }"
      />
      <div :style="overlayStyle" />
      <div :style="topGradientStyle" />
      <div :style="tc.frameStyle">
        <div :style="tc.stackStyle">
          <span v-if="s.badgeVisible && s.badgeText.trim()" :style="tc.badgeStyle">{{ s.badgeText.trim() }}</span>
          <div ref="titleRef" class="cover-lines" :style="titleStyle">
            <div v-for="line in s.titleLines" :key="line.id" class="cover-line">
              <span
                v-for="seg in line.segments"
                :key="seg.id"
                class="cover-seg"
                :style="[segmentColorStyle(seg.color), { '--seg-size': seg.size }]"
                >{{ seg.text || '\u00a0' }}</span
              >
            </div>
          </div>
          <div ref="subtitleRef" class="cover-lines" :style="subtitleStyle">
            <div v-for="line in s.subtitleLines" :key="line.id" class="cover-line">
              <span
                v-for="seg in line.segments"
                :key="seg.id"
                class="cover-seg"
                :style="[segmentColorStyle(seg.color), { '--seg-size': seg.size }]"
                >{{ seg.text || '\u00a0' }}</span
              >
            </div>
          </div>
        </div>
      </div>
    </template>
  </article>
</template>

<style scoped>
.cover-lines {
  display: flex;
  flex-direction: column;
  width: max-content;
  max-width: 100%;
  font-size: var(--base, 32px);
  line-height: var(--cover-line-height, 1.14);
}

.cover-line {
  display: flex;
  align-items: baseline;
  gap: 0.26em;
  white-space: nowrap;
  width: max-content;
}

.cover-seg {
  font-size: calc(var(--base, 32px) * var(--seg-size, 1));
}
</style>
