<script setup lang="ts">
import { computed, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import { toPng } from 'html-to-image'
import { useCoverStore } from '../store/cover'
import { ratios, ratioList } from '../lib/ratios'
import { presets, getPreset } from '../lib/presets'
import type { Ratio } from '../types'

const props = defineProps<{
  getCanvasEl: () => HTMLElement | null
}>()

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)
const busy = ref(false)

function update(patch: Partial<typeof s.value>) {
  coverStore.update(patch)
}

function onRatioChange(v: string) {
  const ratio = v as Ratio
  const newPresets = presets[ratio]
  coverStore.update({ ratio, presetId: newPresets[0].id })
}

async function download() {
  const el = props.getCanvasEl()
  if (!el) return
  busy.value = true
  try {
    const ratio = ratios[s.value.ratio]
    const preset = getPreset(s.value.ratio, s.value.presetId)
    const dataUrl = await toPng(el, {
      pixelRatio: Math.max(2, Math.min(4, preset.width / ratio.width)),
      cacheBust: true,
    })
    const link = document.createElement('a')
    // 标题已拆成行与片段，拼回一行再压掉换行/连续空白，避免文件名带上控制字符
    const titleText = s.value.titleLines
      .flatMap((line) => line.segments.map((seg) => seg.text))
      .join(' ')
      .replace(/\s+/g, ' ')
      .trim()
    const safeTitle = (titleText || 'video-cover')
      .replace(/[\\/:*?"<>|]/g, '-')
      .slice(0, 40)
    link.download = `${safeTitle}-${preset.id}.png`
    link.href = dataUrl
    link.click()
    window.$message?.success('PNG 已生成并开始下载')
  } catch {
    window.$message?.error('导出失败，请重试')
  } finally {
    busy.value = false
  }
}

const activePresets = computed(() => presets[s.value.ratio])
</script>

<template>
  <div class="flex flex-col gap-5">
    <div>
      <h3 class="mb-2 text-sm font-medium">画布方向</h3>
      <div class="flex flex-wrap gap-1 rounded-md bg-muted p-1" role="group" aria-label="画布方向">
        <button
          v-for="r in ratioList"
          :key="r"
          type="button"
          class="ui-focus flex-1 rounded-sm px-3 py-1.5 text-sm font-medium transition-colors duration-ui"
          :class="s.ratio === r ? 'bg-card text-foreground shadow-sm' : 'text-muted-foreground hover:text-foreground'"
          :aria-pressed="s.ratio === r"
          @click="onRatioChange(r)"
        >
          {{ ratios[r].label }}
        </button>
      </div>
    </div>

    <div>
      <h3 class="mb-2 text-sm font-medium">导出尺寸</h3>
      <div class="flex flex-col gap-2">
        <button
          v-for="p in activePresets"
          :key="p.id"
          type="button"
          class="ui-focus rounded-md border border-solid px-3 py-2.5 text-left transition-colors duration-ui"
          :class="s.presetId === p.id ? 'border-primary bg-accent' : 'border-border hover:bg-muted'"
          :aria-pressed="s.presetId === p.id"
          @click="update({ presetId: p.id })"
        >
          <div class="text-sm font-semibold">{{ p.name }}</div>
          <div class="mt-0.5 text-xs leading-5 text-muted-foreground">{{ p.desc }}</div>
        </button>
      </div>
    </div>

    <div class="border-t border-border pt-4">
      <Button :disabled="busy" @click="download">{{ busy ? '正在生成…' : '下载 PNG' }}</Button>
    </div>
  </div>
</template>
