<script setup lang="ts">
import { computed, ref } from 'vue'
import Input from '@/components/ui/input/Input.vue'
import Button from '@/components/ui/button/Button.vue'
import { iconMap } from '@/utils/icons'
import { useCoverStore } from '../store/cover'
import { textColorGroups, textColorName } from '../lib/textColors'
import { newLine, newSegment } from '../lib/segments'
import type { CoverLine, CoverSegment } from '../types'

const props = defineProps<{
  block: 'title' | 'subtitle'
}>()

const coverStore = useCoverStore()
const s = computed(() => coverStore.state)

const lines = computed<CoverLine[]>(() => (props.block === 'title' ? s.value.titleLines : s.value.subtitleLines))
const label = computed(() => (props.block === 'title' ? '主标题' : '副标题'))

/** 当前展开颜色下拉的片段 id */
const openColor = ref<string | null>(null)

function updateLines(next: CoverLine[]) {
  coverStore.update(props.block === 'title' ? { titleLines: next } : { subtitleLines: next })
}

function mutate(fn: (list: CoverLine[]) => void) {
  const next = lines.value.map((line) => ({ ...line, segments: line.segments.map((seg) => ({ ...seg })) }))
  fn(next)
  updateLines(next)
}

function find(list: CoverLine[], lineId: string): CoverLine | undefined {
  return list.find((line) => line.id === lineId)
}

function touchSegment(lineId: string, segId: string, patch: Partial<CoverSegment>) {
  mutate((list) => {
    const seg = find(list, lineId)?.segments.find((item) => item.id === segId)
    if (seg) Object.assign(seg, patch)
  })
}

function addLine() {
  const fallback = lines.value[0]?.segments[0]?.color ?? '#ffffff'
  mutate((list) => list.push(newLine(fallback)))
}

function removeLine(lineId: string) {
  if (lines.value.length <= 1) return
  mutate((list) => {
    const index = list.findIndex((line) => line.id === lineId)
    if (index >= 0) list.splice(index, 1)
  })
}

function moveLine(lineId: string, delta: -1 | 1) {
  mutate((list) => {
    const index = list.findIndex((line) => line.id === lineId)
    const target = index + delta
    if (index < 0 || target < 0 || target >= list.length) return
    ;[list[index], list[target]] = [list[target], list[index]]
  })
}

function addSegment(lineId: string) {
  mutate((list) => {
    const line = find(list, lineId)
    if (!line) return
    const fallback = line.segments[line.segments.length - 1]?.color ?? '#ffffff'
    line.segments.push(newSegment(fallback))
  })
}

function removeSegment(lineId: string, segId: string) {
  mutate((list) => {
    const line = find(list, lineId)
    if (!line || line.segments.length <= 1) return
    line.segments = line.segments.filter((seg) => seg.id !== segId)
  })
}

function moveSegment(lineId: string, segId: string, delta: -1 | 1) {
  mutate((list) => {
    const line = find(list, lineId)
    if (!line) return
    const index = line.segments.findIndex((seg) => seg.id === segId)
    const target = index + delta
    if (index < 0 || target < 0 || target >= line.segments.length) return
    ;[line.segments[index], line.segments[target]] = [line.segments[target], line.segments[index]]
  })
}

function sizeText(size: number): string {
  return `\u00d7${Number(size.toFixed(2))}`
}
</script>

<template>
  <section class="flex flex-col gap-3">
    <div class="flex items-baseline justify-between gap-2">
      <h3 class="text-sm font-medium text-foreground">{{ label }}</h3>
      <span class="text-xs text-muted-foreground">每行独立成行，片段从左到右排</span>
    </div>

    <div
      v-for="(line, lineIndex) in lines"
      :key="line.id"
      class="flex flex-col gap-2.5 rounded-md border border-solid border-border bg-muted/40 p-2.5"
    >
      <div class="flex items-center justify-between gap-2">
        <span class="text-xs font-medium text-muted-foreground">行 {{ lineIndex + 1 }}</span>
        <div class="flex items-center gap-0.5">
          <Button
            size="icon"
            variant="ghost"
            class="size-6"
            title="上移一行"
            aria-label="上移一行"
            :disabled="lineIndex === 0"
            @click="moveLine(line.id, -1)"
          >
            <component :is="iconMap.arrowUp" class="size-3.5" />
          </Button>
          <Button
            size="icon"
            variant="ghost"
            class="size-6"
            title="下移一行"
            aria-label="下移一行"
            :disabled="lineIndex === lines.length - 1"
            @click="moveLine(line.id, 1)"
          >
            <component :is="iconMap.arrowDown" class="size-3.5" />
          </Button>
          <Button
            size="icon"
            variant="ghost"
            class="size-6 text-muted-foreground hover:text-destructive"
            title="删除这一行"
            aria-label="删除这一行"
            :disabled="lines.length <= 1"
            @click="removeLine(line.id)"
          >
            <component :is="iconMap.close" class="size-3.5" />
          </Button>
        </div>
      </div>

      <div v-for="(seg, segIndex) in line.segments" :key="seg.id" class="flex flex-col gap-2">
        <div class="flex items-center gap-1">
          <span class="w-4 shrink-0 text-[11px] text-muted-foreground">{{ segIndex + 1 }}</span>
          <Input
            :model-value="seg.text"
            class="h-8 text-[13px]"
            placeholder="片段文案"
            :aria-label="`${label} 第 ${lineIndex + 1} 行 片段 ${segIndex + 1} 文案`"
            @update:model-value="(v) => touchSegment(line.id, seg.id, { text: String(v ?? '') })"
          />
          <Button
            size="icon"
            variant="ghost"
            class="size-6"
            title="与前一个片段交换位置"
            aria-label="前移片段"
            :disabled="segIndex === 0"
            @click="moveSegment(line.id, seg.id, -1)"
          >
            <component :is="iconMap.arrowUp" class="size-3.5 -rotate-90" />
          </Button>
          <Button
            size="icon"
            variant="ghost"
            class="size-6"
            title="与后一个片段交换位置"
            aria-label="后移片段"
            :disabled="segIndex === line.segments.length - 1"
            @click="moveSegment(line.id, seg.id, 1)"
          >
            <component :is="iconMap.arrowUp" class="size-3.5 rotate-90" />
          </Button>
          <Button
            size="icon"
            variant="ghost"
            class="size-6 text-muted-foreground hover:text-destructive"
            title="删除片段"
            aria-label="删除片段"
            :disabled="line.segments.length <= 1"
            @click="removeSegment(line.id, seg.id)"
          >
            <component :is="iconMap.close" class="size-3.5" />
          </Button>
        </div>

        <label class="flex items-center gap-2 pl-5 text-xs text-muted-foreground">
          <span class="shrink-0">字号</span>
          <input
            type="range"
            min="0.6"
            max="2.4"
            step="0.05"
            class="h-4 min-w-0 flex-1 accent-primary"
            :value="seg.size"
            :aria-label="`${label} 第 ${lineIndex + 1} 行 片段 ${segIndex + 1} 字号倍率`"
            @input="touchSegment(line.id, seg.id, { size: Number(($event.target as HTMLInputElement).value) })"
          />
          <span class="w-9 shrink-0 text-right tabular-nums text-foreground">{{ sizeText(seg.size) }}</span>
        </label>

        <div class="relative pl-5">
          <button
            type="button"
            class="ui-focus flex h-8 w-full items-center gap-2 rounded-md border border-solid border-input bg-card px-2 text-xs text-foreground hover:border-primary/35"
            aria-haspopup="listbox"
            :aria-expanded="openColor === seg.id"
            :aria-label="`${label} 第 ${lineIndex + 1} 行 片段 ${segIndex + 1} 颜色：${textColorName(seg.color)}`"
            @click="openColor = openColor === seg.id ? null : seg.id"
          >
            <span
              class="size-4 shrink-0 rounded-full ring-1 ring-black/20"
              :style="{ background: seg.color }"
            />
            <span class="flex-1 truncate text-left">{{ textColorName(seg.color) }}</span>
            <component :is="iconMap.chevronDown" class="size-3.5 shrink-0 text-muted-foreground" />
          </button>

          <div
            v-if="openColor === seg.id"
            class="absolute inset-x-0 top-9 z-30 max-h-72 overflow-y-auto rounded-md border border-solid border-border bg-popover p-2 shadow-ui"
            role="listbox"
            aria-label="颜色预设"
          >
            <div v-for="group in textColorGroups" :key="group.title" class="[&+&]:mt-2 [&+&]:border-t [&+&]:border-solid [&+&]:border-border [&+&]:pt-2">
              <h4 class="mb-1.5 text-[11px] font-medium text-muted-foreground">{{ group.title }}</h4>
              <div class="grid grid-cols-4 gap-1">
                <button
                  v-for="option in group.items"
                  :key="option.value"
                  type="button"
                  role="option"
                  :aria-selected="option.value === seg.color"
                  :title="option.name"
                  class="ui-focus flex flex-col items-center gap-1 rounded-md border border-solid px-1 py-1.5 text-[11px]"
                  :class="
                    option.value === seg.color
                      ? 'border-primary bg-accent text-accent-foreground'
                      : 'border-transparent text-muted-foreground hover:border-border hover:bg-muted'
                  "
                  @click="touchSegment(line.id, seg.id, { color: option.value }); openColor = null"
                >
                  <i class="block h-4 w-full rounded-sm ring-1 ring-inset ring-black/10" :style="{ background: option.value }" />
                  {{ option.name }}
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>

      <Button size="sm" variant="ghost" class="self-start" @click="addSegment(line.id)">＋ 片段</Button>
    </div>

    <Button size="sm" variant="outline" class="border-dashed" @click="addLine()">＋ 添加一行</Button>
  </section>
</template>
