<script setup lang="ts">
import { computed, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import { useIsMobile } from '@/composables/useBreakpoint'
import { iconMap } from '@/utils/icons'
import JsonNode from './JsonNode.vue'
import { countJsonLines, summarizeJson, type JsonHistoryEntry } from './jsonDocument'

const EXAMPLE = `{
  "app": "Stellar",
  "version": "1.0.0",
  "features": [
    { "name": "json-format", "enabled": true, "rating": 9.5 },
    { "name": "diff", "enabled": false, "rating": null }
  ],
  "meta": {
    "author": { "name": "admin", "tags": ["dev", "ops"] },
    "keywords": ["json", "tool", 42, true, null]
  }
}`

const MAX_HISTORY = 6
const isMobile = useIsMobile()
const fileInputRef = ref<HTMLInputElement | null>(null)

const source = ref('')
const parsed = ref<{ tree: unknown; raw: string } | null>(null)
const error = ref('')
const expandSignal = ref(0)
const collapseSignal = ref(0)
const viewMode = ref<'tree' | 'pretty'>('tree')
const indent = ref(2)
const documentName = ref('未命名.json')
const history = ref<JsonHistoryEntry[]>([])
let activeHistoryId = ''
let pasteSequence = 0
let trackingPaste = false

function parse(text: string) {
  const trimmed = text.trim()
  if (!trimmed) {
    parsed.value = null
    error.value = ''
    return
  }
  try {
    const value = JSON.parse(trimmed)
    parsed.value = { tree: value, raw: JSON.stringify(value, null, indent.value) }
    error.value = ''
  } catch (e) {
    parsed.value = null
    error.value = e instanceof Error ? e.message : String(e)
  }
}

function rememberDocument(name: string, content: string) {
  const entry: JsonHistoryEntry = {
    id: `${Date.now()}-${history.value.length}`,
    name,
    content,
    bytes: new Blob([content]).size,
    createdAt: Date.now(),
  }
  activeHistoryId = entry.id
  history.value = [entry, ...history.value].slice(0, MAX_HISTORY)
}

function onInput() {
  parse(source.value)
  if (trackingPaste && source.value.trim()) {
    rememberDocument(documentName.value, source.value)
    trackingPaste = false
  }
}

function format() {
  if (!parsed.value) {
    parse(source.value)
    if (error.value) {
      window.$message?.error('JSON 无效，无法格式化')
      return
    }
  }
  source.value = JSON.stringify(JSON.parse(source.value), null, indent.value)
  parse(source.value)
}

function minify() {
  if (!source.value.trim()) return
  try {
    source.value = JSON.stringify(JSON.parse(source.value))
    parse(source.value)
  } catch {
    window.$message?.error('JSON 无效，无法压缩')
  }
}

function expandAll() {
  expandSignal.value++
}

function collapseAll() {
  collapseSignal.value++
}

async function copyFormatted() {
  if (!parsed.value) {
    window.$message?.warning('请先输入有效 JSON')
    return
  }
  const text = viewMode.value === 'tree'
    ? parsed.value.raw
    : JSON.stringify(JSON.parse(source.value), null, indent.value)
  try {
    await navigator.clipboard.writeText(text)
    window.$message?.success('已复制格式化结果')
  } catch {
    window.$message?.error('复制失败')
  }
}

function download() {
  if (!parsed.value && !source.value.trim()) {
    window.$message?.warning('无内容可下载')
    return
  }
  const text = parsed.value ? parsed.value.raw : source.value
  const blob = new Blob([text], { type: 'application/json;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = documentName.value
  a.click()
  URL.revokeObjectURL(url)
}

function clearAll() {
  source.value = ''
  parsed.value = null
  error.value = ''
  documentName.value = '未命名.json'
  activeHistoryId = ''
}

function loadExample() {
  source.value = EXAMPLE
  documentName.value = 'stellar-example.json'
  parse(source.value)
  rememberDocument(documentName.value, source.value)
}

function onUpload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  const reader = new FileReader()
  reader.onload = () => {
    source.value = String(reader.result ?? '')
    documentName.value = file.name
    parse(source.value)
    rememberDocument(file.name, source.value)
    if (error.value) window.$message?.error(`解析失败：${error.value}`)
    else window.$message?.success(`已加载 ${file.name}`)
  }
  reader.readAsText(file)
  input.value = ''
}

function openHistory(entry: JsonHistoryEntry) {
  source.value = entry.content
  documentName.value = entry.name
  activeHistoryId = entry.id
  parse(source.value)
}

function onPaste() {
  if (!source.value.trim()) {
    documentName.value = `粘贴内容 ${++pasteSequence}`
    trackingPaste = true
  }
}

const fileSize = computed(() => new Blob([source.value]).size)
const lineCount = computed(() => countJsonLines(source.value))
const prettyText = computed(() => {
  if (!parsed.value) return ''
  return JSON.stringify(JSON.parse(source.value), null, indent.value)
})
const summary = computed(() => parsed.value ? summarizeJson(parsed.value.tree) : null)
const formatState = computed(() => {
  if (!source.value.trim()) return 'empty'
  if (error.value) return 'error'
  return source.value === parsed.value?.raw ? 'formatted' : 'ready'
})

function setViewMode(mode: 'tree' | 'pretty') {
  viewMode.value = mode
}

function setIndent(value: number) {
  indent.value = value
  format()
}
</script>

<template>
  <main
    class="json-workbench grid min-h-0 min-w-0 gap-3 overflow-hidden max-md:h-auto max-md:overflow-visible"
    :class="isMobile ? 'grid-cols-1' : 'grid-cols-[minmax(0,1fr)_13.5rem] grid-rows-[3.25rem_minmax(0,1fr)]'"
  >
    <header
      class="flex min-w-0 items-center justify-between gap-3"
      :class="isMobile ? 'col-span-1' : 'col-span-2'"
    >
      <div class="flex min-w-0 items-center gap-2.5">
        <span class="flex size-9 shrink-0 items-center justify-center rounded-md bg-primary font-mono text-[10px] font-semibold text-primary-foreground">
          JSON
        </span>
        <div class="min-w-0">
          <h1 class="m-0 truncate text-xl font-semibold leading-tight text-foreground">JSON 格式化</h1>
          <p class="m-0 mt-0.5 text-xs text-muted-foreground max-sm:hidden">从左到右，完成整理。</p>
        </div>
      </div>
      <div class="flex min-w-0 shrink-0 items-center gap-1 max-sm:gap-0">
        <Button variant="ghost" size="sm" class="max-sm:px-2" @click="loadExample">
          <component :is="iconMap.play" class="size-3.5" />
          <span class="max-sm:hidden">载入示例</span>
        </Button>
        <input
          ref="fileInputRef"
          id="json-file-input"
          type="file"
          accept=".json,application/json,text/plain"
          class="hidden"
          @change="onUpload"
        />
        <Button variant="ghost" size="sm" class="max-sm:px-2" @click="fileInputRef?.click()">
          <component :is="iconMap.upload" class="size-3.5" />
          <span class="max-sm:hidden">上传文件</span>
        </Button>
        <Button size="sm" class="max-sm:px-2" @click="download">
          <component :is="iconMap.download" class="size-3.5" />
          <span class="max-sm:hidden">下载 JSON</span>
        </Button>
      </div>
    </header>

    <section
      class="flex min-h-0 min-w-0 flex-col rounded-lg border border-solid border-border bg-card shadow-ui"
      :class="isMobile ? 'h-auto overflow-visible' : 'overflow-hidden'"
      aria-label="JSON 工作区"
    >
      <div class="flex min-h-12 shrink-0 flex-wrap items-center justify-between gap-2 border-b border-solid border-border px-3 py-1.5">
        <div class="flex min-w-0 items-center gap-1.5" aria-label="处理流程">
          <span
            class="inline-flex h-7 items-center gap-1.5 rounded-md border border-solid px-2 text-xs"
            :class="formatState !== 'empty' ? 'border-primary/25 bg-accent text-accent-foreground' : 'border-transparent text-muted-foreground'"
          >
            <component :is="iconMap.file" class="size-3.5" />
            <span class="max-lg:hidden">输入</span>
          </span>
          <span class="text-border" aria-hidden="true">→</span>
          <span
            class="inline-flex h-7 items-center gap-1.5 rounded-md border border-solid px-2 text-xs"
            :class="formatState === 'formatted' ? 'border-primary/25 bg-accent text-accent-foreground' : 'border-transparent text-muted-foreground'"
          >
            <component :is="iconMap.json" class="size-3.5" />
            <span class="max-lg:hidden">格式化</span>
          </span>
          <span class="text-border" aria-hidden="true">→</span>
          <span
            class="inline-flex h-7 items-center gap-1.5 rounded-md border border-solid px-2 text-xs"
            :class="parsed ? 'border-primary/25 bg-accent text-accent-foreground' : 'border-transparent text-muted-foreground'"
          >
            <component :is="iconMap.eye" class="size-3.5" />
            <span class="max-lg:hidden">查看</span>
          </span>
        </div>

        <div class="flex min-w-0 items-center gap-1" role="toolbar" aria-label="JSON 操作">
          <Button size="sm" @click="format">
            <component :is="iconMap.json" class="size-3.5" />
            格式化
          </Button>
          <Button variant="ghost" size="sm" class="max-md:hidden" @click="minify">
            <component :is="iconMap.collapse" class="size-3.5" />
            压缩
          </Button>
          <label for="json-indent" class="sr-only">缩进</label>
          <select
            id="json-indent"
            class="ui-focus h-8 rounded-md border border-solid border-input bg-card px-2 text-xs text-foreground"
            :value="indent"
            @change="(e: Event) => setIndent(Number((e.target as HTMLSelectElement).value))"
          >
            <option :value="2">2 空格</option>
            <option :value="4">4 空格</option>
          </select>
          <Button variant="ghost" size="icon" title="复制结果" aria-label="复制结果" @click="copyFormatted">
            <component :is="iconMap.copy" class="size-4" />
          </Button>
          <Button
            variant="ghost"
            size="icon"
            class="text-destructive hover:bg-destructive/10 hover:text-destructive"
            title="清空"
            aria-label="清空"
            @click="clearAll"
          >
            <component :is="iconMap.trash" class="size-4" />
          </Button>
        </div>
      </div>

      <div
        v-if="error"
        role="alert"
        class="flex shrink-0 items-start justify-between gap-3 border-b border-solid border-destructive/30 bg-destructive/10 px-3 py-2 text-xs text-destructive"
      >
        <span class="min-w-0 break-all font-mono">{{ error }}</span>
        <button
          type="button"
          class="ui-focus rounded-sm p-0.5 hover:bg-destructive/10"
          aria-label="关闭错误提示"
          @click="error = ''"
        >
          <component :is="iconMap.close" class="size-3.5" />
        </button>
      </div>

      <div
        :class="isMobile
          ? 'flex flex-none flex-col'
          : 'grid min-h-0 flex-1 grid-cols-[minmax(0,1fr)_1px_minmax(0,1fr)]'"
      >
        <section
          class="flex min-h-0 min-w-0 flex-col"
          :class="isMobile ? 'h-[22rem] shrink-0' : ''"
          aria-label="输入原文"
        >
          <header class="flex h-10 shrink-0 items-center justify-between gap-3 px-3 text-xs font-medium text-muted-foreground">
            <span class="inline-flex items-center gap-1.5">
              <component :is="iconMap.file" class="size-3.5" />
              输入原文
            </span>
            <span class="min-w-0 truncate font-mono text-[10px] font-normal">{{ documentName }}</span>
          </header>
          <textarea
            v-model="source"
            class="ui-scrollbar min-h-0 min-w-0 flex-1 resize-none overflow-auto border-0 bg-transparent px-3 pb-3 font-mono text-xs leading-6 text-foreground outline-none placeholder:text-muted-foreground max-lg:text-[11px]"
            aria-label="JSON 原文"
            spellcheck="false"
            placeholder="粘贴或输入 JSON"
            @input="onInput"
            @paste="onPaste"
          />
          <footer class="flex h-7 shrink-0 items-center justify-between border-t border-solid border-border bg-muted/40 px-3 font-mono text-[10px] text-muted-foreground">
            <span>{{ lineCount }} 行</span>
            <span>{{ fileSize }} B</span>
          </footer>
        </section>

        <div class="relative bg-border max-md:h-px" aria-hidden="true">
          <span
            v-if="!isMobile"
            class="absolute left-1/2 top-1/2 flex size-5 -translate-x-1/2 -translate-y-1/2 items-center justify-center rounded-full border border-solid border-border bg-card text-primary"
          >
            <component :is="iconMap.arrow" class="size-3" />
          </span>
        </div>

        <section
          class="flex min-h-0 min-w-0 flex-col"
          :class="isMobile ? 'h-[24rem] shrink-0' : ''"
          aria-label="格式化结果"
        >
          <header class="flex h-10 shrink-0 items-center justify-between gap-2 px-3 text-xs font-medium text-muted-foreground">
            <span class="inline-flex min-w-0 items-center gap-1.5">
              <component :is="iconMap.tree" class="size-3.5" />
              <span class="truncate">格式化结果</span>
            </span>
            <div class="flex shrink-0 items-center gap-0.5 rounded-md bg-muted p-0.5" role="group" aria-label="视图模式">
              <button
                type="button"
                class="ui-focus inline-flex h-6 items-center gap-1 rounded-sm px-1.5 text-[11px]"
                :class="viewMode === 'pretty' ? 'bg-card text-foreground shadow-sm' : 'text-muted-foreground'"
                :aria-pressed="viewMode === 'pretty'"
                @click="setViewMode('pretty')"
              >
                <component :is="iconMap.log" class="size-3" />
                文本
              </button>
              <button
                type="button"
                class="ui-focus inline-flex h-6 items-center gap-1 rounded-sm px-1.5 text-[11px]"
                :class="viewMode === 'tree' ? 'bg-card text-foreground shadow-sm' : 'text-muted-foreground'"
                :aria-pressed="viewMode === 'tree'"
                @click="setViewMode('tree')"
              >
                <component :is="iconMap.tree" class="size-3" />
                树形
              </button>
            </div>
          </header>

          <div v-if="error" class="flex min-h-0 flex-1 items-center justify-center p-6 text-center text-xs text-destructive">
            JSON 解析失败，请检查语法
          </div>
          <Empty
            v-else-if="!parsed"
            class="m-3 min-h-0 flex-1"
            title="等待输入 JSON"
            description="输入合法 JSON 后，这里会实时显示结果"
          />
          <div v-else-if="viewMode === 'tree'" class="ui-scrollbar min-h-0 flex-1 overflow-auto px-1 py-2">
            <JsonNode
              :value="parsed.tree"
              name=""
              path="$"
              :depth="0"
              :expand-signal="expandSignal"
              :collapse-signal="collapseSignal"
            />
          </div>
          <pre v-else class="ui-scrollbar m-0 min-h-0 flex-1 overflow-auto px-3 pb-3 font-mono text-xs leading-6 text-foreground max-lg:text-[11px]">{{ prettyText }}</pre>
          <footer class="flex h-7 shrink-0 items-center justify-between border-t border-solid border-border bg-muted/40 px-3 font-mono text-[10px]">
            <span v-if="parsed" class="inline-flex items-center gap-1.5 text-success">
              <span class="size-1.5 rounded-full bg-current" />
              JSON 有效
            </span>
            <span v-else-if="error" class="text-destructive">JSON 无效</span>
            <span v-else class="text-muted-foreground">尚未输入</span>
            <span v-if="summary" class="text-muted-foreground">{{ lineCount }} 行 · {{ summary.bytes }} B</span>
          </footer>
        </section>
      </div>
    </section>

    <aside class="flex min-h-0 min-w-0 flex-col gap-2.5 max-md:grid max-md:grid-cols-2" aria-label="文档摘要">
      <section class="overflow-hidden rounded-lg border border-solid border-border bg-card">
        <header class="flex h-9 items-center justify-between border-b border-solid border-border px-3 text-[11px] font-medium text-muted-foreground">
          当前文档
          <component :is="iconMap.file" class="size-3.5" />
        </header>
        <div v-if="summary" class="px-3 pb-3 pt-3">
          <div class="flex items-baseline gap-1.5">
            <strong class="font-mono text-2xl font-medium leading-none text-foreground">{{ fileSize }}</strong>
            <span class="text-[10px] text-muted-foreground">字节</span>
          </div>
          <div class="mt-3 space-y-1.5 font-mono text-[10px] text-muted-foreground">
            <div class="flex justify-between border-t border-solid border-border pt-1.5">
              <span>顶层字段</span><strong class="font-medium text-foreground">{{ summary.topLevelFields }}</strong>
            </div>
            <div class="flex justify-between border-t border-solid border-border pt-1.5">
              <span>最大深度</span><strong class="font-medium text-foreground">{{ summary.maxDepth }}</strong>
            </div>
            <div class="flex justify-between border-t border-solid border-border pt-1.5">
              <span>数组元素</span><strong class="font-medium text-foreground">{{ summary.arrayElements }}</strong>
            </div>
          </div>
        </div>
        <div v-else class="px-3 py-5 text-xs text-muted-foreground">等待有效 JSON</div>
      </section>

      <section class="overflow-hidden rounded-lg border border-solid border-border bg-card">
        <header class="flex h-9 items-center justify-between border-b border-solid border-border px-3 text-[11px] font-medium text-muted-foreground">
          值类型
          <component :is="iconMap.tree" class="size-3.5" />
        </header>
        <div v-if="summary?.typeCounts.length" class="space-y-1 py-2">
          <div
            v-for="item in summary.typeCounts"
            :key="item.type"
            class="grid h-6 grid-cols-[3.25rem_minmax(0,1fr)_1.5rem] items-center gap-1.5 px-3 font-mono text-[10px] text-muted-foreground"
          >
            <span>{{ item.type }}</span>
            <span class="h-1 overflow-hidden rounded-full bg-muted">
              <span class="block h-full rounded-full bg-primary" :style="{ width: `${item.percent}%` }" />
            </span>
            <strong class="text-right font-medium text-foreground">{{ item.count }}</strong>
          </div>
        </div>
        <div v-else class="px-3 py-5 text-xs text-muted-foreground">暂无类型数据</div>
      </section>

      <section class="flex min-h-0 flex-1 flex-col overflow-hidden rounded-lg border border-solid border-border bg-card">
        <header class="flex h-9 shrink-0 items-center justify-between border-b border-solid border-border px-3 text-[11px] font-medium text-muted-foreground">
          本次处理
          <component :is="iconMap.timer" class="size-3.5" />
        </header>
        <div v-if="history.length" class="ui-scrollbar min-h-0 flex-1 overflow-auto p-1.5">
          <button
            v-for="entry in history"
            :key="entry.id"
            type="button"
            class="ui-focus flex w-full min-w-0 items-center gap-2 rounded-md px-1.5 py-2 text-left"
            :class="entry.id === activeHistoryId ? 'bg-accent text-accent-foreground' : 'text-muted-foreground hover:bg-muted hover:text-foreground'"
            @click="openHistory(entry)"
          >
            <span class="flex size-6 shrink-0 items-center justify-center rounded-sm bg-muted">
              <component :is="iconMap.file" class="size-3" />
            </span>
            <span class="min-w-0 flex-1">
              <strong class="block truncate text-[11px] font-medium">{{ entry.name }}</strong>
              <span class="mt-0.5 block truncate font-mono text-[9px]">{{ entry.bytes }} B</span>
            </span>
          </button>
        </div>
        <div v-else class="px-3 py-5 text-xs leading-5 text-muted-foreground">上传、载入示例或粘贴内容后，会显示在这里。</div>
      </section>

      <details class="shrink-0 overflow-hidden rounded-lg border border-solid border-border bg-card text-xs text-muted-foreground">
        <summary class="ui-focus flex h-9 cursor-pointer list-none items-center justify-between px-3 font-medium">
          更多操作
          <component :is="iconMap.chevronDown" class="size-3.5" />
        </summary>
        <div class="flex flex-wrap gap-1.5 border-t border-solid border-border p-2">
          <Button variant="ghost" size="sm" @click="expandAll">展开全部</Button>
          <Button variant="ghost" size="sm" @click="collapseAll">折叠全部</Button>
        </div>
      </details>
    </aside>
  </main>
</template>

<style scoped>
.json-workbench {
  height: 100%;
  min-height: 0;
}

@media (max-width: 768px) {
  .json-workbench {
    height: auto;
  }
}
</style>
