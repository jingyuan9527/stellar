<script setup lang="ts">
import { computed, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import { useCoverStore } from '../store/cover'
import { gradients, getGradient } from '../lib/gradients'
import type { Gradient } from '../types'
import { TITLE_FALLBACK_COLOR } from '../lib/segments'

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)
const fileInput = ref<HTMLInputElement | null>(null)

function update(patch: Partial<typeof s.value>) {
  coverStore.update(patch)
}

function selectGradient(id: string) {
  const g = getGradient(id)
  coverStore.update({
    gradientId: id,
    backgroundOverride: '',
    ...(g.titleColor
      ? { badgeColor: g.titleColor }
      : {}),
  })
}

function random() {
  let next: Gradient
  do {
    next = gradients[Math.floor(Math.random() * gradients.length)]
  } while (next.id === s.value.gradientId)
  selectGradient(next.id)
}

function swap() {
  const g = getGradient(s.value.gradientId)
  if (!g.titleColor) {
    window.$message?.info('仅纯色配对支持互换')
    return
  }
  const currentBg = s.value.backgroundOverride || g.value
  const currentText = s.value.titleLines[0]?.segments[0]?.color || TITLE_FALLBACK_COLOR
  const nextBg = currentText === g.value ? '' : currentText
  const nextText = currentBg
  coverStore.update({
    backgroundOverride: nextBg,
    badgeColor: nextText,
    titleLines: s.value.titleLines.map((line) => ({
      ...line,
      segments: line.segments.map((seg) => ({ ...seg, color: nextText })),
    })),
    subtitleLines: s.value.subtitleLines.map((line) => ({
      ...line,
      segments: line.segments.map((seg) => ({ ...seg, color: nextText })),
    })),
  })
}

function onFile(e: Event) {
  const target = e.target as HTMLInputElement
  const file = target.files?.[0]
  if (!file) return
  const reader = new FileReader()
  reader.onload = () => {
    update({ backgroundImage: reader.result as string })
    window.$message?.success('背景图片已上传')
  }
  reader.readAsDataURL(file)
  target.value = ''
}

const gradientItems = computed(() => gradients.filter((g) => !g.titleColor))
const solidItems = computed(() => gradients.filter((g) => g.titleColor))
</script>

<template>
  <div class="flex flex-col gap-5">
    <div class="flex gap-2">
      <Button size="sm" variant="outline" @click="random">随机</Button>
      <Button size="sm" variant="outline" @click="swap">互换 A⇌B</Button>
    </div>

    <div>
      <h3 class="mb-2 text-sm font-medium">渐变</h3>
      <div class="grid grid-cols-3 gap-2">
        <button
          v-for="g in gradientItems"
          :key="g.id"
          type="button"
          class="ui-focus rounded-md border border-solid p-1.5 text-left transition-colors duration-ui"
          :class="s.gradientId === g.id ? 'border-primary bg-accent' : 'border-border hover:bg-muted'"
          :aria-pressed="s.gradientId === g.id"
          @click="selectGradient(g.id)"
        >
          <div class="h-10 w-full rounded-sm border border-solid border-border" :style="{ background: g.value }" />
          <div class="mt-1.5 text-xs text-muted-foreground">{{ g.name }}</div>
        </button>
      </div>
    </div>

    <div>
      <h3 class="mb-2 text-sm font-medium">纯色配对 · 背景 + 文字</h3>
      <div class="grid grid-cols-3 gap-2">
        <button
          v-for="g in solidItems"
          :key="g.id"
          type="button"
          class="ui-focus rounded-md border border-solid p-1.5 text-left transition-colors duration-ui"
          :class="s.gradientId === g.id ? 'border-primary bg-accent' : 'border-border hover:bg-muted'"
          :aria-pressed="s.gradientId === g.id"
          @click="selectGradient(g.id)"
        >
          <div class="h-10 w-full rounded-sm border border-solid border-border" :style="{ background: g.value }" />
          <div class="mt-1.5 text-xs text-muted-foreground">{{ g.name }}</div>
        </button>
      </div>
    </div>

    <div class="border-t border-border pt-4">
      <h3 class="mb-2 text-sm font-medium">背景图片</h3>
      <div class="flex flex-col items-start gap-2">
        <input
          ref="fileInput"
          type="file"
          accept="image/png,image/jpeg,image/webp"
          hidden
          @change="onFile"
        />
        <Button size="sm" variant="outline" @click="fileInput?.click()">上传背景图片</Button>
        <Button v-if="s.backgroundImage" size="sm" variant="destructive" @click="update({ backgroundImage: '' })">
          移除背景图片
        </Button>
        <span class="text-xs leading-5 text-muted-foreground">
          {{ s.backgroundImage ? '已使用背景图片（覆盖渐变）' : '当前未使用背景图片（不持久化）' }}
        </span>
      </div>
    </div>
  </div>
</template>
