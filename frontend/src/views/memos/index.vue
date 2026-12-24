<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { renderMarkdown } from '@/utils/markdown'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import DropdownMenu, { type MenuItem } from '@/components/ui/dropdown-menu/DropdownMenu.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select, { type SelectOption } from '@/components/ui/select/Select.vue'
import Table from '@/components/ui/table/Table.vue'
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

const isMobile = useIsMobile()
const drawerWidth = computed(() => (isMobile.value ? '100%' : 660))
// 撑满视口：基于布局令牌 --content-height（header 56 + 多标签 40），再扣除内容区上下 padding（桌面 16×2 / 移动 12×2）
// 应用壳滚动容器不提供稳定的子级高度链，因此按视口计算，表格内部滚动。
const pageHeight = computed(() =>
  isMobile.value ? 'calc(var(--content-height) - 24px)' : 'calc(var(--content-height) - 32px)',
)

// 详情原文 Markdown 渲染：统一走 utils/markdown（sanitize 白名单净化，防外部内容 XSS）

/** 内容预览是否含图片/链接（Memos 笔记常见 ![图] 或裸 URL） */
function hasContentImage(content: string) {
  return content.includes('![')
}
function hasContentLink(content: string) {
  return /https?:\/\//.test(content)
}

/** 复制笔记 Markdown 原文（表格悬浮图标/移动卡片/详情抽屉三处共用） */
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

const moreOptions: MenuItem[] = [
  { label: '同步标签到 Memos', value: 'push' },
  { label: '重建RAG索引', value: 'rebuild' },
  { label: '设置', value: 'setting' },
]

function handleMoreSelect(item: MenuItem) {
  const key = item.value
  if (key === 'push') void handlePushTags()
  else if (key === 'rebuild') void handleRebuildRag()
  else if (key === 'setting') settingShow.value = true
}

// ===== RAG 索引状态（是否已构建：已向量化数/总数 + 上次全量重建时间）=====

const ragStatus = ref<{ total: number; embedded: number; pending: number; lastRebuildAt: string } | null>(null)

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

const statTags = computed(() => [
  { label: '总数', value: stats.value.total },
  { label: '存活', value: stats.value.active },
  { label: '已删', value: stats.value.deleted },
  { label: '未打标', value: stats.value.untagged },
  { label: '待写回', value: stats.value.pendingPush },
  { label: '冲突', value: stats.value.conflicts },
])

// ===== 列表 =====

const query = reactive({
  keyword: '',
  remoteDeleted: -1 as number,
  pageNum: 1,
  pageSize: 10,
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

/** 同步状态标签对（状态级冲突/本地编辑 + 写回级已同步/待写回）：桌面表格/移动卡片/详情抽屉三处共用 */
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
  checkedKeys.value = checked
    ? tableData.value.filter((row) => !checkedKeys.value.includes(row.id)).map((row) => row.id).concat(checkedKeys.value)
    : []
}

/** 移动端卡片勾选（AI 打标签用） */
function toggleCheck(id: number, checked: boolean) {
  if (checked) {
    if (!checkedKeys.value.includes(id)) checkedKeys.value.push(id)
  } else {
    checkedKeys.value = checkedKeys.value.filter((k) => k !== id)
  }
}

const pagination = usePagedTable(loadData, { query })

async function loadData() {
  loading.value = true
  try {
    const r = await getMemosPage({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      remoteDeleted: query.remoteDeleted === -1 ? undefined : query.remoteDeleted,
    })
    tableData.value = r.records
    total.value = r.total
    pagination.itemCount = r.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  pagination.page = 1
  loadData()
}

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
})
</script>

<!-- 单一根节点：多个根会卡死 BasicLayout 的 Transition out-in（leave 过渡无法落根元素，新组件永不挂载） -->
<template>
  <div class="memos-root">
    <div class="memos-page" :style="{ height: pageHeight }">
      <header class="memo-page-heading pt-1">
        <p class="m-0 text-xs font-medium uppercase tracking-[0.16em] text-primary/70">A quiet backup</p>
        <div class="mt-2 flex flex-wrap items-end justify-between gap-3">
          <div>
            <h1 class="m-0 text-3xl font-semibold tracking-[-0.04em] text-foreground">Memos 同步</h1>
            <p class="mb-0 mt-2 text-sm leading-7 text-muted-foreground">把散落的笔记备份下来，也可以继续标注、编辑和写回。</p>
          </div>
        </div>
      </header>
      <Card class="flex-none p-4 shadow-none">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div class="flex flex-wrap items-center gap-2">
            <Button :disabled="pulling" @click="handlePull">
              <component :is="iconMap.sync" class="size-4" aria-hidden="true" />
              {{ pulling ? '同步中…' : '立即同步' }}
            </Button>
            <Button
              variant="secondary"
              :disabled="tagging || checkedKeys.length === 0"
              @click="openTagModal"
            >
              AI 打标签<span v-if="checkedKeys.length"> ({{ checkedKeys.length }})</span>
            </Button>

            <DropdownMenu
              v-if="isMobile"
              :items="moreOptions"
              @select="handleMoreSelect"
            >
              <template #trigger>
                <Button variant="outline" :disabled="pushing || rebuilding">
                  <component :is="iconMap.ellipsis" class="size-4" aria-hidden="true" />
                  更多
                </Button>
              </template>
            </DropdownMenu>
            <template v-else>
              <Button variant="outline" :disabled="pushing" @click="handlePushTags">
                {{ pushing ? '写回中…' : '同步标签到 Memos' }}
              </Button>
              <Button variant="outline" :disabled="rebuilding" @click="handleRebuildRag">
                {{ rebuilding ? '重建中…' : '重建 RAG 索引' }}
              </Button>
              <Button variant="ghost" @click="settingShow = true">
                <component :is="iconMap.settings" class="size-4" aria-hidden="true" />
                设置
              </Button>
            </template>
          </div>

          <div class="flex flex-wrap items-center gap-1.5">
            <template v-if="isMobile">
              <Badge variant="secondary">总数 {{ stats.total }}</Badge>
              <Badge variant="warning">待写回 {{ stats.pendingPush }}</Badge>
              <button
                v-if="stats.conflicts > 0"
                type="button"
                class="ui-focus rounded-full"
                @click="openConflictModal"
              >
                <Badge variant="destructive">冲突 {{ stats.conflicts }}</Badge>
              </button>
            </template>
            <template v-else>
              <Badge
                v-for="item in statTags"
                :key="item.label"
                variant="secondary"
              >
                {{ item.label }} {{ item.value }}
              </Badge>
            </template>
            <template v-if="ragStatus">
              <Badge :variant="ragStatus.pending === 0 ? 'success' : 'warning'">
                RAG 索引 {{ ragStatus.embedded }}/{{ ragStatus.total }}
              </Badge>
              <span v-if="ragStatus.lastRebuildAt" class="text-xs text-muted-foreground">
                上次重建 {{ formatTime(ragStatus.lastRebuildAt) }}
              </span>
            </template>
          </div>
        </div>
      </Card>

      <Card class="flex-none p-4 shadow-none">
        <div class="flex items-start justify-between gap-3">
          <h2 class="m-0 text-sm font-semibold text-foreground">同步状态</h2>
          <Button variant="ghost" size="sm" @click="openSyncLogDrawer">查看记录</Button>
        </div>
        <div v-if="latestSync" class="mt-3 flex flex-wrap items-center gap-2 text-sm">
          <Badge :variant="latestSync.triggerType === 'scheduled' ? 'secondary' : 'outline'">
            {{ syncTriggerLabel[latestSync.triggerType] }}
          </Badge>
          <Badge :variant="badgeVariant(syncStatusMeta[latestSync.status]?.type === 'error' ? 'error' : syncStatusMeta[latestSync.status]?.type === 'warning' ? 'warning' : 'success')">
            {{ syncStatusMeta[latestSync.status]?.label ?? latestSync.status }}
          </Badge>
          <span class="text-muted-foreground">
            {{ relativeTime(latestSync.createTime) }}
            <span class="text-xs">({{ formatTime(latestSync.createTime) }})</span>
            · 耗时 {{ formatDuration(latestSync.durationMs) }}
          </span>
          <span class="w-full text-muted-foreground">
            拉取 {{ latestSync.fetched }} · 新增 {{ latestSync.created }} · 更新 {{ latestSync.updated }}
            · 标记删除 {{ latestSync.markedDeleted }}
            <span :class="latestSync.errors > 0 ? 'font-medium text-destructive' : ''">
              · 失败 {{ latestSync.errors }}
            </span>
          </span>
          <span v-if="latestSync.errorMessage" class="w-full text-destructive">
            原因：{{ latestSync.errorMessage }}
          </span>
        </div>
        <p v-else class="mb-0 mt-3 text-sm text-muted-foreground">
          暂无同步记录，点「立即同步」或等每 4 小时定时同步后查看。
        </p>
      </Card>

      <Card class="flex min-h-0 flex-1 flex-col shadow-none">
        <div class="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 class="m-0 text-sm font-semibold text-foreground">笔记备份</h2>
            <p class="mb-0 mt-1 text-xs text-muted-foreground">
              共 {{ total }} 条；勾选后可批量 AI 打标签。
            </p>
          </div>
          <form class="flex w-full flex-wrap items-center gap-2 sm:w-auto" role="search" @submit.prevent="handleSearch">
            <Input
              v-model="query.keyword"
              class="min-w-0 flex-1 sm:w-64 sm:flex-none"
              placeholder="搜索内容 / UID / 标签，空格或逗号分隔多词"
              aria-label="搜索笔记"
            />
            <Select
              v-model="deletedFilter"
              :options="deletedOptions"
              class="w-32"
              placeholder="远端状态"
            />
            <Button type="submit" size="sm">查询</Button>
          </form>
        </div>

        <div class="mt-4 min-h-0 flex-1">
          <ErrorState v-if="loadError" @retry="loadData" />
          <template v-else>
            <div v-if="!isMobile" class="flex h-full min-h-[200px] flex-col overflow-hidden rounded-lg border border-solid border-border">
              <div class="min-h-0 flex-1 overflow-auto ui-scrollbar" :aria-busy="loading">
                <Table class="min-w-[840px]">
                  <thead class="sticky top-0 z-10 bg-muted text-xs text-muted-foreground">
                    <tr>
                      <th class="w-10 px-3 py-2.5">
                        <input
                          type="checkbox"
                          :checked="tableData.length > 0 && tableData.every((row) => checkedKeys.includes(row.id))"
                          aria-label="全选当前页"
                          class="ui-focus accent-primary"
                          @change="toggleAllRows(($event.target as HTMLInputElement).checked)"
                        />
                      </th>
                      <th class="min-w-80 px-3 py-2.5 font-medium">内容</th>
                      <th class="w-44 px-3 py-2.5 font-medium">标签</th>
                      <th class="w-32 px-3 py-2.5 font-medium">同步状态</th>
                      <th class="w-24 px-3 py-2.5 font-medium">远端状态</th>
                      <th class="w-36 px-3 py-2.5 text-right font-medium">操作</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-if="loading && !tableData.length">
                      <td colspan="6" class="p-4">
                        <div class="space-y-2">
                          <div v-for="item in 5" :key="item" class="h-8 animate-pulse rounded-md bg-muted motion-reduce:animate-none" />
                        </div>
                      </td>
                    </tr>
                    <tr v-else-if="!tableData.length">
                      <td colspan="6" class="p-6">
                        <Empty title="暂无笔记" description="同步 Memos 或调整筛选条件后查看。" />
                      </td>
                    </tr>
                    <tr
                      v-for="row in tableData"
                      v-else
                      :key="row.id"
                      class="border-t border-solid border-border align-top"
                      :class="row.remoteDeleted === 1 ? 'text-muted-foreground line-through' : 'text-foreground'"
                    >
                      <td class="px-3 py-3">
                        <input
                          type="checkbox"
                          :checked="checkedKeys.includes(row.id)"
                          :aria-label="`勾选笔记 ${row.id}`"
                          class="ui-focus accent-primary"
                          @change="toggleCheck(row.id, ($event.target as HTMLInputElement).checked)"
                        />
                      </td>
                      <td class="px-3 py-3">
                        <div class="flex items-start gap-1.5">
                          <p
                            v-if="row.content"
                            class="m-0 line-clamp-2 min-w-0 flex-1 whitespace-pre-wrap break-words leading-6"
                            :title="row.content"
                          >
                            <template v-for="(part, index) in splitHighlight(row.content, query.keyword)" :key="index">
                              <mark v-if="part.hit" class="rounded-sm bg-warning/20 px-0.5 text-inherit">{{ part.text }}</mark>
                              <template v-else>{{ part.text }}</template>
                            </template>
                          </p>
                          <span v-else class="text-muted-foreground">-</span>
                          <component :is="iconMap.image" v-if="hasContentImage(row.content)" class="mt-0.5 size-3.5 shrink-0 text-warning" aria-label="含图片" />
                          <component :is="iconMap.link" v-if="hasContentLink(row.content)" class="mt-0.5 size-3.5 shrink-0 text-primary" aria-label="含链接" />
                          <Button
                            v-if="row.content"
                            variant="ghost"
                            size="icon"
                            class="size-6 shrink-0 border-0 text-muted-foreground"
                            aria-label="复制笔记原文"
                            title="复制原文"
                            @click="copyMemoContent(row.content)"
                          >
                            <component :is="iconMap.copy" class="size-3.5" aria-hidden="true" />
                          </Button>
                        </div>
                      </td>
                      <td class="px-3 py-3">
                        <div v-if="row.tags.length" class="flex flex-wrap gap-1">
                          <Badge v-for="tag in row.tags.slice(0, 3)" :key="tag" variant="secondary">#{{ tag }}</Badge>
                          <Badge v-if="row.tags.length > 3" variant="outline">+{{ row.tags.length - 3 }}</Badge>
                        </div>
                        <span v-else class="text-muted-foreground">-</span>
                      </td>
                      <td class="px-3 py-3">
                        <div class="flex flex-wrap gap-1">
                          <Badge v-for="tag in syncTagsOf(row)" :key="tag.label" :variant="badgeVariant(tag.type)">
                            {{ tag.label }}
                          </Badge>
                        </div>
                      </td>
                      <td class="px-3 py-3">
                        <Badge :variant="row.remoteDeleted === 1 ? 'destructive' : 'success'">
                          {{ row.remoteDeleted === 1 ? '已删除' : '存活' }}
                        </Badge>
                      </td>
                      <td class="px-3 py-3">
                        <div class="flex justify-end gap-1">
                          <Button variant="ghost" size="sm" @click="viewDetail(row)">
                            <component :is="iconMap.eye" class="size-3.5" aria-hidden="true" />
                            查看
                          </Button>
                          <Button
                            v-if="hasLocalDivergence(row)"
                            variant="ghost"
                            size="sm"
                            :disabled="applyingRemoteId === row.id"
                            @click="requestApplyRemote(row)"
                          >
                            以远端为准
                          </Button>
                        </div>
                      </td>
                    </tr>
                  </tbody>
                </Table>
              </div>
              <TablePagination
                v-if="total > 0"
                :page="pagination.page"
                :page-size="pagination.pageSize"
                :total="total"
                @page-change="(page) => { pagination.page = page; query.pageNum = page; loadData() }"
                @size-change="(size) => { pagination.pageSize = size; pagination.page = 1; query.pageSize = size; query.pageNum = 1; loadData() }"
              />
            </div>

            <div v-else class="flex h-full min-h-0 flex-col">
              <div class="flex min-h-0 flex-1 flex-col gap-2 overflow-y-auto ui-scrollbar p-0.5" :aria-busy="loading">
                <template v-if="loading && !tableData.length">
                  <div v-for="item in 4" :key="item" class="h-28 animate-pulse rounded-lg bg-muted motion-reduce:animate-none" />
                </template>
                <Empty
                  v-else-if="!tableData.length"
                  title="暂无笔记"
                  description="同步 Memos 或调整筛选条件后查看。"
                />
                <article
                  v-for="row in tableData"
                  v-else
                  :key="row.id"
                  class="rounded-lg border border-solid border-border bg-background p-3"
                  :class="row.remoteDeleted === 1 ? 'text-muted-foreground' : ''"
                >
                  <div class="flex items-start gap-2">
                    <input
                      type="checkbox"
                      :checked="checkedKeys.includes(row.id)"
                      :aria-label="`勾选笔记 ${row.id}`"
                      class="ui-focus mt-1 accent-primary"
                      @change="toggleCheck(row.id, ($event.target as HTMLInputElement).checked)"
                    />
                    <button
                      v-if="row.content"
                      type="button"
                      class="ui-focus min-w-0 flex-1 rounded-sm bg-transparent p-0 text-left text-sm leading-6 text-inherit"
                      @click="viewDetail(row)"
                    >
                      <span
                        class="line-clamp-3 break-words"
                        :class="row.remoteDeleted === 1 ? 'line-through' : ''"
                      >
                        <template v-for="(part, index) in splitHighlight(row.content, query.keyword)" :key="index">
                          <mark v-if="part.hit" class="rounded-sm bg-warning/20 px-0.5 text-inherit">{{ part.text }}</mark>
                          <template v-else>{{ part.text }}</template>
                        </template>
                      </span>
                    </button>
                    <span v-else class="flex-1 text-sm text-muted-foreground">-</span>
                    <Button
                      v-if="row.content"
                      variant="ghost"
                      size="icon"
                      class="size-7 shrink-0 border-0 text-muted-foreground"
                      aria-label="复制笔记原文"
                      @click="copyMemoContent(row.content)"
                    >
                      <component :is="iconMap.copy" class="size-3.5" aria-hidden="true" />
                    </Button>
                  </div>
                  <div class="mt-2 flex flex-wrap items-center gap-1 pl-5">
                    <Badge v-for="tag in row.tags.slice(0, 3)" :key="tag" variant="secondary">#{{ tag }}</Badge>
                    <Badge v-if="row.tags.length > 3" variant="outline">+{{ row.tags.length - 3 }}</Badge>
                    <Badge v-for="tag in syncTagsOf(row)" :key="tag.label" :variant="badgeVariant(tag.type)">
                      {{ tag.label }}
                    </Badge>
                    <Badge :variant="row.remoteDeleted === 1 ? 'destructive' : 'success'">
                      {{ row.remoteDeleted === 1 ? '已删' : '存活' }}
                    </Badge>
                    <Button
                      v-if="hasLocalDivergence(row)"
                      variant="ghost"
                      size="sm"
                      :disabled="applyingRemoteId === row.id"
                      @click="requestApplyRemote(row)"
                    >
                      以远端为准
                    </Button>
                    <span class="ml-auto text-xs text-muted-foreground">
                      {{ formatTime(row.remoteUpdateTime || row.createTime) }}
                    </span>
                  </div>
                </article>
              </div>
              <TablePagination
                v-if="total > 0"
                :page="pagination.page"
                :page-size="pagination.pageSize"
                :total="total"
                @page-change="(page) => { pagination.page = page; query.pageNum = page; loadData() }"
                @size-change="(size) => { pagination.pageSize = size; pagination.page = 1; query.pageSize = size; query.pageNum = 1; loadData() }"
              />
            </div>
          </template>
        </div>
      </Card>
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
  min-width: 0;
  flex-direction: column;
  gap: 1rem;
}

.memo-page-heading {
  flex: none;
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
