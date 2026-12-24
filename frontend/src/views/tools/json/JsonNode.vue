<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { iconMap } from '@/utils/icons'

const props = defineProps<{
  value: unknown
  name: string
  path: string
  depth: number
  expandSignal: number
  collapseSignal: number
}>()

const isContainer = computed(() => {
  const v = props.value
  return v !== null && typeof v === 'object'
})

const isArray = computed(() => Array.isArray(props.value))

const collapsed = ref(props.depth >= 2)

watch(
  () => props.expandSignal,
  () => {
    if (!isContainer.value) return
    collapsed.value = props.depth >= 2
  },
)
watch(
  () => props.collapseSignal,
  () => {
    collapsed.value = true
  },
)

const entries = computed(() => {
  const v = props.value as Record<string | number, unknown>
  if (Array.isArray(v)) return v.map((item, i) => ({ key: String(i), value: item }))
  return Object.entries(v).map(([k, val]) => ({ key: k, value: val }))
})

const sizeLabel = computed(() => {
  const v = props.value as { length?: number } | Record<string, unknown>
  if (Array.isArray(v)) return `[${v.length}]`
  return `{${Object.keys(v).length}}`
})

const typeOf = computed(() => {
  const v = props.value
  if (v === null) return 'null'
  return Array.isArray(v) ? 'array' : typeof v
})

const primitiveText = computed(() => {
  const v = props.value
  if (v === null) return 'null'
  if (typeof v === 'string') return `"${v}"`
  return String(v)
})

const truncated = computed(() => {
  const t = primitiveText.value
  return t.length > 200 ? `${t.slice(0, 200)}…` : t
})

const typeClass = computed(() => {
  const classes: Record<string, string> = {
    string: 'text-[var(--code-string)]',
    number: 'font-semibold text-[var(--code-number)]',
    boolean: 'font-semibold text-[var(--code-boolean)]',
    null: 'italic text-[var(--code-null)]',
  }
  return classes[typeOf.value] ?? 'text-[var(--json-other)]'
})

const copyAction = ref<'value' | 'pair' | 'key' | ''>('')
let copyTimer: ReturnType<typeof setTimeout> | null = null

function flash(kind: 'value' | 'pair' | 'key') {
  copyAction.value = kind
  if (copyTimer) clearTimeout(copyTimer)
  copyTimer = setTimeout(() => (copyAction.value = ''), 1200)
}

async function doCopy(text: string, kind: 'value' | 'pair' | 'key') {
  try {
    await navigator.clipboard.writeText(text)
    flash(kind)
  } catch {
    window.$message?.error('复制失败')
  }
}

function copyValue() {
  const v = props.value
  doCopy(typeof v === 'string' ? v : JSON.stringify(v, null, 2), 'value')
}

function copyPair() {
  const key = JSON.stringify(String(props.name))
  const val = JSON.stringify(props.value)
  doCopy(`${key}:${val}`, 'pair')
}

function copyKey() {
  doCopy(String(props.name), 'key')
}

function toggle() {
  if (isContainer.value) collapsed.value = !collapsed.value
}

onBeforeUnmount(() => {
  if (copyTimer) clearTimeout(copyTimer)
})
</script>

<template>
  <div class="font-mono text-sm leading-7">
    <div
      class="group flex min-h-6 items-baseline gap-1 rounded-sm px-2 hover:bg-[var(--code-row-hover)]"
      :title="path"
    >
      <button
        v-if="isContainer"
        type="button"
        class="ui-focus inline-flex self-center rounded-sm text-[var(--code-punct)]"
        :aria-label="collapsed ? '展开节点' : '折叠节点'"
        :aria-expanded="!collapsed"
        @click.stop="toggle"
      >
        <component :is="iconMap.arrowDown" v-if="!collapsed" class="size-3.5" />
        <component :is="iconMap.arrow" v-else class="size-3.5 rotate-90 motion-reduce:transform-none" />
      </button>
      <span v-else class="inline-block size-3.5 shrink-0" aria-hidden="true" />
      <span v-if="name" :class="isArray ? 'font-normal text-[var(--code-array-key)]' : 'font-semibold text-[var(--code-key)]'">
        {{ name }}<span class="text-[var(--code-punct)]">:</span>
      </span>
      <span v-if="!isContainer" :class="typeClass" class="select-text whitespace-pre-wrap break-all">{{ truncated }}</span>
      <template v-else-if="collapsed">
        <span class="text-[var(--code-punct)]">…</span>
        <span class="ml-0.5 text-xs text-[var(--code-array-key)]">{{ sizeLabel }}</span>
      </template>

      <span class="ml-2 inline-flex items-center gap-0.5 self-center opacity-0 transition-opacity duration-ui group-focus-within:opacity-100 group-hover:opacity-100 motion-reduce:transition-none">
        <button
          type="button"
          class="ui-focus inline-flex size-4.5 items-center justify-center rounded-sm text-[var(--code-punct)] hover:bg-[var(--code-row-hover)] hover:text-[var(--code-accent)]"
          :title="copyAction === 'value' ? '已复制' : '复制值'"
          :aria-label="copyAction === 'value' ? '已复制值' : '复制值'"
          @click.stop="copyValue"
        >
          <component :is="copyAction === 'value' ? iconMap.checkmark : iconMap.copy" class="size-3.5" />
        </button>
        <button
          v-if="name && !isArray"
          type="button"
          class="ui-focus inline-flex size-4.5 items-center justify-center rounded-sm text-[var(--code-punct)] hover:bg-[var(--code-row-hover)] hover:text-[var(--code-accent)]"
          :title="copyAction === 'pair' ? '已复制' : '复制键+值'"
          :aria-label="copyAction === 'pair' ? '已复制键和值' : '复制键和值'"
          @click.stop="copyPair"
        >
          <component :is="copyAction === 'pair' ? iconMap.checkmark : iconMap.log" class="size-3.5" />
        </button>
        <button
          v-if="name"
          type="button"
          class="ui-focus inline-flex size-4.5 items-center justify-center rounded-sm text-[var(--code-punct)] hover:bg-[var(--code-row-hover)] hover:text-[var(--code-accent)]"
          :title="copyAction === 'key' ? '已复制' : '复制键名'"
          :aria-label="copyAction === 'key' ? '已复制键名' : '复制键名'"
          @click.stop="copyKey"
        >
          <component :is="copyAction === 'key' ? iconMap.checkmark : iconMap.key" class="size-3.5" />
        </button>
      </span>
    </div>
    <div
      v-if="isContainer && !collapsed"
      class="ml-0.5 border-l border-dashed border-[var(--code-punct)] pl-3"
    >
      <JsonNode
        v-for="item in entries"
        :key="item.key"
        :value="item.value"
        :name="item.key"
        :path="`${path}.${item.key}`"
        :depth="depth + 1"
        :expand-signal="expandSignal"
        :collapse-signal="collapseSignal"
      />
      <div class="px-2 text-[var(--code-punct)]">{{ isArray ? ']' : '}' }}</div>
    </div>
  </div>
</template>
