<script setup lang="ts">
import { ref, computed, onBeforeUnmount, onMounted, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Tabs from '@/components/ui/tabs/Tabs.vue'
import CoverCanvas from './CoverCanvas.vue'
import TemplateTab from './tabs/TemplateTab.vue'
import BackgroundTab from './tabs/BackgroundTab.vue'
import TextStyleTab from './tabs/TextStyleTab.vue'
import EffectsTab from './tabs/EffectsTab.vue'
import ExportTab from './tabs/ExportTab.vue'
import VideoModals from './components/VideoModals.vue'
import { useCoverStore } from './store/cover'
import { useUIStore } from './store/ui'
import { ratios } from './lib/ratios'
// 封面预设字体自托管（原 Google Fonts 被 CSP font-src 'self' 拦截，线上从未生效）
// 只引封面用到的字重与中/拉丁子集，随本页懒加载，不进首屏
import '@fontsource/zcool-xiaowei/chinese-simplified-400.css'
import '@fontsource/zcool-xiaowei/latin-400.css'
import '@fontsource/zcool-kuaile/chinese-simplified-400.css'
import '@fontsource/zcool-kuaile/latin-400.css'
import '@fontsource/noto-serif-sc/chinese-simplified-600.css'
import '@fontsource/noto-serif-sc/chinese-simplified-700.css'
import '@fontsource/noto-serif-sc/chinese-simplified-900.css'
import '@fontsource/noto-serif-sc/latin-600.css'
import '@fontsource/noto-serif-sc/latin-700.css'
import '@fontsource/noto-serif-sc/latin-900.css'

const coverStore = useCoverStore()
const uiStore = useUIStore()
const tabs = [
  { value: 'template', label: '模板' },
  { value: 'background', label: '背景' },
  { value: 'text', label: '文字' },
  { value: 'effects', label: '特效' },
  { value: 'export', label: '导出' },
]
const activeTab = ref('template')

const containerRef = ref<HTMLDivElement | null>(null)
const canvasCompRef = ref<{ getEl: () => HTMLElement | null } | null>(null)
const zoom = ref(1)
let resizeObserver: ResizeObserver | null = null
let resizeFrame = 0
let observedWidth = 0
let observedHeight = 0

const cfg = computed(() => ratios[coverStore.state.ratio])

function fit() {
  const c = containerRef.value
  if (!c) return
  const availW = c.clientWidth - 48
  const availH = c.clientHeight - 56
  if (availW <= 0 || availH <= 0) return
  const z = Math.min(availW / cfg.value.width, availH / cfg.value.height, 1)
  zoom.value = Math.max(0.1, Math.round(z * 100) / 100)
}

function getCanvasEl() {
  return canvasCompRef.value?.getEl() ?? null
}

watch(() => coverStore.state.ratio, fit, { flush: 'post' })
onMounted(() => {
  fit()
  const container = containerRef.value
  if (!container) return
  resizeObserver = new ResizeObserver(([entry]) => {
    const { width, height } = entry.contentRect
    if (width === observedWidth && height === observedHeight) return
    observedWidth = width
    observedHeight = height
    cancelAnimationFrame(resizeFrame)
    resizeFrame = requestAnimationFrame(fit)
  })
  resizeObserver.observe(container)
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  if (resizeFrame) cancelAnimationFrame(resizeFrame)
})
</script>

<template>
  <div class="cover-page">
    <header class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-semibold">封面工具</h1>
        <p class="text-sm text-muted-foreground">编辑文字和样式，预览结果会保持为导出时的静态画面。</p>
      </div>
      <div class="flex gap-2">
        <Button size="sm" variant="outline" @click="uiStore.openModal('drafts')">封面草稿</Button>
        <Button size="sm" variant="ghost" @click="uiStore.openModal('clear')">清空缓存</Button>
      </div>
    </header>

    <div class="cover-grid">
      <section ref="containerRef" class="preview-pane">
        <div class="zoom-toolbar">
          <Button size="sm" variant="outline" @click="fit">适应窗口</Button>
          <Button size="sm" variant="ghost" @click="zoom = 1">100%</Button>
          <label class="flex min-w-0 flex-1 items-center gap-2 text-xs text-muted-foreground">
            <span class="shrink-0">缩放</span>
            <input
              :value="Math.round(zoom * 100)"
              type="range"
              min="10"
              max="200"
              aria-label="画布缩放"
              class="h-5 min-w-0 max-w-52 flex-1 accent-primary"
              @input="zoom = Number(($event.target as HTMLInputElement).value) / 100"
            />
            <span class="w-10 text-right tabular-nums">{{ Math.round(zoom * 100) }}%</span>
          </label>
        </div>
        <div class="preview-container">
          <div class="preview-scale" :style="{ width: `${cfg.width * zoom}px`, height: `${cfg.height * zoom}px` }">
            <div class="preview-inner" :style="{ transform: `scale(${zoom})` }">
              <CoverCanvas ref="canvasCompRef" />
            </div>
          </div>
        </div>
      </section>

      <aside class="tabs-pane">
        <Tabs v-model="activeTab" :items="tabs">
          <template #content-template><TemplateTab /></template>
          <template #content-background><BackgroundTab /></template>
          <template #content-text><TextStyleTab /></template>
          <template #content-effects><EffectsTab /></template>
          <template #content-export><ExportTab :get-canvas-el="getCanvasEl" /></template>
        </Tabs>
      </aside>
    </div>

    <VideoModals />
  </div>
</template>

<style scoped>
.cover-page {
  display: flex;
  flex-direction: column;
  gap: 8px;
  height: var(--content-height);
  min-height: 400px;
}

.cover-grid {
  flex: 1;
  display: grid;
  grid-template-columns: 1fr 380px;
  grid-template-rows: 1fr;
  gap: 16px;
  min-height: 0;
}

.preview-pane {
  display: flex;
  flex-direction: column;
  border-radius: var(--r-md);
  padding: 16px;
  min-height: 0;
  overflow: hidden;
  background-color: var(--c-fill-2);
  background-image:
    linear-gradient(var(--c-border) 1px, transparent 1px),
    linear-gradient(90deg, var(--c-border) 1px, transparent 1px);
  background-size: 24px 24px;
  border: 1px solid var(--c-border);
}

.zoom-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  flex-shrink: 0;
}

.preview-container {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: auto;
  min-height: 0;
}

.preview-scale {
  position: relative;
  flex-shrink: 0;
}

/* 缩放锚点固定在左上角：用 center 会让画布随缩放向容器中心偏移，移动端尤其明显 */
.preview-inner {
  position: absolute;
  top: 0;
  left: 0;
  transform-origin: top left;
}

.tabs-pane {
  height: 100%;
  overflow-y: auto;
  min-height: 0;
  padding: 12px;
  border: 1px solid var(--c-border);
  border-radius: var(--r-lg);
  background: var(--c-fill);
}

@media (max-width: 768px) {
  .cover-page {
    height: auto;
    min-height: 0;
  }
  .cover-grid {
    grid-template-columns: 1fr;
    grid-template-rows: auto;
  }
  .preview-pane {
    min-height: 360px;
  }
  .tabs-pane {
    height: auto;
  }
}
</style>
