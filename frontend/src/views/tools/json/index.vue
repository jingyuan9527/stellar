<script setup lang="ts">
import { computed, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import { iconMap } from '@/utils/icons'
import JsonNode from './JsonNode.vue'

const fileInputRef = ref<HTMLInputElement | null>(null)

const source = ref('')
const parsed = ref<{ tree: unknown; raw: string } | null>(null)
const error = ref('')
const expandSignal = ref(0)
const collapseSignal = ref(0)
const viewMode = ref<'tree' | 'pretty'>('tree')
const indent = ref(2)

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

function parse(text: string) {
  const trimmed = text.trim()
  if (!trimmed) {
    parsed.value = null
    error.value = ''
    return
  }
  try {
    parsed.value = { tree: JSON.parse(trimmed), raw: JSON.stringify(JSON.parse(trimmed), null, indent.value) }
    error.value = ''
  } catch (e) {
    parsed.value = null
    error.value = e instanceof Error ? e.message : String(e)
  }
}

function onInput() {
  parse(source.value)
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
  } catch (e) {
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
  const text = viewMode.value === 'tree' ? parsed.value.raw : JSON.stringify(JSON.parse(source.value), null, indent.value)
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
  a.download = 'data.json'
  a.click()
  URL.revokeObjectURL(url)
}

function clearAll() {
  source.value = ''
  parsed.value = null
  error.value = ''
}

function loadExample() {
  source.value = EXAMPLE
  parse(source.value)
}

function onUpload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  const reader = new FileReader()
  reader.onload = () => {
    source.value = String(reader.result ?? '')
    parse(source.value)
    if (error.value) window.$message?.error(`解析失败：${error.value}`)
    else window.$message?.success(`已加载 ${file.name}`)
  }
  reader.readAsText(file)
  input.value = ''
}

const fileSize = computed(() => new Blob([source.value]).size)
const prettyText = computed(() => {
  if (!parsed.value) return ''
  return JSON.stringify(JSON.parse(source.value), null, indent.value)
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
  <main class="flex h-[var(--content-height)] min-h-[30rem] min-w-0 flex-col gap-4">
    <div class="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-solid border-border bg-card p-2.5">
      <div class="flex flex-wrap items-center gap-1.5" role="toolbar" aria-label="JSON 操作">
        <Button size="sm" @click="format">格式化</Button>
        <Button size="sm" variant="outline" @click="minify">压缩</Button>
        <Button size="sm" variant="outline" @click="expandAll">展开全部</Button>
        <Button size="sm" variant="outline" @click="collapseAll">折叠全部</Button>
        <Button size="sm" variant="ghost" @click="loadExample">示例</Button>
        <input
          ref="fileInputRef"
          id="json-file-input"
          type="file"
          accept=".json,application/json,text/plain"
          class="hidden"
          @change="onUpload"
        />
        <Button size="sm" variant="ghost" @click="fileInputRef?.click()">上传文件</Button>
        <Button size="sm" variant="ghost" @click="copyFormatted">复制结果</Button>
        <Button size="sm" variant="ghost" @click="download">下载</Button>
        <Button size="sm" variant="ghost" class="text-destructive hover:bg-destructive/10 hover:text-destructive" @click="clearAll">
          清空
        </Button>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <div class="flex rounded-md bg-muted p-0.5 text-xs" role="group" aria-label="视图模式">
          <button
            type="button"
            class="ui-focus rounded-sm px-2 py-1"
            :class="viewMode === 'tree' ? 'bg-card font-medium text-foreground shadow-sm' : 'text-muted-foreground'"
            :aria-pressed="viewMode === 'tree'"
            @click="setViewMode('tree')"
          >树形视图</button>
          <button
            type="button"
            class="ui-focus rounded-sm px-2 py-1"
            :class="viewMode === 'pretty' ? 'bg-card font-medium text-foreground shadow-sm' : 'text-muted-foreground'"
            :aria-pressed="viewMode === 'pretty'"
            @click="setViewMode('pretty')"
          >格式化文本</button>
        </div>
        <div class="flex items-center gap-1 text-xs text-muted-foreground">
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
          <Badge v-if="parsed" variant="success">{{ fileSize }} B</Badge>
          <Badge v-if="parsed" variant="secondary">{{ Array.isArray(parsed.tree) ? 'Array' : 'Object' }}</Badge>
        </div>
      </div>
    </div>

    <div
      v-if="error"
      role="alert"
      class="flex items-start justify-between gap-3 rounded-md border border-solid border-destructive/40 bg-destructive/10 px-3 py-2 text-sm text-destructive"
    >
      <span class="min-w-0 break-all font-mono">{{ error }}</span>
      <button
        type="button"
        class="ui-focus rounded-sm p-0.5 hover:bg-destructive/10"
        aria-label="关闭错误提示"
        @click="error = ''"
      >
        <component :is="iconMap.close" class="size-4" />
      </button>
    </div>

    <div class="grid min-h-0 flex-1 gap-3 max-md:grid-rows-[20rem_26rem] md:grid-cols-2">
      <section class="flex min-h-0 min-w-0 flex-col overflow-hidden rounded-lg border border-solid border-border bg-card">
        <h2 class="m-0 shrink-0 border-b border-solid border-border px-3 py-2 text-xs font-medium text-muted-foreground">原文编辑</h2>
        <textarea
          v-model="source"
          class="min-h-0 flex-1 resize-none border-0 bg-transparent p-3 font-mono text-sm leading-7 text-foreground outline-none placeholder:text-muted-foreground"
          aria-label="JSON 原文"
          spellcheck="false"
          placeholder="在此粘贴或输入 JSON，右侧会实时解析展示树形结构"
          @input="onInput"
        />
      </section>

      <section class="flex min-h-0 min-w-0 flex-col overflow-hidden rounded-lg border border-solid border-border bg-card">
        <h2 class="m-0 shrink-0 border-b border-solid border-border px-3 py-2 text-xs font-medium text-muted-foreground">解析结果</h2>
        <div v-if="error" class="flex flex-1 items-center justify-center p-6 text-center text-sm text-destructive">
          JSON 解析失败，请检查语法
        </div>
        <Empty
          v-else-if="!parsed"
          class="m-4 flex-1"
          title="等待输入 JSON"
          description="输入合法 JSON 后，此处展示可折叠的树形结构"
        />
        <div v-else-if="viewMode === 'tree'" class="ui-scrollbar min-h-0 flex-1 overflow-auto px-1 py-2">
          <JsonNode
            :value="parsed.tree"
            name=""
            :path="'$'"
            :depth="0"
            :expand-signal="expandSignal"
            :collapse-signal="collapseSignal"
          />
        </div>
        <pre v-else class="ui-scrollbar m-0 min-h-0 flex-1 overflow-auto p-3 font-mono text-sm leading-7 text-foreground">{{ prettyText }}</pre>
      </section>
    </div>
  </main>
</template>
