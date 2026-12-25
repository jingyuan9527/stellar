<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import DropdownMenu, { type MenuItem } from '@/components/ui/dropdown-menu/DropdownMenu.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select, { type SelectOption } from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import {
  pullMemos, tagMemos, pushMemosTags,
  getMemosPage, getMemosStats, getLatestMemosSyncLog,
  rebuildMemosRag, getMemosRagStatus,
  updateMemosNoteContent, getMemosConflicts, resolveMemosConflicts, applyMemosNoteRemote,
} from '@/api/memos'
import { getAiModelsByType } from '@/api/ai'
import type {
  MemosNote, MemosStats, MemosSyncLog, AiModel,
  MemosConflictResolveItem, MemosResolveDirection,
} from '@/types/api'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import SyncLogDrawer from './components/SyncLogDrawer.vue'
import MemosSettingsDrawer from './components/MemosSettingsDrawer.vue'
import { formatDuration, relativeTime, syncStatusMeta, syncTriggerLabel } from './memosSyncFormat'
import { MEMOS_DEFAULT_PAGE_SIZE, memoPreviewText, syncAttentionTagsOf } from './memosList'

const isMobile = useIsMobile()
const drawerWidth = computed(() => (isMobile.value ? '100%' : 660))

// 详情原文 Markdown 渲染：统一走 utils/markdown（sanitize 白名单净化，防外部内容 XSS）

/** 内容预览是否含图片/链接（Memos 笔记常见 ![图] 或裸 URL） */
function hasContentImage(content: string) {
  return content.includes('![')
}
function hasContentLink(content: string) {
  return /https?:\/\//.test(content)
}

/** 复制笔记 Markdown 原文（列表与详情抽屉共用） */
async function copyMemoContent(content: string) {
  try {
    await navigator.clipboard.writeText(content)
    window.$message?.success('已复制笔记原文')
  } catch {
    window.$message?.error('复制失败')
  }
}

// ===== 同步状态（定时/手动「立即同步」记录，保留最近 3 天） =====
function openSyncLogDrawer() {
  syncLogDrawerShow.value = true
}


const latestSync = ref<MemosSyncLog | null>(null)
const syncLogDrawerShow = ref(false)

const syncSummaryText = computed(() => {
  const sync = latestSync.value
  if (!sync) return '暂无同步记录'
  const label = syncStatusMeta[sync.status]?.label ?? sync.status
  return `${label} · ${relativeTime(sync.createTime)}`
})

const syncStatusDotClass = computed(() => {
  const type = latestSync.value ? syncStatusMeta[latestSync.value.status]?.type : undefined
  if (type === 'success') return 'bg-success'
  if (type === 'warning') return 'bg-warning'
  if (type === 'error') return 'bg-destructive'
  return 'bg-muted-foreground'
})


/** 相对时间（x分钟/小时前），超过 24h 回退完整时间 */
async function loadLatestSync() {
  try {
    latestSync.value = await getLatestMemosSyncLog()
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 动作按钮 =====

const pulling = ref(false)
const tagging = ref(false)
const pushing = ref(false)
const rebuilding = ref(false)

// 设置抽屉 / AI 打标签弹窗
const settingShow = ref(false)
const tagShow = ref(false)

function openTagModal() {
  if (!checkedKeys.value.length) return
  tagShow.value = true
}

async function confirmTag() {
  tagShow.value = false
  await handleTag()
}

async function handlePull() {
  pulling.value = true
  try {
    const r = await pullMemos()
    const base = `同步完成：新增 ${r.created}，更新 ${r.updated}，标记删除 ${r.markedDeleted}`
    if (r.conflicts > 0) {
      window.$message?.warning(`${base}，冲突 ${r.conflicts} 条待处理`)
    } else {
      window.$message?.success(`${base}，失败 ${r.errors}`)
    }
    await Promise.all([loadData(), loadStats(), loadLatestSync()])
    // 有冲突 → 弹出裁决弹窗，逐条/批量选方向后执行
    if (r.conflicts > 0) {
      await openConflictModal()
    }
  } finally {
    pulling.value = false
  }
}

// ===== 冲突裁决（双向变更：本地编辑未同步 且 远端有更新）=====

interface ConflictRow {
  note: MemosNote
  direction: MemosResolveDirection | null
}

const conflictShow = ref(false)
const conflictLoading = ref(false)
const conflictResolving = ref(false)
const conflictRows = ref<ConflictRow[]>([])

/** 未选择方向的条数（全部选完才允许提交） */
const conflictUnresolved = computed(() => conflictRows.value.filter((r) => !r.direction).length)

async function openConflictModal() {
  conflictShow.value = true
  conflictLoading.value = true
  try {
    const notes = await getMemosConflicts()
    conflictRows.value = notes.map((note) => ({ note, direction: null }))
  } finally {
    conflictLoading.value = false
  }
}

function setAllDirections(direction: MemosResolveDirection) {
  conflictRows.value.forEach((r) => (r.direction = direction))
}

const directionOptions: SelectOption[] = [
  { label: '以本地为准（写回覆盖远端）', value: 'local' },
  { label: '以远端为准（远端覆盖本地）', value: 'remote' },
]

function conflictDirection(row: ConflictRow, value: string | undefined) {
  row.direction = value === 'local' || value === 'remote' ? value : null
}

async function confirmResolve() {
  const items: MemosConflictResolveItem[] = conflictRows.value
    .filter((r) => r.direction)
    .map((r) => ({ id: r.note.id, direction: r.direction as MemosResolveDirection }))
  if (!items.length) return
  conflictResolving.value = true
  try {
    const r = await resolveMemosConflicts(items)
    window.$message?.success(`冲突处理完成：成功 ${r.success}，跳过 ${r.skipped}，失败 ${r.failed}`)
    conflictShow.value = false
    await Promise.all([loadData(), loadStats()])
  } finally {
    conflictResolving.value = false
  }
}

async function handleTag() {
  if (!checkedKeys.value.length) return
  tagging.value = true
  try {
    const r = await tagMemos(checkedKeys.value, selectedModelId.value || undefined)
    const parts = [`打标成功 ${r.success}`]
    if (r.pushSuccess) parts.push(`自动写回 ${r.pushSuccess}`)
    if (r.pushFailed) parts.push(`写回失败 ${r.pushFailed}（可稍后手动重试）`)
    if (r.failed) parts.push(`打标失败 ${r.failed}`)
    if (r.skipped) parts.push(`跳过 ${r.skipped}`)
    window.$message?.success(`打标签完成：${parts.join('，')}`)
    checkedKeys.value = []
    await Promise.all([loadData(), loadStats()])
  } finally {
    tagging.value = false
  }
}

// ===== AI 模型选择（供应商 → 模型 联动） =====

const textModels = ref<AiModel[]>([])
const selectedProviderId = ref<number | null>(null)
const selectedModelId = ref<number | null>(null)
const modelLoading = ref(false)

const providerOptions = computed<SelectOption[]>(() => {
  const seen = new Map<number, string>()
  for (const m of textModels.value) {
    if (!seen.has(m.providerId)) seen.set(m.providerId, m.providerName || `供应商#${m.providerId}`)
  }
  return [...seen.entries()].map(([id, label]) => ({ label, value: String(id) }))
})

const modelOptions = computed<SelectOption[]>(() =>
  textModels.value
    .filter((m) => m.providerId === selectedProviderId.value)
    .map((m) => ({ label: m.isDefault === 1 ? `${m.model}（默认）` : m.model, value: String(m.id) })),
)

const selectedProvider = computed({
  get: () => selectedProviderId.value === null ? undefined : String(selectedProviderId.value),
  set: (value: string | undefined) => {
    selectedProviderId.value = value ? Number(value) : null
    handleProviderChange()
  },
})

const selectedModel = computed({
  get: () => selectedModelId.value === null ? undefined : String(selectedModelId.value),
  set: (value: string | undefined) => {
    selectedModelId.value = value ? Number(value) : null
  },
})

async function loadTextModels() {
  modelLoading.value = true
  try {
    textModels.value = await getAiModelsByType('TEXT')
    const def = textModels.value.find((m) => m.isDefault === 1) ?? textModels.value[0]
    if (def) {
      selectedProviderId.value = def.providerId
      selectedModelId.value = def.id
    } else {
      selectedProviderId.value = null
      selectedModelId.value = null
    }
  } finally {
    modelLoading.value = false
  }
}

function handleProviderChange() {
  const first = textModels.value.find((m) => m.providerId === selectedProviderId.value)
  selectedModelId.value = first?.id ?? null
}

async function handlePushTags() {
  pushing.value = true
  try {
    const r = await pushMemosTags()
    window.$message?.success(`写回完成：成功 ${r.success}，跳过 ${r.skipped}，失败 ${r.failed}`)
    await Promise.all([loadData(), loadStats()])
  } finally {
    pushing.value = false
  }
}

async function handleRebuildRag() {
  rebuilding.value = true
  try {
    const r = await rebuildMemosRag()
    window.$message?.success(`重建完成：处理 ${r.processed}，成功 ${r.success}，失败 ${r.failed}`)
    await loadRagStatus()
  } finally {
    rebuilding.value = false
  }
}

// ===== 更多操作（下拉） =====

const moreOptions = computed<MenuItem[]>(() => [
  { label: '同步记录', value: 'sync-log' },
  { label: '同步标签到 Memos', value: 'push', disabled: pushing.value },
  {
    label: ragStatus.value
      ? `重建 RAG 索引 (${ragStatus.value.embedded}/${ragStatus.value.total})`
      : '重建 RAG 索引',
    value: 'rebuild',
    disabled: rebuilding.value,
  },
])

function handleMoreSelect(item: MenuItem) {
  const key = item.value
  if (key === 'sync-log') openSyncLogDrawer()
  else if (key === 'push') void handlePushTags()
  else if (key === 'rebuild') void handleRebuildRag()
}

// ===== RAG 索引状态（是否已构建：已向量化数/总数 + 上次全量重建时间）=====

const ragStatus = ref<{ total: number; embedded: number; pending: number; lastRebuildAt: string } | null>(null)

const ragStatusHint = computed(() => {
  const status = ragStatus.value
  if (!status) return ''
  return status.lastRebuildAt ? `上次重建 ${formatTime(status.lastRebuildAt)}` : '尚未执行全量重建'
})

async function loadRagStatus() {
  try {
    ragStatus.value = await getMemosRagStatus()
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 统计 =====

const stats = ref<MemosStats>({ total: 0, active: 0, deleted: 0, untagged: 0, pendingPush: 0, conflicts: 0 })

async function loadStats() {
  stats.value = await getMemosStats()
}

// ===== 列表 =====

const query = reactive({
  keyword: '',
  remoteDeleted: -1 as number,
  pageNum: 1,
  pageSize: MEMOS_DEFAULT_PAGE_SIZE,
})

const loading = ref(false)
const loadError = ref(false)
const tableData = ref<MemosNote[]>([])
const total = ref(0)
const checkedKeys = ref<number[]>([])

const deletedOptions: SelectOption[] = [
  { label: '全部', value: '-1' },
  { label: '存活', value: '0' },
  { label: '远端已删', value: '1' },
]

const deletedFilter = computed({
  get: () => String(query.remoteDeleted),
  set: (value: string | undefined) => {
    query.remoteDeleted = value === undefined ? -1 : Number(value)
  },
})
const isFiltered = computed(() => Boolean(query.keyword.trim()) || query.remoteDeleted !== -1)

function handleFilterChange(value: string | undefined) {
  deletedFilter.value = value
  handleSearch()
}

function escapeRegExp(s: string) {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

/** 命中关键词切成 {text, hit} 段；无关键词时不命中任何段 */
function splitHighlight(text: string, keyword: string) {
  const words = keyword.trim().split(/[\s,，、;；]+/).filter(Boolean)
  if (!words.length) return [{ text, hit: false }]
  const pattern = new RegExp(`(${words.map(escapeRegExp).join('|')})`, 'gi')
  return text.split(pattern).map((part) => ({
    text: part,
    hit: words.some((w) => part.toLowerCase() === w.toLowerCase()),
  }))
}

/** 同步状态标签对（状态级冲突/本地编辑 + 写回级已同步/待写回）：列表与详情抽屉共用 */
interface SyncTagDesc {
  label: string
  type: 'success' | 'warning' | 'error'
}
function syncTagsOf(row: MemosNote): SyncTagDesc[] {
  const tags: SyncTagDesc[] = []
  if (row.conflict === 1) tags.push({ label: '冲突', type: 'error' })
  if (row.localEdited === 1) tags.push({ label: '本地编辑', type: 'warning' })
  tags.push({ label: row.tagsSynced === 1 ? '已同步' : '待写回', type: row.tagsSynced === 1 ? 'success' : 'warning' })
  return tags
}

function badgeVariant(type: SyncTagDesc['type']): 'success' | 'warning' | 'destructive' {
  return type === 'error' ? 'destructive' : type
}

/** 是否存在本地与远端的分歧（待写回标签/本地编辑/冲突），有才展示「以远端为准」 */
function hasLocalDivergence(row: MemosNote) {
  return row.tagsSynced !== 1 || row.conflict === 1 || row.localEdited === 1
}

const applyingRemoteId = ref<number | null>(null)

/** 单条以远端为准：丢弃全部本地标签与未同步编辑，用远端最新覆盖该条 */
async function handleApplyRemote(row: MemosNote) {
  applyingRemoteId.value = row.id
  try {
    const fresh = await applyMemosNoteRemote(row.id)
    window.$message?.success('已以远端最新覆盖该笔记')
    const idx = tableData.value.findIndex((n) => n.id === row.id)
    if (idx >= 0) tableData.value[idx] = fresh
    // 详情抽屉开着时同步刷新
    if (current.value?.id === row.id) current.value = fresh
    await loadStats()
  } finally {
    applyingRemoteId.value = null
  }
}

const remoteConfirm = ref<MemosNote | null>(null)

function requestApplyRemote(row: MemosNote) {
  remoteConfirm.value = row
}

async function confirmApplyRemote() {
  const row = remoteConfirm.value
  remoteConfirm.value = null
  if (row) await handleApplyRemote(row)
}

function toggleAllRows(checked: boolean) {
  const pageIds = tableData.value.map((row) => row.id)
  checkedKeys.value = checked
    ? [...new Set([...checkedKeys.value, ...pageIds])]
    : checkedKeys.value.filter((id) => !pageIds.includes(id))
}

const allRowsChecked = computed(() =>
  tableData.value.length > 0 && tableData.value.every((row) => checkedKeys.value.includes(row.id)),
)

/** 移动端卡片勾选（AI 打标签用） */
function toggleCheck(id: number, checked: boolean) {
  if (checked) {
    if (!checkedKeys.value.includes(id)) checkedKeys.value.push(id)
  } else {
    checkedKeys.value = checkedKeys.value.filter((k) => k !== id)
  }
}

const pagination = usePagedTable(loadData, { query })

let requestSeq = 0
let searchTimer: ReturnType<typeof setTimeout> | null = null

async function loadData() {
  const seq = ++requestSeq
  loading.value = true
  try {
    const r = await getMemosPage({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      remoteDeleted: query.remoteDeleted === -1 ? undefined : query.remoteDeleted,
    })
    if (seq === requestSeq) {
      tableData.value = r.records
      total.value = r.total
      pagination.itemCount = r.total
      loadError.value = false
    }
  } catch {
    if (seq === requestSeq) loadError.value = true
  } finally {
    if (seq === requestSeq) loading.value = false
  }
}

function handleSearch() {
  if (searchTimer) {
    clearTimeout(searchTimer)
    searchTimer = null
  }
  query.pageNum = 1
  pagination.page = 1
  loadData()
}

watch(() => query.keyword, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(handleSearch, 300)
})

// ===== 详情抽屉 =====

const drawerOpen = ref(false)
const current = ref<MemosNote | null>(null)

// 本地编辑正文：仅更新本地备份，远端也有变更时下次同步转冲突裁决
const editing = ref(false)
const editContent = ref('')
const editError = ref('')
const savingContent = ref(false)

function viewDetail(row: MemosNote) {
  current.value = row
  editing.value = false
  drawerOpen.value = true
}

function startEdit() {
  if (!current.value) return
  editContent.value = current.value.content
  editError.value = ''
  editing.value = true
}

async function saveEdit() {
  if (!current.value) return
  if (!editContent.value.trim()) {
    editError.value = '正文不能为空'
    return
  }
  editError.value = ''
  savingContent.value = true
  try {
    await updateMemosNoteContent(current.value.id, editContent.value)
    window.$message?.success('已保存，本地版本待同步到远端')
    editing.value = false
    await loadData()
    // 从刷新后的列表取回最新状态（localEdited 等）
    const fresh = tableData.value.find((n) => n.id === current.value?.id)
    if (fresh) current.value = fresh
  } finally {
    savingContent.value = false
  }
}

const tagDialogOpen = computed({
  get: () => tagShow.value,
  set: (value: boolean) => {
    tagShow.value = value
  },
})

const conflictDialogOpen = computed({
  get: () => conflictShow.value,
  set: (value: boolean) => {
    conflictShow.value = value
  },
})

onMounted(() => {
  loadData()
  loadStats()
  loadTextModels()
  loadRagStatus()
  loadLatestSync()
  startWebhookPolling()
})

// Webhook 实时入库后页面无推送，退而求其次：页面可见时每 30s 轻量轮询统计与同步状态，
// 避免用户停留页面时数据停留在旧快照（表格明细仍走手动查询）
let pollTimer: ReturnType<typeof setInterval> | null = null
function startWebhookPolling() {
  pollTimer = setInterval(() => {
    if (document.visibilityState !== 'visible') return
    loadStats()
    loadLatestSync()
  }, 30_000)
}
onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
  if (searchTimer) clearTimeout(searchTimer)
})
</script>

<!-- 单一根节点：多个根会卡死 BasicLayout 的 Transition out-in（leave 过渡无法落根元素，新组件永不挂载） -->
<template>
  <div class="memos-root">
    <div class="memos-page">
      <header class="memos-pagebar">
        <div class="min-w-0">
          <div class="flex items-baseline gap-2.5">
            <p class="m-0 text-xs font-semibold text-primary">备忘同步</p>
            <h1 class="m-0 text-2xl font-semibold leading-tight tracking-[-0.025em] text-foreground">Memos</h1>
          </div>
          <p class="memo-description mb-0 mt-1 text-xs leading-5 text-muted-foreground">
            把散落的笔记备份下来，也可以继续标注、编辑和写回。
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-1.5">
          <button
            v-if="latestSync"
            type="button"
            class="ui-focus hidden items-center gap-1.5 rounded-sm bg-transparent px-1 text-xs text-muted-foreground transition-colors duration-ui hover:text-foreground sm:inline-flex"
            title="查看同步记录"
            @click="openSyncLogDrawer"
          >
            <span class="size-1.5 rounded-full" :class="syncStatusDotClass" aria-hidden="true" />
            {{ syncSummaryText }}
          </button>
          <Button :disabled="pulling" :aria-busy="pulling" aria-label="立即同步" @click="handlePull">
            <component :is="iconMap.sync" class="size-4" :class="pulling && 'animate-spin motion-reduce:animate-none'" aria-hidden="true" />
            <span class="hidden sm:inline">{{ pulling ? '同步中…' : '立即同步' }}</span>
          </Button>
          <DropdownMenu :items="moreOptions" align="end" @select="handleMoreSelect">
            <template #trigger>
              <Button variant="outline" size="icon" aria-label="更多同步操作" title="更多同步操作">
                <component :is="iconMap.ellipsis" class="size-4" aria-hidden="true" />
              </Button>
            </template>
          </DropdownMenu>
          <Button variant="outline" size="icon" aria-label="Memos 设置" title="Memos 设置" @click="settingShow = true">
            <component :is="iconMap.settings" class="size-4" aria-hidden="true" />
          </Button>
        </div>
      </header>

      <section class="memos-controls" aria-label="筛选笔记">
        <form class="memo-filters flex min-w-0 flex-1 flex-wrap items-center gap-2" role="search" @submit.prevent="handleSearch">
          <label class="relative w-full min-w-0 sm:w-[360px]">
            <span class="sr-only">搜索笔记</span>
            <component :is="iconMap.search" class="pointer-events-none absolute left-2.5 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
            <Input
              v-model="query.keyword"
              class="h-[34px] pl-8 text-xs"
              placeholder="搜索内容、标签或 UID"
              aria-label="搜索笔记"
            />
          </label>
          <Select
            :model-value="deletedFilter"
            :options="deletedOptions"
            class="h-[34px] w-28 text-xs"
            placeholder="远端状态"
            @update:model-value="handleFilterChange"
          />
        </form>
        <div class="memo-actions flex shrink-0 items-center gap-2">
          <div class="flex items-center gap-2">
            <label class="inline-flex cursor-pointer items-center gap-1.5 text-xs text-muted-foreground">
              <input
                type="checkbox"
                :checked="allRowsChecked"
                :disabled="loading || !tableData.length"
                aria-label="全选当前页"
                class="ui-focus size-[15px] accent-primary disabled:cursor-not-allowed"
                @change="toggleAllRows(($event.target as HTMLInputElement).checked)"
              />
              <span class="hidden sm:inline">全选本页</span>
            </label>
            <span class="memo-summary whitespace-nowrap text-xs text-muted-foreground" aria-live="polite">
              <template v-if="checkedKeys.length">
                已选 <strong class="font-semibold text-primary">{{ checkedKeys.length }}</strong> 条
              </template>
              <template v-else-if="isFiltered">
                筛选到 <strong class="font-semibold text-foreground">{{ total }}</strong> 条
              </template>
              <template v-else>
                共 <strong class="font-semibold text-foreground">{{ total }}</strong> 条
              </template>
              <span v-if="!isFiltered && stats.pendingPush > 0" class="hidden sm:inline">
                · <span class="text-warning">{{ stats.pendingPush }} 待写回</span>
              </span>
              <span v-if="!isFiltered && stats.conflicts > 0">
                · <button type="button" class="ui-focus rounded-sm bg-transparent p-0 text-destructive hover:underline" @click="openConflictModal">
                  {{ stats.conflicts }} 冲突
                </button>
              </span>
            </span>
          </div>
          <Button
            variant="secondary"
            size="sm"
            :disabled="tagging || checkedKeys.length === 0"
            :aria-label="checkedKeys.length ? `AI 打标签，已选 ${checkedKeys.length} 条` : 'AI 打标签'"
            @click="openTagModal"
          >
            <component :is="iconMap.sparkles" class="size-3.5" aria-hidden="true" />
            <span class="hidden sm:inline">AI 打标签</span>
            <span v-if="checkedKeys.length" class="ml-0.5">({{ checkedKeys.length }})</span>
          </Button>
        </div>
      </section>

      <ErrorState v-if="loadError" @retry="loadData" />
      <div v-else class="min-h-0 flex-1">
        <div class="overflow-hidden rounded-lg border border-solid border-border bg-card">
          <div
            class="divide-y divide-border"
            :aria-busy="loading"
            :class="loading && tableData.length ? 'opacity-60 transition-opacity duration-ui' : ''"
          >
            <template v-if="loading && !tableData.length">
              <div v-for="item in 6" :key="item" class="space-y-2.5 p-3.5">
                <Skeleton class="h-4 w-[86%]" />
                <Skeleton class="h-3 w-1/3" />
              </div>
            </template>
            <Empty
              v-else-if="!tableData.length"
              class="m-3 border-0"
              title="暂无笔记"
              description="同步 Memos 或调整筛选条件后查看。"
            />
            <article
              v-for="row in tableData"
              v-else
              :key="row.id"
              class="note-row"
              :class="checkedKeys.includes(row.id) && 'is-selected'"
            >
              <label class="flex items-start justify-center pt-1">
                <input
                  type="checkbox"
                  :checked="checkedKeys.includes(row.id)"
                  :aria-label="`勾选笔记 ${row.uid || row.id}`"
                  class="ui-focus size-[15px] accent-primary"
                  @change="toggleCheck(row.id, ($event.target as HTMLInputElement).checked)"
                />
              </label>
              <div class="min-w-0">
                <button
                  v-if="row.content"
                  type="button"
                  class="ui-focus block w-full rounded-sm bg-transparent p-0 text-left"
                  :aria-label="`查看笔记 ${row.uid || row.id}`"
                  @click="viewDetail(row)"
                >
                  <span class="note-excerpt" :class="row.remoteDeleted === 1 && 'is-deleted'">
                    <template v-for="(part, index) in splitHighlight(memoPreviewText(row.content), query.keyword)" :key="index">
                      <mark v-if="part.hit" class="rounded-sm bg-warning/20 px-0.5 text-inherit">{{ part.text }}</mark>
                      <template v-else>{{ part.text }}</template>
                    </template>
                  </span>
                </button>
                <span v-else class="block text-sm text-muted-foreground">-</span>
                <div class="mt-1.5 flex min-h-5 flex-wrap items-center gap-x-1.5 gap-y-1">
                  <Badge v-for="tag in row.tags.slice(0, 3)" :key="tag" class="note-tag" variant="secondary">#{{ tag }}</Badge>
                  <Badge v-if="row.tags.length > 3" class="note-tag" variant="outline">+{{ row.tags.length - 3 }}</Badge>
                  <span v-if="row.remoteDeleted === 1" class="text-[11px] text-destructive">远端已删</span>
                  <component :is="iconMap.image" v-if="hasContentImage(row.content)" class="size-3.5 text-warning" aria-label="含图片" />
                  <component :is="iconMap.link" v-if="hasContentLink(row.content)" class="size-3.5 text-primary" aria-label="含链接" />
                </div>
              </div>
              <div class="flex min-w-0 flex-col items-end justify-between gap-2 pl-3 sm:border-l sm:border-solid sm:border-border">
                <div v-if="syncAttentionTagsOf(row).length" class="flex flex-wrap justify-end gap-1.5">
                  <span
                    v-for="tag in syncAttentionTagsOf(row)"
                    :key="tag.label"
                    class="note-status"
                    :class="tag.type === 'error' ? 'text-destructive' : tag.type === 'warning' ? 'text-warning' : 'text-success'"
                  >
                    {{ tag.label }}
                  </span>
                </div>
                <div class="flex items-center gap-1">
                  <time class="whitespace-nowrap text-[11px] tabular-nums text-muted-foreground">
                    {{ formatTime(row.remoteUpdateTime || row.createTime) }}
                  </time>
                  <Button
                    v-if="row.content"
                    variant="ghost"
                    size="icon"
                    class="size-7 border-0 text-muted-foreground"
                    aria-label="复制笔记原文"
                    title="复制原文"
                    @click="copyMemoContent(row.content)"
                  >
                    <component :is="iconMap.copy" class="size-3.5" aria-hidden="true" />
                  </Button>
                </div>
                <div v-if="hasLocalDivergence(row)" class="flex flex-wrap justify-end gap-1">
                  <Button
                    variant="ghost"
                    size="sm"
                    :disabled="applyingRemoteId === row.id"
                    @click="requestApplyRemote(row)"
                  >
                    以远端为准
                  </Button>
                </div>
              </div>
            </article>
          </div>
          <TablePagination
            v-if="total > 0 && !loadError"
            :page="pagination.page"
            :page-size="pagination.pageSize"
            :total="total"
            :page-sizes="[10, 20, 50]"
            @page-change="pagination.onChange"
            @size-change="pagination.onUpdatePageSize"
          />
        </div>
        <div class="mt-2 flex flex-wrap items-center justify-between gap-x-3 gap-y-1 px-1 text-[11px] text-muted-foreground">
          <span>
            <template v-if="loading">正在刷新列表…</template>
            <template v-else-if="tableData.length">
              显示第 {{ (pagination.page - 1) * pagination.pageSize + 1 }}–{{ (pagination.page - 1) * pagination.pageSize + tableData.length }} 条，共 {{ total }} 条
            </template>
            <template v-else>暂无符合条件的笔记</template>
          </span>
          <span v-if="ragStatus" class="whitespace-nowrap" :title="ragStatusHint">
            RAG {{ ragStatus.embedded }}/{{ ragStatus.total }}
            <span v-if="ragStatus.pending > 0"> · {{ ragStatus.pending }} 待索引</span>
            <span v-if="ragStatus.lastRebuildAt"> · {{ ragStatusHint }}</span>
          </span>
        </div>
      </div>
    </div>
    <SyncLogDrawer v-model:show="syncLogDrawerShow" :width="drawerWidth" />
    <MemosSettingsDrawer v-model:show="settingShow" :width="drawerWidth" />

    <Dialog
      v-model:open="tagDialogOpen"
      title="AI 打标签"
      description="为选中的笔记生成标签，并尝试写回 Memos。"
      class="max-w-lg"
    >
      <div class="space-y-4">
        <p class="m-0 rounded-md bg-muted px-3 py-2 text-sm leading-6 text-muted-foreground">
          已勾选 <strong class="text-foreground">{{ checkedKeys.length }}</strong> 条笔记。AI 生成标签并与现有标签合并，
          成功后自动写回远端；供应商/模型留空则用默认 TEXT 模型。
        </p>
        <label class="grid gap-1.5 text-sm text-muted-foreground">
          供应商
          <Select
            v-model="selectedProvider"
            :options="providerOptions"
            clearable
            placeholder="供应商"
            :class="providerOptions.length === 0 ? 'pointer-events-none opacity-50' : ''"
          />
        </label>
        <label class="grid gap-1.5 text-sm text-muted-foreground">
          AI 模型
          <Select
            v-model="selectedModel"
            :options="modelOptions"
            clearable
            placeholder="AI 模型"
            :class="modelOptions.length === 0 ? 'pointer-events-none opacity-50' : ''"
          />
        </label>
      </div>
      <template #footer>
        <Button variant="outline" @click="tagShow = false">取消</Button>
        <Button :disabled="tagging || checkedKeys.length === 0" @click="confirmTag">
          {{ tagging ? '打标签中…' : '开始打标签' }}
        </Button>
      </template>
    </Dialog>

    <Dialog
      v-model:open="conflictDialogOpen"
      title="笔记与远端不一致"
      description="为每条笔记选择保留本地版本还是远端版本。"
      class="max-w-3xl"
    >
      <div class="space-y-3">
        <p class="m-0 rounded-md bg-warning/10 px-3 py-2 text-sm leading-6 text-warning">
          检出 <strong>{{ conflictRows.length }}</strong> 条笔记本地与远端都有变更，自动同步已跳过。请为每条选择保留方向：
          「以本地为准」把本地版本写回远端；「以远端为准」用远端覆盖本地（丢弃本地修改）。
        </p>
        <div class="flex flex-wrap items-center gap-2">
          <span class="text-sm text-muted-foreground">批量设置</span>
          <Button variant="outline" size="sm" @click="setAllDirections('local')">全部以本地为准</Button>
          <Button variant="outline" size="sm" @click="setAllDirections('remote')">全部以远端为准</Button>
        </div>
        <div class="max-h-[46vh] space-y-2.5 overflow-y-auto pr-1 ui-scrollbar">
          <div
            v-for="row in conflictRows"
            :key="row.note.id"
            class="rounded-md border border-solid border-border bg-background p-3"
          >
            <p class="m-0 line-clamp-2 break-words text-sm leading-6" :title="row.note.content">
              {{ row.note.content || '-' }}
            </p>
            <div class="mt-1.5 flex items-center gap-2 text-xs text-muted-foreground">
              <span>#{{ row.note.uid }}</span>
              <span>{{ formatTime(row.note.updateTime) }}</span>
            </div>
            <Select
              class="mt-2 max-w-xs"
              :model-value="row.direction ?? undefined"
              :options="directionOptions"
              placeholder="选择处理方向"
              @update:model-value="(value) => conflictDirection(row, value)"
            />
          </div>
          <Empty
            v-if="!conflictLoading && !conflictRows.length"
            title="暂无待处理的冲突"
            description="同步状态正常。"
          />
        </div>
      </div>
      <template #footer>
        <span v-if="conflictUnresolved > 0" class="mr-auto self-center text-xs text-warning">
          还有 {{ conflictUnresolved }} 条未选择方向
        </span>
        <Button variant="outline" @click="conflictShow = false">稍后处理</Button>
        <Button
          :disabled="conflictResolving || conflictUnresolved > 0 || !conflictRows.length"
          @click="confirmResolve"
        >
          {{ conflictResolving ? '处理中…' : '执行处理' }}
        </Button>
      </template>
    </Dialog>

    <Dialog
      :open="remoteConfirm !== null"
      title="以远端最新覆盖这篇笔记？"
      description="将丢弃全部本地标签与未同步编辑，此操作无法撤销。"
      class="max-w-md"
      @update:open="(open) => { if (!open) remoteConfirm = null }"
    >
      <template #footer>
        <Button variant="outline" @click="remoteConfirm = null">取消</Button>
        <Button variant="destructive" @click="confirmApplyRemote">确认覆盖</Button>
      </template>
    </Dialog>

    <Drawer
      v-model:open="drawerOpen"
      title="笔记详情"
      :class="isMobile ? 'w-full max-w-full' : 'w-[min(660px,100vw)] max-w-[100vw]'"
    >
      <div v-if="current" class="space-y-4">
        <div class="flex items-center justify-between gap-3">
          <p class="m-0 break-all text-sm text-muted-foreground">#{{ current.uid }}</p>
          <Button
            v-if="current.content"
            variant="outline"
            size="sm"
            @click="copyMemoContent(current.content)"
          >
            <component :is="iconMap.copy" class="size-3.5" aria-hidden="true" />
            复制原文
          </Button>
        </div>

        <dl class="m-0 grid grid-cols-[6rem_minmax(0,1fr)] gap-x-3 gap-y-2 rounded-lg border border-solid border-border p-3 text-sm">
          <dt class="text-muted-foreground">标签</dt>
          <dd class="m-0 flex flex-wrap gap-1">
            <Badge v-for="tag in current.tags" :key="tag" variant="secondary">#{{ tag }}</Badge>
            <span v-if="!current.tags.length" class="text-muted-foreground">-</span>
          </dd>
          <dt class="text-muted-foreground">同步状态</dt>
          <dd class="m-0 flex flex-wrap gap-1">
            <Badge v-for="tag in syncTagsOf(current)" :key="tag.label" :variant="badgeVariant(tag.type)">
              {{ tag.label }}
            </Badge>
          </dd>
          <dt class="text-muted-foreground">远端状态</dt>
          <dd class="m-0">
            <Badge :variant="current.remoteDeleted === 1 ? 'destructive' : 'success'">
              {{ current.remoteDeleted === 1 ? '已删除' : '存活' }}
            </Badge>
          </dd>
          <dt class="text-muted-foreground">远端创建</dt>
          <dd class="m-0">{{ formatTime(current.remoteCreateTime) }}</dd>
          <dt class="text-muted-foreground">远端更新</dt>
          <dd class="m-0">{{ formatTime(current.remoteUpdateTime) }}</dd>
          <dt class="text-muted-foreground">本地入库</dt>
          <dd class="m-0">{{ formatTime(current.createTime) }}</dd>
        </dl>

        <section class="rounded-lg border border-solid border-border p-4">
          <div class="flex items-center justify-between gap-3">
            <div class="flex flex-wrap items-center gap-2">
              <h2 class="m-0 text-sm font-semibold text-foreground">原文</h2>
              <Badge v-if="current.conflict === 1" variant="destructive">与远端冲突，请在同步后裁决</Badge>
            </div>
            <Button
              v-if="!editing"
              variant="outline"
              size="sm"
              :disabled="current.remoteDeleted === 1"
              @click="startEdit"
            >
              编辑
            </Button>
          </div>

          <div v-if="editing" class="mt-3 space-y-2">
            <label class="grid gap-1.5 text-sm text-muted-foreground">
              正文（Markdown）
              <Textarea
                v-model="editContent"
                class="min-h-52 resize-y"
                placeholder="编辑正文（Markdown）"
                :aria-invalid="editError ? 'true' : undefined"
                @input="editError = ''"
              />
            </label>
            <p v-if="editError" class="m-0 text-xs text-destructive" role="alert">{{ editError }}</p>
            <div class="flex justify-end gap-2">
              <Button variant="outline" size="sm" @click="editing = false">取消</Button>
              <Button size="sm" :disabled="savingContent" @click="saveEdit">
                {{ savingContent ? '保存中…' : '保存' }}
              </Button>
            </div>
          </div>
          <div v-else class="mt-3">
            <div v-if="current.content" class="markdown-body" v-html="renderMarkdown(current.content)"></div>
            <span v-else class="text-muted-foreground">-</span>
          </div>
        </section>
      </div>
    </Drawer>
  </div>
</template>

<style scoped>
.memos-page {
  display: flex;
  width: 100%;
  max-width: 1320px;
  min-height: 100%;
  margin: 0 auto;
  min-width: 0;
  flex-direction: column;
}

.memos-pagebar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  min-width: 0;
}

.memos-controls {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
  margin-bottom: 9px;
}

.note-row {
  display: grid;
  grid-template-columns: 20px minmax(0, 1fr) minmax(104px, max-content);
  gap: 11px;
  padding: 12px 13px 11px 12px;
  transition: background-color var(--ui-motion);
}

.note-row:hover {
  background: rgb(var(--ui-muted) / 0.34);
}

.note-row.is-selected {
  background: rgb(var(--ui-primary) / 0.055);
  box-shadow: inset 3px 0 0 rgb(var(--ui-primary));
}

.note-excerpt {
  display: -webkit-box;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  color: rgb(var(--ui-foreground));
  font-size: 0.9375rem;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-word;
}

.note-excerpt.is-deleted {
  color: rgb(var(--ui-muted-foreground));
  text-decoration: line-through;
}

.note-tag {
  padding: 1px 5px;
  font-size: 10px;
  line-height: 1.45;
}

.note-status {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
  font-size: 10px;
  line-height: 1.4;
}

.note-status::before {
  width: 5px;
  height: 5px;
  border-radius: 999px;
  background: currentColor;
  content: "";
  opacity: 0.78;
}

@media (max-width: 768px) {
  .memo-description {
    display: none;
  }

  .memos-pagebar {
    align-items: flex-start;
    gap: 8px;
  }

  .memos-controls {
    align-items: stretch;
    flex-direction: column;
    gap: 7px;
    margin-top: 4px;
    margin-bottom: 8px;
  }

  .memo-filters {
    display: grid;
    grid-template-columns: minmax(0, 1fr) 104px;
    width: 100%;
  }

  .memo-filters > label {
    width: 100%;
  }

  .memo-filters > :last-child {
    width: 104px;
  }

  .memo-actions {
    justify-content: space-between;
  }

  .memo-actions > :last-child {
    flex: 1;
  }

  .note-row {
    grid-template-columns: 18px minmax(0, 1fr);
    gap: 8px;
    padding: 12px 11px 11px 9px;
  }

  .note-row > :last-child {
    grid-column: 2;
    flex-direction: row;
    align-items: center;
    gap: 8px;
    padding-left: 0;
    border-left: 0;
  }

  .note-row > :last-child > :first-child {
    justify-content: flex-start;
  }

  .note-excerpt {
    font-size: 0.875rem;
    line-height: 1.67;
  }
}

@media (prefers-reduced-motion: reduce) {
  .note-row {
    transition: none;
  }
}

.markdown-body {
  word-break: break-word;
  font-size: 0.875rem;
  line-height: 1.8;
}

.markdown-body :deep(p) {
  margin: 0.5em 0;
}

.markdown-body :deep(h1),
.markdown-body :deep(h2),
.markdown-body :deep(h3),
.markdown-body :deep(h4) {
  margin: 0.8em 0 0.4em;
  font-weight: 600;
}

.markdown-body :deep(ul),
.markdown-body :deep(ol) {
  margin: 0.4em 0;
  padding-left: 1.5em;
}

.markdown-body :deep(code) {
  border-radius: 0.25rem;
  background: rgb(var(--ui-muted));
  padding: 1px 5px;
  font-size: 0.75rem;
}

.markdown-body :deep(pre) {
  overflow-x: auto;
  border-radius: 0.375rem;
  background: rgb(var(--ui-muted));
  padding: 10px;
}

.markdown-body :deep(pre code) {
  background: none;
  padding: 0;
}

.markdown-body :deep(blockquote) {
  margin: 0.5em 0;
  border-left: 3px solid rgb(var(--ui-border));
  padding-left: 10px;
  color: rgb(var(--ui-muted-foreground));
}

.markdown-body :deep(a) {
  color: rgb(var(--ui-primary));
}

.markdown-body :deep(img) {
  max-width: 100%;
  border-radius: 0.375rem;
}

.markdown-body :deep(table) {
  margin: 0.5em 0;
  border-collapse: collapse;
}

.markdown-body :deep(th),
.markdown-body :deep(td) {
  border: 1px solid rgb(var(--ui-border));
  padding: 4px 8px;
}
</style>
