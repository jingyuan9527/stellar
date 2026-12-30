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
  MemosConflictResolveItem, MemosResolveDirection, MemosSyncState,
} from '@/types/api'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import SyncLogDrawer from './components/SyncLogDrawer.vue'
import MemosSettingsDrawer from './components/MemosSettingsDrawer.vue'
import { formatDuration, relativeTime, syncStatusMeta, syncTriggerLabel } from './memosSyncFormat'
import {
  MEMOS_DEFAULT_PAGE_SIZE,
  MEMOS_SYNC_FILTERS,
  memoPreviewText,
  memoMatchesSyncState,
  syncAttentionTagsOf,
} from './memosList'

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
  if (tagging.value) return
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
  if (!checkedKeys.value.length || tagging.value) return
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
    tagShow.value = false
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

const stats = ref<MemosStats>({
  total: 0,
  active: 0,
  deleted: 0,
  untagged: 0,
  pendingPush: 0,
  conflicts: 0,
  localEdited: 0,
  synced: 0,
})

async function loadStats() {
  stats.value = await getMemosStats()
}

// ===== 列表 =====

const query = reactive({
  keyword: '',
  remoteDeleted: -1 as number,
  syncState: 'all' as MemosSyncState,
  pageNum: 1,
  pageSize: MEMOS_DEFAULT_PAGE_SIZE,
})

const loading = ref(false)
const loadError = ref(false)
const tableData = ref<MemosNote[]>([])
const total = ref(0)
const checkedKeys = ref<number[]>([])

const syncFilterCounts = computed<Record<MemosSyncState, number>>(() => ({
  all: stats.value.total,
  pending: stats.value.pendingPush,
  conflict: stats.value.conflicts,
  edited: stats.value.localEdited,
  deleted: stats.value.deleted,
  synced: stats.value.synced,
}))

function syncFilterCount(state: MemosSyncState) {
  return Math.max(0, syncFilterCounts.value[state])
}

function handleFilterChange(state: MemosSyncState) {
  query.syncState = state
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

const activeNote = computed<MemosNote | null>(() => {
  if (current.value) return current.value
  return tableData.value[0] ?? null
})

const activeNoteIsInList = computed(() =>
  Boolean(activeNote.value && tableData.value.some((row) => row.id === activeNote.value?.id)),
)

const statusFilterActive = computed(() => query.syncState !== 'all')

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
      syncState: query.syncState,
    })
    if (seq === requestSeq) {
      tableData.value = r.records
      total.value = r.total
      pagination.itemCount = r.total
      loadError.value = false
      if (!tableData.value.some((note) => note.id === current.value?.id)) {
        current.value = tableData.value[0] ?? null
      }
      editing.value = false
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

function selectNote(row: MemosNote) {
  if (window.innerWidth <= 1024) {
    viewDetail(row)
    return
  }
  current.value = row
  editing.value = false
}

function createNewNote() {
  window.$message?.info('Memos 的新建笔记请在收集箱中整理后推送')
}

function syncTagLabel(row: MemosNote) {
  if (row.conflict === 1) return '冲突'
  if (row.localEdited === 1) return '本地编辑'
  if (row.tagsSynced !== 1) return '待写回'
  if (row.remoteDeleted === 1) return '远端已删'
  return '已同步'
}

function syncTagLabels(row: MemosNote) {
  const labels: string[] = []
  if (row.conflict === 1) labels.push('冲突')
  if (row.localEdited === 1) labels.push('本地编辑')
  if (row.tagsSynced !== 1) labels.push('待写回')
  if (row.remoteDeleted === 1) labels.push('远端已删')
  if (!labels.length) labels.push('已同步')
  return labels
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
    if (!tagging.value) tagShow.value = value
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
            <h1 class="m-0 text-[22px] font-semibold leading-tight text-foreground">Memos</h1>
          </div>
          <p class="memo-description mb-0 mt-0.5 text-[11px] leading-5 text-muted-foreground">
            左侧按状态处理，中间快速扫读，右侧直接阅读和编辑。
          </p>
        </div>
        <div class="flex shrink-0 items-center gap-1.5">
          <button
            v-if="latestSync"
            type="button"
            class="ui-focus hidden items-center gap-1.5 rounded-sm bg-transparent px-1 text-[11px] text-muted-foreground transition-colors duration-ui hover:text-foreground sm:inline-flex"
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

      <section class="memos-triage" aria-label="三栏笔记审阅">
        <aside class="triage-queue" aria-label="同步状态队列">
          <div class="queue-heading">状态队列</div>
          <button
            v-for="filter in MEMOS_SYNC_FILTERS"
            :key="filter.value"
            type="button"
            class="queue-item ui-focus"
            :class="query.syncState === filter.value && 'is-active'"
            :aria-pressed="query.syncState === filter.value"
            @click="handleFilterChange(filter.value)"
          >
            <span>{{ filter.label }}</span>
            <strong>{{ syncFilterCount(filter.value) }}</strong>
          </button>
          <p class="queue-hint">先处理冲突和待写回，再回看已同步内容。</p>
        </aside>

        <section class="triage-list" aria-label="笔记列表">
          <div class="list-tools">
            <form class="relative min-w-0" role="search" @submit.prevent="handleSearch">
              <span class="sr-only">搜索笔记</span>
              <component :is="iconMap.search" class="pointer-events-none absolute left-2.5 top-1/2 size-3.5 -translate-y-1/2 text-muted-foreground" aria-hidden="true" />
              <Input
                v-model="query.keyword"
                class="h-[32px] pl-8 text-xs"
                placeholder="搜索内容、标签或 UID"
                aria-label="搜索笔记"
              />
            </form>
            <div class="list-summary">
              <span>{{ loading ? '正在刷新…' : `${total} 条笔记` }}</span>
              <label class="inline-flex cursor-pointer items-center gap-1.5">
                <input
                  type="checkbox"
                  :checked="allRowsChecked"
                  :disabled="loading || !tableData.length"
                  aria-label="全选当前页"
                  class="ui-focus size-[14px] accent-primary disabled:cursor-not-allowed"
                  @change="toggleAllRows(($event.target as HTMLInputElement).checked)"
                />
                <span>全选本页</span>
              </label>
            </div>
          </div>

          <ErrorState v-if="loadError" class="p-3" @retry="loadData" />
          <div v-else class="triage-items ui-scrollbar" :aria-busy="loading">
            <template v-if="loading && !tableData.length">
              <div v-for="item in 7" :key="item" class="space-y-2 border-b border-solid border-border p-3">
                <Skeleton class="h-3.5 w-[90%]" />
                <Skeleton class="h-3 w-1/2" />
              </div>
            </template>
            <Empty
              v-else-if="!tableData.length"
              class="m-3 border-0"
              title="暂无笔记"
              description="同步 Memos 或更换状态筛选后查看。"
            />
            <article
              v-for="row in tableData"
              v-else
              :key="row.id"
              class="triage-note"
              :class="[
                activeNote?.id === row.id && 'is-active',
                checkedKeys.includes(row.id) && 'is-selected',
                loading && 'is-loading',
              ]"
            >
              <input
                type="checkbox"
                :checked="checkedKeys.includes(row.id)"
                :aria-label="`勾选笔记 ${row.uid || row.id}`"
                class="ui-focus size-[14px] accent-primary"
                @change="toggleCheck(row.id, ($event.target as HTMLInputElement).checked)"
              />
              <button
                type="button"
                class="triage-note-main ui-focus"
                :aria-label="`阅读笔记 ${row.uid || row.id}`"
                @click="selectNote(row)"
              >
                <span class="triage-preview" :class="row.remoteDeleted === 1 && 'is-deleted'">
                  <template v-for="(part, index) in splitHighlight(memoPreviewText(row.content), query.keyword)" :key="index">
                    <mark v-if="part.hit" class="rounded-sm bg-warning/20 px-0.5 text-inherit">{{ part.text }}</mark>
                    <template v-else>{{ part.text }}</template>
                  </template>
                </span>
                <span class="triage-note-meta">
                  <span class="flex min-w-0 flex-wrap items-center gap-1">
                    <span
                      v-for="label in syncTagLabels(row)"
                      :key="label"
                      class="triage-state"
                      :class="label === '冲突' || label === '远端已删' ? 'is-danger' : label === '待写回' || label === '本地编辑' ? 'is-warning' : 'is-success'"
                    >
                      {{ label }}
                    </span>
                    <span v-for="tag in row.tags.slice(0, 2)" :key="tag" class="triage-tag">#{{ tag }}</span>
                  </span>
                  <time>{{ formatTime(row.remoteUpdateTime || row.createTime) }}</time>
                </span>
              </button>
            </article>
          </div>

          <div v-if="total > 0 && !loadError" class="triage-pagination">
            <TablePagination
              compact
              :page="pagination.page"
              :page-size="pagination.pageSize"
              :total="total"
              :page-sizes="[10, 20, 50]"
              @page-change="pagination.onChange"
              @size-change="pagination.onUpdatePageSize"
            />
          </div>

          <div class="triage-selection">
            <span class="whitespace-nowrap text-[11px] text-muted-foreground" aria-live="polite">
              <template v-if="checkedKeys.length">已选 <strong class="text-primary">{{ checkedKeys.length }}</strong> 条</template>
              <template v-else>{{ statusFilterActive ? `筛选到 ${total} 条` : `共 ${total} 条` }}</template>
            </span>
            <Button
              variant="secondary"
              size="sm"
              :disabled="tagging || checkedKeys.length === 0"
              :aria-label="checkedKeys.length ? `AI 打标签，已选 ${checkedKeys.length} 条` : 'AI 打标签'"
              @click="openTagModal"
            >
              <component :is="iconMap.sparkles" class="size-3.5" aria-hidden="true" />
              <span>AI 打标签</span>
              <span v-if="checkedKeys.length">({{ checkedKeys.length }})</span>
            </Button>
          </div>
        </section>

        <section class="triage-reader" aria-label="笔记阅读器">
          <template v-if="activeNote">
            <div class="reader-topbar">
              <div class="flex min-w-0 items-center gap-2 text-[11px] text-muted-foreground">
                <Badge
                  v-for="label in syncTagLabels(activeNote)"
                  :key="label"
                  :variant="label === '冲突' || label === '远端已删' ? 'destructive' : label === '待写回' || label === '本地编辑' ? 'warning' : 'success'"
                >
                  {{ label }}
                </Badge>
                <span class="truncate">#{{ activeNote.uid }}</span>
              </div>
              <div class="flex shrink-0 items-center gap-0.5">
                <Button
                  v-if="activeNote.content"
                  variant="ghost"
                  size="icon"
                  class="size-8 border-0 text-muted-foreground"
                  aria-label="复制笔记原文"
                  title="复制原文"
                  @click="copyMemoContent(activeNote.content)"
                >
                  <component :is="iconMap.copy" class="size-4" aria-hidden="true" />
                </Button>
                <Button
                  variant="ghost"
                  size="icon"
                  class="size-8 border-0 text-muted-foreground"
                  aria-label="编辑笔记"
                  title="编辑笔记"
                  :disabled="activeNote.remoteDeleted === 1"
                  @click="startEdit"
                >
                  <component :is="iconMap.edit" class="size-4" aria-hidden="true" />
                </Button>
              </div>
            </div>

            <div class="reader-scroll ui-scrollbar">
              <article class="reader-document">
                <div class="flex flex-wrap items-center gap-2 text-[11px] text-muted-foreground">
                  <span>{{ formatTime(activeNote.remoteUpdateTime || activeNote.createTime) }}</span>
                  <span v-for="tag in activeNote.tags" :key="tag" class="rounded-sm bg-muted px-1.5 py-0.5">#{{ tag }}</span>
                </div>
                <div v-if="activeNote.conflict === 1" class="mt-4 flex items-start gap-2 rounded-md border border-solid border-destructive/25 bg-destructive/8 px-3 py-2 text-xs leading-5 text-destructive">
                  <component :is="iconMap.warning" class="mt-0.5 size-4 shrink-0" aria-hidden="true" />
                  <span>与远端冲突，请在同步后裁决。</span>
                  <button type="button" class="ui-focus ml-auto shrink-0 bg-transparent font-semibold hover:underline" @click="openConflictModal">
                    处理冲突
                  </button>
                </div>
                <div v-if="activeNote.remoteDeleted === 1" class="mt-4 rounded-md bg-destructive/8 px-3 py-2 text-xs text-destructive">
                  这条笔记已从远端删除，本地备份仅用于回看。
                </div>
                <div v-if="activeNote.content" class="markdown-body mt-5" v-html="renderMarkdown(activeNote.content)"></div>
                <span v-else class="mt-5 block text-sm text-muted-foreground">-</span>
                <div v-if="activeNoteIsInList">
                  <div v-if="editing" class="mt-6 space-y-2">
                    <label class="grid gap-1.5 text-sm text-muted-foreground">
                      正文（Markdown）
                      <Textarea
                        v-model="editContent"
                        class="min-h-56 resize-y"
                        placeholder="编辑正文（Markdown）"
                        :aria-invalid="editError ? 'true' : undefined"
                        @input="editError = ''"
                      />
                    </label>
                    <p v-if="editError" class="m-0 text-xs text-destructive" role="alert">{{ editError }}</p>
                    <div class="flex justify-end gap-2">
                      <Button variant="outline" size="sm" @click="editing = false">取消</Button>
                      <Button size="sm" :disabled="savingContent" @click="saveEdit">
                        {{ savingContent ? '保存中…' : '保存本地修改' }}
                      </Button>
                    </div>
                  </div>
                  <div v-else class="mt-8 flex items-center justify-between gap-3 border-t border-solid border-border pt-4">
                    <span class="text-[11px] text-muted-foreground">UID #{{ activeNote.uid }}</span>
                    <Button
                      v-if="hasLocalDivergence(activeNote)"
                      variant="outline"
                      size="sm"
                      :disabled="applyingRemoteId === activeNote.id"
                      @click="requestApplyRemote(activeNote)"
                    >
                      以远端为准
                    </Button>
                  </div>
                </div>
              </article>
            </div>
          </template>
          <div v-else class="grid h-full place-items-center p-8 text-center text-xs text-muted-foreground">
            <div>
              <component :is="iconMap.notebook" class="mx-auto mb-3 size-7 opacity-55" aria-hidden="true" />
              <strong class="block text-sm text-foreground">选择一篇笔记</strong>
              <span class="mt-1 block">从左侧列表打开阅读。</span>
            </div>
          </div>
        </section>
      </section>
    </div>
    <SyncLogDrawer v-model:show="syncLogDrawerShow" :width="drawerWidth" />
    <MemosSettingsDrawer v-model:show="settingShow" :width="drawerWidth" />

    <Dialog
      v-model:open="tagDialogOpen"
      :title="tagging ? '正在生成标签' : 'AI 打标签'"
      :description="tagging ? `正在处理 ${checkedKeys.length} 条笔记，请稍候。` : '为选中的笔记生成标签，并尝试写回 Memos。'"
      :closable="!tagging"
      :persistent="tagging"
      class="max-w-lg"
    >
      <div v-if="tagging" class="flex flex-col items-center gap-4 py-8 text-center" role="status" aria-live="polite" aria-busy="true">
        <span
          class="size-8 animate-spin rounded-full border-2 border-solid border-border border-t-primary motion-reduce:animate-none"
          aria-hidden="true"
        />
        <div>
          <p class="m-0 text-sm font-medium text-foreground">AI 正在生成标签并写回 Memos</p>
          <p class="mb-0 mt-1.5 text-xs leading-5 text-muted-foreground">
            共 {{ checkedKeys.length }} 条笔记。处理较久时请保持页面打开，完成前请勿重复提交。
          </p>
        </div>
      </div>
      <div v-else class="space-y-4">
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
        <Button v-if="tagging" :disabled="true" :aria-busy="true">
          正在处理…
        </Button>
        <Button v-else variant="outline" @click="tagShow = false">取消</Button>
        <Button v-if="!tagging" :disabled="checkedKeys.length === 0" @click="confirmTag">
          开始打标签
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
  height: 100%;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
}

.memos-pagebar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  flex: none;
  min-width: 0;
}

.memos-triage {
  display: grid;
  grid-template-columns: 176px minmax(290px, 350px) minmax(0, 1fr);
  min-height: 0;
  flex: 1;
  margin-top: 10px;
  overflow: hidden;
  border: 1px solid rgb(var(--ui-border));
  border-radius: var(--ui-radius-md);
  background: rgb(var(--ui-card));
}

.triage-queue {
  min-width: 0;
  min-height: 0;
  padding: 10px 8px;
  overflow-y: auto;
  border-right: 1px solid rgb(var(--ui-border));
  background: rgb(var(--ui-muted) / 0.46);
}

.queue-heading {
  margin: 2px 8px 6px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 10px;
  font-weight: 700;
}

.queue-item {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  width: 100%;
  min-height: 34px;
  padding: 0 9px;
  border: 0;
  border-radius: var(--ui-radius-sm);
  background: transparent;
  color: rgb(var(--ui-muted-foreground));
  font-size: 12px;
  text-align: left;
  transition: background-color var(--ui-motion), color var(--ui-motion);
}

.queue-item:hover {
  background: rgb(var(--ui-card));
  color: rgb(var(--ui-foreground));
}

.queue-item.is-active {
  background: rgb(var(--ui-card));
  color: rgb(var(--ui-foreground));
  font-weight: 650;
  box-shadow: 0 1px 3px rgb(0 0 0 / 0.08);
}

.queue-item strong {
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

.queue-hint {
  margin: 14px 6px 0;
  padding: 9px;
  border: 1px solid rgb(var(--ui-border));
  border-radius: var(--ui-radius-sm);
  color: rgb(var(--ui-muted-foreground));
  font-size: 10px;
  line-height: 1.6;
}

.triage-list {
  display: flex;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
  border-right: 1px solid rgb(var(--ui-border));
}

.list-tools {
  padding: 9px 9px 8px;
  border-bottom: 1px solid rgb(var(--ui-border));
  flex: none;
}

.list-summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 7px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 10px;
}

.triage-items {
  min-height: 0;
  flex: 1;
  overflow-y: auto;
}

.triage-note {
  display: grid;
  grid-template-columns: 18px minmax(0, 1fr);
  gap: 8px;
  padding: 10px 10px 9px;
  border-bottom: 1px solid rgb(var(--ui-border) / 0.75);
  transition: background-color var(--ui-motion), opacity var(--ui-motion);
}

.triage-note:hover {
  background: rgb(var(--ui-muted) / 0.5);
}

.triage-note.is-active {
  background: rgb(var(--ui-primary) / 0.075);
  box-shadow: inset 3px 0 0 rgb(var(--ui-primary));
}

.triage-note.is-selected {
  background: rgb(var(--ui-primary) / 0.11);
}

.triage-note.is-loading {
  opacity: 0.55;
}

.triage-note > input {
  margin-top: 3px;
}

.triage-note-main {
  display: block;
  min-width: 0;
  padding: 0;
  border: 0;
  border-radius: 3px;
  background: transparent;
  text-align: left;
}

.triage-preview {
  display: -webkit-box;
  overflow: hidden;
  color: rgb(var(--ui-foreground));
  font-size: 12px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-word;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}

.triage-preview.is-deleted {
  color: rgb(var(--ui-muted-foreground));
  text-decoration: line-through;
}

.triage-note-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  margin-top: 6px;
}

.triage-state {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  white-space: nowrap;
  font-size: 10px;
  font-weight: 650;
  line-height: 1.4;
}

.triage-state::before {
  width: 5px;
  height: 5px;
  border-radius: 999px;
  background: currentColor;
  content: "";
}

.triage-state.is-warning {
  color: rgb(var(--ui-warning));
}

.triage-state.is-danger {
  color: rgb(var(--ui-destructive));
}

.triage-state.is-success {
  color: rgb(var(--ui-success));
}

.triage-state.is-null {
  color: rgb(var(--ui-muted-foreground));
}

.triage-tag {
  overflow: hidden;
  padding: 1px 4px;
  border-radius: 4px;
  background: rgb(var(--ui-muted));
  color: rgb(var(--ui-muted-foreground));
  font-size: 9px;
  line-height: 1.35;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.triage-note time {
  flex: none;
  color: rgb(var(--ui-muted-foreground));
  font-size: 9px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}

.triage-selection {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 42px;
  padding: 6px 9px;
  border-top: 1px solid rgb(var(--ui-border));
  background: rgb(var(--ui-muted) / 0.48);
  flex: none;
}

.triage-pagination {
  border-top: 1px solid rgb(var(--ui-border));
  background: rgb(var(--ui-card));
  flex: none;
}

.triage-reader {
  display: flex;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
}

.reader-topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  min-height: 46px;
  padding: 6px 12px 6px 22px;
  border-bottom: 1px solid rgb(var(--ui-border));
  flex: none;
}

.reader-scroll {
  min-height: 0;
  flex: 1;
  padding: 28px clamp(22px, 5vw, 62px) 50px;
  overflow-y: auto;
}

.reader-document {
  width: min(100%, 720px);
  margin: 0 auto;
}

@media (max-width: 768px) {
  .memo-description {
    display: none;
  }

  .memos-pagebar {
    align-items: flex-start;
    gap: 8px;
  }

  .memos-triage {
    grid-template-columns: minmax(0, 1fr);
  }

  .triage-queue {
    display: flex;
    gap: 4px;
    padding: 6px;
    overflow-x: auto;
    overflow-y: hidden;
    border-right: 0;
    border-bottom: 1px solid rgb(var(--ui-border));
  }

  .queue-heading,
  .queue-hint {
    display: none;
  }

  .queue-item {
    width: auto;
    min-width: max-content;
    padding: 0 9px;
  }

  .triage-list {
    border-right: 0;
  }

  .triage-reader {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .queue-item,
  .triage-note {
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
