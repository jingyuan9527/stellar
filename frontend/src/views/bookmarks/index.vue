<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import DropdownMenu from '@/components/ui/dropdown-menu/DropdownMenu.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import BookmarkCard from './components/BookmarkCard.vue'
import BookmarkEditModal from './components/BookmarkEditModal.vue'
import BatchCreateModal from './components/BatchCreateModal.vue'
import BatchCategoryModal from './components/BatchCategoryModal.vue'
import AiClassifyModal from './components/AiClassifyModal.vue'
import CategoryEditModal from './components/CategoryEditModal.vue'
import {
  getBookmarks, updateBookmark, deleteBookmark, deleteBookmarks,
  batchBookmarkVisibility, batchBookmarkSecret, batchBookmarkSummary, batchBookmarkCheck,
  refreshAllBookmarkSummary, checkAllBookmarks,
  getBookmarkCategories, deleteBookmarkCategory, importBookmarksHtml,
} from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory, BookmarkJobResult } from '@/types/api'
import { formatTime } from '@/utils/format'
import { linkHealth } from '@/utils/bookmarkHealth'
import { useBookmarkFavicon } from '@/utils/bookmarkFavicon'
import { iconMap } from '@/utils/icons'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useSettingStore } from '@/store/setting'
import { buildBookmarkFilterQuery } from './filterQuery'

const isMobile = useIsMobile()
const settingStore = useSettingStore()
const query = reactive({
  pageNum: 1,
  pageSize: 12,
  keyword: '',
  isPublic: undefined as number | undefined,
  isValid: undefined as number | undefined,
  isSecret: undefined as number | undefined,
  categoryId: undefined as number | undefined,
})
const list = ref<Bookmark[]>([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)
const checkedKeys = ref<number[]>([])
const categories = ref<BookmarkCategory[]>([])
const activeCategory = ref<number | undefined>(undefined)
const categoryDrawer = ref(false)

const viewFilter = ref<'all' | 'public' | 'private' | 'valid' | 'invalid' | 'secret'>('all')
const viewOptions = computed(() => {
  const options = [
    { label: '全部', value: 'all' }, { label: '公开', value: 'public' }, { label: '私有', value: 'private' },
    { label: '正常', value: 'valid' }, { label: '失效', value: 'invalid' },
  ]
  if (settingStore.secretEnabled) options.push({ label: '密藏', value: 'secret' })
  return options
})

const virtualGroups = computed(() => {
  const groups = [
    { key: 'all', label: '全部', icon: 'list' },
    { key: 'public', label: '公开', icon: 'eye' },
    { key: 'private', label: '私有', icon: 'lock' },
    { key: 'invalid', label: '失效', icon: 'closeCircle' },
    { key: 'uncategorized', label: '未分类', icon: 'folder' },
  ]
  if (settingStore.secretEnabled) groups.push({ key: 'secret', label: '密藏', icon: 'lock' })
  return groups
})

function applyViewFilter() {
  Object.assign(query, buildBookmarkFilterQuery(viewFilter.value))
  query.pageNum = 1
  load()
}

async function load(silent = false) {
  if (!silent) { loading.value = true; loadError.value = false }
  try {
    const res = await getBookmarks({
      pageNum: query.pageNum, pageSize: query.pageSize, keyword: query.keyword || undefined,
      isPublic: query.isPublic, isValid: query.isValid, isSecret: query.isSecret, categoryId: query.categoryId,
    })
    list.value = res.records
    total.value = res.total
    ensurePolling()
  } catch {
    if (!silent) loadError.value = true
  } finally {
    if (!silent) loading.value = false
  }
}

async function loadCategories() {
  try { categories.value = await getBookmarkCategories() } catch { /* 分类失败不阻塞列表 */ }
}

let searchTimer: ReturnType<typeof setTimeout> | undefined
function onSearch() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => { query.pageNum = 1; load() }, 300)
}
function clearSearch() { query.keyword = ''; query.pageNum = 1; load() }
function selectCategory(key: number | undefined) {
  activeCategory.value = key; query.categoryId = key; query.pageNum = 1; load(); categoryDrawer.value = false
}
function selectVirtual(g: { key: string }) {
  switch (g.key) {
    case 'all': viewFilter.value = 'all'; activeCategory.value = undefined; query.categoryId = undefined; break
    case 'public': viewFilter.value = 'public'; activeCategory.value = undefined; query.categoryId = undefined; break
    case 'private': viewFilter.value = 'private'; activeCategory.value = undefined; query.categoryId = undefined; break
    case 'invalid': viewFilter.value = 'invalid'; activeCategory.value = undefined; query.categoryId = undefined; break
    case 'uncategorized': viewFilter.value = 'all'; activeCategory.value = -1; query.categoryId = -1; break
    case 'secret': viewFilter.value = 'secret'; activeCategory.value = undefined; query.categoryId = undefined; break
  }
  query.isSecret = viewFilter.value === 'secret' ? 1 : undefined
  query.pageNum = 1
  load()
  categoryDrawer.value = false
}
function onPageChange(page: number) { query.pageNum = page; load() }
function onPageSizeChange(pageSize: number) { query.pageSize = pageSize; query.pageNum = 1; load() }
function isVirtualActive(key: string) {
  if (key === 'uncategorized') return activeCategory.value === -1
  if (key === 'secret') return activeCategory.value === undefined && viewFilter.value === 'secret'
  if (key === 'all') return activeCategory.value === undefined && viewFilter.value === 'all'
  if (key === 'public') return activeCategory.value === undefined && viewFilter.value === 'public'
  if (key === 'private') return activeCategory.value === undefined && viewFilter.value === 'private'
  if (key === 'invalid') return activeCategory.value === undefined && viewFilter.value === 'invalid'
  return false
}

onMounted(async () => {
  await settingStore.loadSecretEnabled()
  if (!settingStore.secretEnabled && viewFilter.value === 'secret') {
    viewFilter.value = 'all'; query.isSecret = undefined
  }
  load()
  loadCategories()
})

const editModalShow = ref(false)
const editing = ref<Bookmark | null>(null)
const batchCreateShow = ref(false)
const batchCategoryShow = ref(false)
const classifyShow = ref(false)
const catModalShow = ref(false)
const catEditing = ref<BookmarkCategory | null>(null)
const defaultCategoryId = computed(() => activeCategory.value && activeCategory.value !== -1 ? activeCategory.value : undefined)
function openCreate() { editing.value = null; editModalShow.value = true }
function openEdit(b: Bookmark) { editing.value = b; editModalShow.value = true }
function openBatchCreate() { batchCreateShow.value = true }
function openBatchCategory() { batchCategoryShow.value = true }
function openClassify() {
  if (!checkedKeys.value.length) return window.$message?.warning('请先勾选书签')
  if (checkedKeys.value.length > 50) return window.$message?.warning('AI 分类单次最多 50 条，请分批处理')
  classifyShow.value = true
}
function openCatCreate() { catEditing.value = null; catModalShow.value = true }
function openCategoryDrawer() { categoryDrawer.value = true }
function openCatEdit(c: BookmarkCategory) { catEditing.value = c; catModalShow.value = true }

const fileInput = ref<HTMLInputElement | null>(null)
const importing = ref(false)
const createCategories = ref(false)
async function onImportBookmarks(e: Event) {
  const target = e.target as HTMLInputElement
  const file = target.files?.[0]
  if (!file) return
  importing.value = true
  try {
    const res = await importBookmarksHtml(file, createCategories.value)
    window.$message?.success(`导入完成：成功 ${res.inserted} 条，失败 ${res.failed.length} 条`)
  } finally { importing.value = false; target.value = '' }
}

async function handleDelete(b: Bookmark) {
  await deleteBookmark(b.id)
  window.$message?.success('已删除')
  load(); loadCategories()
}
async function handleRefreshSummary(b: Bookmark) {
  const res = await batchBookmarkSummary([b.id])
  if (res.success > 0) window.$message?.success('简介已刷新')
  else window.$message?.error('刷新失败')
  load()
}
async function handleCheckLink(b: Bookmark) {
  const res = await batchBookmarkCheck([b.id])
  if (res.failed > 0) window.$message?.error('检测异常，请稍后重试')
  else if (res.invalid > 0) window.$message?.warning('检测完成：链接已失效')
  else window.$message?.success('检测完成：链接正常')
  load()
}
async function handleTogglePublic(b: Bookmark) {
  await updateBookmark(b.id, {
    url: b.url, title: b.title || '', summary: b.summary || '', note: b.note || '',
    categoryId: b.categoryId, isPublic: b.isPublic === 1 ? 0 : 1, isSecret: 0, isPinned: b.isPinned,
  })
  window.$message?.success(b.isPublic === 1 ? '已设为私有' : '已设为公开')
  load()
}

function onBatchCategoryDone() { checkedKeys.value = []; load(); loadCategories() }
async function handleBatchVisibility(isPublic: number) {
  await batchBookmarkVisibility([...checkedKeys.value], isPublic)
  window.$message?.success(isPublic === 1 ? '已批量设为公开' : '已批量设为私有')
  checkedKeys.value = []; load()
}
async function handleBatchSecret(isSecret: number) {
  await batchBookmarkSecret([...checkedKeys.value], isSecret)
  window.$message?.success(isSecret === 1 ? '已批量设为密藏' : '已批量移出密藏')
  checkedKeys.value = []; load()
}
async function handleBatchSummary() {
  const res = await batchBookmarkSummary([...checkedKeys.value])
  window.$message?.success(`刷新完成：成功 ${res.success}，失败 ${res.failed}`)
  checkedKeys.value = []; load()
}
async function handleBatchCheck() {
  const res = await batchBookmarkCheck([...checkedKeys.value])
  const text = checkDoneText(res)
  if (res.invalid > 0 || res.failed > 0) window.$message?.warning(text)
  else window.$message?.success(text)
  checkedKeys.value = []; load()
}
async function handleBatchDelete() {
  await deleteBookmarks([...checkedKeys.value])
  window.$message?.success('已批量删除')
  checkedKeys.value = []; load(); loadCategories()
}

const globalBusy = ref(false)
const confirmState = ref<{ title: string; text: string; confirmText: string; action: () => Promise<void> } | null>(null)
function askConfirm(title: string, text: string, confirmText: string, action: () => Promise<void>) {
  confirmState.value = { title, text, confirmText, action }
}
async function runConfirm() {
  const current = confirmState.value
  if (!current) return
  confirmState.value = null
  await current.action()
}
function handleRefreshAllSummary() {
  askConfirm('刷新全部 AI 简介', `将重新生成全部 ${total.value} 条书签的 AI 简介，消耗 AI 额度且耗时较长，确认继续？`, '确认刷新', async () => {
    globalBusy.value = true
    try {
      const res = await refreshAllBookmarkSummary()
      window.$message?.success(`刷新完成：成功 ${res.success}，失败 ${res.failed}`)
      load()
    } finally { globalBusy.value = false }
  })
}
function handleCheckAll() {
  askConfirm('检测全部链接', `将检测全部 ${total.value} 条书签的链接有效性，耗时较长，确认继续？`, '确认检测', async () => {
    globalBusy.value = true
    try {
      const res = await checkAllBookmarks()
      const text = checkDoneText(res)
      if (res.invalid > 0 || res.failed > 0) window.$message?.warning(text)
      else window.$message?.success(text)
      load()
    } finally { globalBusy.value = false }
  })
}
function handleDeleteCategory(c: BookmarkCategory) {
  askConfirm('删除分类', `删除「${c.name}」后，其下 ${c.count} 条书签将归入「未分类」，确认删除？`, '确认删除', async () => {
    await deleteBookmarkCategory(c.id)
    window.$message?.success('分类已删除')
    if (activeCategory.value === c.id) { activeCategory.value = undefined; query.categoryId = undefined }
    loadCategories(); load()
  })
}

const moreItems = computed(() => {
  const items = [
    { label: 'AI 智能分类', value: 'ai-classify' }, { label: '批量改分类', value: 'batch-category' },
    { label: '批量设为公开', value: 'batch-public' }, { label: '批量设为私有', value: 'batch-private' },
  ]
  if (settingStore.secretEnabled) items.push({ label: '批量设为密藏', value: 'batch-secret' }, { label: '批量移出密藏', value: 'batch-unsecret' })
  items.push({ label: '批量刷新简介', value: 'batch-summary' }, { label: '批量检测链接', value: 'batch-check' }, { label: '批量删除', value: 'batch-delete' })
  return items
})
function onMoreSelect(item: { value?: string }) {
  if (!checkedKeys.value.length) return window.$message?.warning('请先勾选书签')
  switch (item.value) {
    case 'batch-category': openBatchCategory(); break
    case 'batch-public': handleBatchVisibility(1); break
    case 'batch-private': handleBatchVisibility(0); break
    case 'batch-secret': handleBatchSecret(1); break
    case 'batch-unsecret': handleBatchSecret(0); break
    case 'batch-summary': handleBatchSummary(); break
    case 'batch-check': handleBatchCheck(); break
    case 'ai-classify': openClassify(); break
    case 'batch-delete': askConfirm('批量删除', `确认删除选中的 ${checkedKeys.value.length} 项？`, '确认删除', handleBatchDelete); break
  }
}
const globalToolItems = computed(() => {
  const items = [
    { label: '检测全部链接', value: 'check-all', disabled: globalBusy.value },
    { label: '刷新全部 AI 简介', value: 'summary-all', disabled: globalBusy.value },
    { label: '批量新增', value: 'batch-create' },
    { label: '管理分类', value: 'manage-categories' },
    { separator: true, label: '' },
    { label: '导入 HTML（仅书签）', value: 'import-html', disabled: importing.value },
    { label: '导入 HTML（按文件夹建分类）', value: 'import-html-folders', disabled: importing.value },
  ]
  if (importing.value) items.push({ label: '导入中…', value: 'importing', disabled: true })
  return items
})
function onGlobalToolSelect(item: { value?: string }) {
  if (item.value === 'check-all') handleCheckAll()
  else if (item.value === 'summary-all') handleRefreshAllSummary()
  else if (item.value === 'batch-create') openBatchCreate()
  else if (item.value === 'manage-categories') openCategoryDrawer()
  else if (item.value === 'import-html' || item.value === 'import-html-folders') {
    createCategories.value = item.value === 'import-html-folders'
    fileInput.value?.click()
  }
}
function cardMoreItems(b: Bookmark) {
  return [
    { label: '编辑', value: 'edit' }, { label: b.isPublic === 1 ? '设为私有' : '设为公开', value: 'toggle-public' },
    { label: '刷新 AI 简介', value: 'refresh-summary' }, { label: '检测链接', value: 'check-link' },
    { label: '删除', value: 'delete', danger: true },
  ]
}
function onCardMoreSelect(item: { value?: string }, b: Bookmark) {
  switch (item.value) {
    case 'edit': openEdit(b); break
    case 'toggle-public': handleTogglePublic(b); break
    case 'refresh-summary': handleRefreshSummary(b); break
    case 'check-link': handleCheckLink(b); break
    case 'delete': askConfirm('删除书签', '确认删除该书签？', '确认删除', async () => { await handleDelete(b) }); break
  }
}

const { faviconUrl, onFaviconError } = useBookmarkFavicon()
function categoryName(id: number | null) {
  if (id == null) return '未分类'
  return categories.value.find((c) => c.id === id)?.name || '未分类'
}
function checkDoneText(res: BookmarkJobResult) { return `检测完成：有效 ${res.valid}，失效 ${res.invalid}，异常 ${res.failed}` }
function statusTag(b: Bookmark) {
  if (b.isSecret === 1) return { text: '密藏', variant: 'warning' as const }
  if (b.isPublic === 1) return { text: '公开', variant: 'success' as const }
  return { text: '私有', variant: 'secondary' as const }
}
const hasPending = computed(() => list.value.some((b) => b.summaryStatus === 1 || b.checkStatus === 1))
let pollTimer: ReturnType<typeof setInterval> | undefined
function ensurePolling() {
  if (!hasPending.value && pollTimer) { clearInterval(pollTimer); pollTimer = undefined; return }
  if (hasPending.value && !pollTimer) {
    pollTimer = setInterval(() => {
      if (!hasPending.value) { clearInterval(pollTimer); pollTimer = undefined; return }
      load(true)
    }, 3000)
  }
}
onBeforeUnmount(() => { if (pollTimer) clearInterval(pollTimer) })
function toggleCheck(id: number) {
  const idx = checkedKeys.value.indexOf(id)
  if (idx >= 0) checkedKeys.value.splice(idx, 1); else checkedKeys.value.push(id)
}
const isAllChecked = computed(() => list.value.length > 0 && checkedKeys.value.length === list.value.length)
function toggleAll() { checkedKeys.value = isAllChecked.value ? [] : list.value.map((b) => b.id) }
</script>

<template>
  <main class="flex h-full min-h-0 min-w-0 flex-col overflow-hidden bg-background">
    <header class="shrink-0 border-b border-solid border-border bg-card/45">
      <div class="flex min-w-0 flex-wrap items-center gap-2 px-3 py-2.5 md:flex-nowrap md:px-4">
        <div class="flex shrink-0 items-baseline gap-2">
          <h1 class="m-0 text-base font-semibold tracking-[-0.02em] text-foreground">书签管理</h1>
          <span class="hidden text-xs tabular-nums text-muted-foreground sm:inline">{{ total }} 条</span>
        </div>

        <div class="order-3 flex w-full min-w-0 items-center gap-1 overflow-x-auto [scrollbar-width:none] md:order-none md:w-auto md:flex-1 [&::-webkit-scrollbar]:hidden">
          <button
            v-for="g in virtualGroups"
            :key="g.key"
            type="button"
            class="ui-focus inline-flex h-7 shrink-0 items-center gap-1.5 rounded-md border border-solid border-transparent px-2.5 text-xs font-medium transition-colors duration-ui"
            :class="isVirtualActive(g.key)
              ? 'bg-accent text-accent-foreground'
              : 'text-muted-foreground hover:bg-muted hover:text-foreground'"
            :aria-pressed="isVirtualActive(g.key)"
            @click="selectVirtual(g)"
          >
            <component :is="iconMap[g.icon]" class="size-3.5" aria-hidden="true" />
            {{ g.label }}
          </button>
          <span class="mx-1 h-4 w-px shrink-0 bg-border" aria-hidden="true" />
          <button
            v-for="c in categories"
            :key="c.id"
            type="button"
            class="ui-focus inline-flex h-7 shrink-0 items-center gap-1.5 rounded-md border border-solid border-transparent px-2.5 text-xs font-medium transition-colors duration-ui"
            :class="activeCategory === c.id
              ? 'bg-accent text-accent-foreground'
              : 'text-muted-foreground hover:bg-muted hover:text-foreground'"
            :aria-pressed="activeCategory === c.id"
            @click="selectCategory(c.id)"
          >
            <component :is="iconMap.folder" class="size-3.5" aria-hidden="true" />
            {{ c.name }}
            <span class="font-mono text-[10px] opacity-60">{{ c.count }}</span>
          </button>
          <Button variant="ghost" size="icon" class="size-7 shrink-0" aria-label="新增分类" title="新增分类" @click="openCatCreate">
            <component :is="iconMap.add" class="size-3.5" aria-hidden="true" />
          </Button>
        </div>

        <div class="ml-auto flex w-full min-w-0 items-center gap-2 lg:w-auto">
          <div class="relative min-w-0 flex-1 lg:w-[240px] lg:flex-none">
            <component :is="iconMap.search" class="pointer-events-none absolute left-3 top-2.5 size-4 text-muted-foreground" aria-hidden="true" />
            <Input
              v-model="query.keyword"
              type="search"
              aria-label="搜索书签"
              placeholder="搜索标题、网址或简介"
              class="h-9 pl-9 pr-9"
              @input="onSearch"
              @keydown.esc="clearSearch"
            />
            <button
              v-if="query.keyword"
              type="button"
              class="ui-focus absolute right-1.5 top-1.5 flex size-6 items-center justify-center rounded-sm text-muted-foreground hover:bg-muted hover:text-foreground"
              aria-label="清空搜索"
              @click="clearSearch"
            >
              <component :is="iconMap.close" class="size-3.5" aria-hidden="true" />
            </button>
          </div>
          <Select v-model="viewFilter" :options="viewOptions" class="w-[98px] shrink-0" trigger-label="视图筛选" @update:model-value="applyViewFilter" />
          <Button v-if="isMobile" variant="outline" size="icon" aria-label="分类" title="分类" @click="categoryDrawer = true">
            <component :is="iconMap.folder" class="size-4" aria-hidden="true" />
          </Button>
          <Button size="sm" @click="openCreate">
            <component :is="iconMap.add" class="size-4" aria-hidden="true" />
            新增书签
          </Button>
          <DropdownMenu :items="globalToolItems" align="end" @select="onGlobalToolSelect">
            <template #trigger>
              <Button variant="outline" size="sm" aria-label="更多全局操作">
                <span class="hidden sm:inline">更多</span>
                <component :is="iconMap.arrowDown" class="size-3.5" aria-hidden="true" />
              </Button>
            </template>
          </DropdownMenu>
          <input ref="fileInput" class="hidden" type="file" accept=".html,.htm" @change="onImportBookmarks" />
        </div>
      </div>
    </header>

    <section v-if="checkedKeys.length" class="flex shrink-0 flex-wrap items-center gap-2 border-b border-solid border-primary/30 bg-primary/5 px-3 py-2 md:px-4">
      <label class="flex items-center gap-1.5 text-xs">
        <input type="checkbox" :checked="isAllChecked" class="size-4 accent-primary" @change="toggleAll" />
        全选
      </label>
      <span class="text-xs text-muted-foreground">已选 {{ checkedKeys.length }} 项</span>
      <div v-if="!isMobile" class="ml-auto flex flex-wrap items-center justify-end gap-1.5">
        <Button size="sm" variant="outline" @click="openClassify">AI 分类</Button>
        <Button size="sm" variant="outline" @click="openBatchCategory">改分类</Button>
        <Button size="sm" variant="outline" @click="handleBatchVisibility(1)">公开</Button>
        <Button size="sm" variant="outline" @click="handleBatchVisibility(0)">私有</Button>
        <template v-if="settingStore.secretEnabled">
          <Button size="sm" variant="outline" @click="handleBatchSecret(1)">密藏</Button>
          <Button size="sm" variant="outline" @click="handleBatchSecret(0)">移出密藏</Button>
        </template>
        <Button size="sm" variant="outline" @click="handleBatchSummary">刷新简介</Button>
        <Button size="sm" variant="outline" @click="handleBatchCheck">检测链接</Button>
        <Button size="sm" variant="destructive" @click="askConfirm('批量删除', `确认删除选中的 ${checkedKeys.length} 项？`, '确认删除', handleBatchDelete)">删除</Button>
      </div>
      <DropdownMenu v-else :items="moreItems" class="ml-auto" @select="onMoreSelect">
        <template #trigger>
          <Button size="sm" variant="outline">更多 <component :is="iconMap.arrowDown" class="size-3.5" aria-hidden="true" /></Button>
        </template>
      </DropdownMenu>
    </section>

    <section class="min-h-0 flex-1 overflow-y-auto p-3 ui-scrollbar md:p-4" aria-live="polite">
      <div v-if="loadError" class="grid h-full place-items-center">
        <ErrorState description="书签加载失败，请稍后重试" @retry="load" />
      </div>
      <div v-else-if="!loading && !list.length" class="grid h-full place-items-center">
        <Empty :title="query.keyword ? '没有匹配的书签' : '还没有书签'" :description="query.keyword ? '换个关键词试试' : '点击上方新增书签开始收藏'">
          <div class="flex flex-col items-center gap-3">
            <p class="m-0 font-medium text-foreground">{{ query.keyword ? '没有匹配的书签' : '还没有书签' }}</p>
            <Button v-if="query.keyword" size="sm" variant="outline" @click="clearSearch">清空搜索</Button>
            <Button v-else size="sm" @click="openCreate">新增书签</Button>
          </div>
        </Empty>
      </div>
      <div v-else-if="loading" class="grid grid-cols-[repeat(auto-fill,minmax(290px,1fr))] gap-3" aria-label="正在加载书签">
        <div v-for="i in 8" :key="i" class="h-[164px] animate-pulse rounded-lg border border-solid border-border bg-muted motion-reduce:animate-none" />
      </div>
      <div v-else class="grid grid-cols-[repeat(auto-fill,minmax(290px,1fr))] gap-3">
        <BookmarkCard
          v-for="b in list"
          :key="b.id"
          :bookmark="b"
          :class="b.isValid === 0 ? 'opacity-55' : ''"
        >
          <template #leading>
            <input
              type="checkbox"
              :checked="checkedKeys.includes(b.id)"
              class="size-4 shrink-0 accent-primary"
              :aria-label="`选择 ${b.title || b.url}`"
              @change="toggleCheck(b.id)"
            />
          </template>
          <template #badge>
            <Badge :variant="statusTag(b).variant">{{ statusTag(b).text }}</Badge>
          </template>
          <template #summary>
            <div class="line-clamp-2 min-h-9 text-xs leading-[1.65] text-muted-foreground">
              <template v-if="b.summaryStatus === 1">简介生成中…</template>
              <template v-else-if="b.summary">{{ b.summary }}</template>
              <template v-else-if="b.summaryStatus === 3">
                <span class="text-destructive">生成失败</span>
                <button class="ui-focus text-primary underline-offset-2 hover:underline" @click="handleRefreshSummary(b)">重试</button>
              </template>
              <template v-else>
                暂无简介
                <button class="ui-focus text-primary underline-offset-2 hover:underline" @click="handleRefreshSummary(b)">生成</button>
              </template>
            </div>
          </template>
          <template #meta>
            <button
              class="ui-focus max-w-[40%] truncate rounded-sm px-1 py-0.5 text-[11px] text-muted-foreground hover:bg-muted"
              @click="selectCategory(b.categoryId ?? -1)"
            >
              {{ categoryName(b.categoryId) }}
            </button>
            <span
              class="inline-flex min-w-0 items-center gap-1 text-[10px] text-muted-foreground"
              :title="linkHealth(b).tip"
            >
              <span
                class="size-1.5 shrink-0 rounded-full"
                :class="linkHealth(b).level === 'ok' ? 'bg-success' : linkHealth(b).level === 'bad' ? 'bg-destructive' : 'bg-warning'"
              />
              <span class="truncate">{{ linkHealth(b).label }}</span>
            </span>
          </template>
          <template #actions>
            <template v-if="!isMobile">
              <Button variant="ghost" size="icon" class="size-7" aria-label="编辑书签" title="编辑" @click="openEdit(b)">
                <component :is="iconMap.settings" class="size-3.5" aria-hidden="true" />
              </Button>
              <Button variant="ghost" size="icon" class="size-7" aria-label="刷新 AI 简介" title="刷新 AI 简介" @click="handleRefreshSummary(b)">
                <component :is="iconMap.refresh" class="size-3.5" aria-hidden="true" />
              </Button>
              <Button variant="ghost" size="icon" class="size-7" aria-label="检测链接" title="检测链接" @click="handleCheckLink(b)">
                <component :is="iconMap.pulse" class="size-3.5" aria-hidden="true" />
              </Button>
              <Button variant="ghost" size="icon" class="size-7 text-destructive" aria-label="删除书签" title="删除" @click="askConfirm('删除书签', '确认删除该书签？', '确认删除', async () => { await handleDelete(b) })">
                <component :is="iconMap.trash" class="size-3.5" aria-hidden="true" />
              </Button>
            </template>
            <DropdownMenu v-else :items="cardMoreItems(b)" align="end" @select="(item) => onCardMoreSelect(item, b)">
              <template #trigger>
                <Button variant="ghost" size="icon" class="size-7" aria-label="更多操作">
                  <component :is="iconMap.ellipsis" class="size-4" aria-hidden="true" />
                </Button>
              </template>
            </DropdownMenu>
          </template>
        </BookmarkCard>
      </div>
    </section>

    <div class="shrink-0 bg-card/60">
      <TablePagination
        :page="query.pageNum"
        :page-size="query.pageSize"
        :total="total"
        :page-sizes="[12, 24, 48]"
        @page-change="onPageChange"
        @size-change="onPageSizeChange"
      />
    </div>

    <Drawer v-model:open="categoryDrawer" title="分类" class="w-full max-w-sm sm:w-80">
      <div class="flex flex-col gap-1">
        <button v-for="g in virtualGroups" :key="g.key" class="ui-focus flex items-center gap-2 border-0 rounded-md px-2 py-2 text-left text-sm transition-colors duration-ui" :class="isVirtualActive(g.key) ? 'bg-accent font-medium text-foreground' : 'bg-transparent text-muted-foreground hover:bg-muted hover:text-foreground'" @click="selectVirtual(g)">
          <component :is="iconMap[g.icon]" class="size-4" aria-hidden="true" />{{ g.label }}
        </button>
        <div class="my-2 h-px bg-border" />
        <div class="flex items-center justify-between text-xs font-semibold text-muted-foreground">
          自定义分类
          <Button variant="ghost" size="icon" class="size-7" aria-label="新增分类" @click="openCatCreate">
            <component :is="iconMap.add" class="size-4" aria-hidden="true" />
          </Button>
        </div>
        <div v-for="c in categories" :key="c.id" class="flex items-center gap-1">
          <button class="ui-focus flex min-w-0 flex-1 items-center gap-2 border-0 rounded-md bg-transparent px-2 py-2 text-left text-sm text-muted-foreground transition-colors duration-ui hover:bg-muted hover:text-foreground" @click="selectCategory(c.id)">
            <component :is="iconMap.folder" class="size-4" aria-hidden="true" />
            <span class="truncate">{{ c.name }}</span>
            <span class="ml-auto text-xs text-muted-foreground">{{ c.count }}</span>
          </button>
          <DropdownMenu :items="[{ label: '编辑', value: 'edit' }, { label: '删除', value: 'delete', danger: true }]" align="end" @select="(item) => item.value === 'edit' ? openCatEdit(c) : handleDeleteCategory(c)">
            <template #trigger>
              <Button variant="ghost" size="icon" class="size-7" :aria-label="`管理分类 ${c.name}`">
                <component :is="iconMap.ellipsis" class="size-3.5" aria-hidden="true" />
              </Button>
            </template>
          </DropdownMenu>
        </div>
      </div>
    </Drawer>

    <BookmarkEditModal v-model:show="editModalShow" :editing="editing" :categories="categories" :default-category-id="defaultCategoryId" @saved="() => { load(); loadCategories() }" />
    <BatchCreateModal v-model:show="batchCreateShow" :categories="categories" :default-category-id="defaultCategoryId" @created="() => { load(); loadCategories() }" />
    <BatchCategoryModal v-model:show="batchCategoryShow" :ids="checkedKeys" :categories="categories" @done="onBatchCategoryDone" />
    <AiClassifyModal v-model:show="classifyShow" :ids="checkedKeys" :bookmarks="list" :categories="categories" @applied="() => { checkedKeys = []; load(); loadCategories() }" />
    <CategoryEditModal v-model:show="catModalShow" :editing="catEditing" @saved="loadCategories" />

    <Dialog :open="!!confirmState" :title="confirmState?.title" :description="confirmState?.text" class="max-w-md" @update:open="(v) => { if (v === false) confirmState = null }">
      <template #footer><Button variant="outline" @click="confirmState = null">取消</Button><Button variant="destructive" @click="runConfirm">{{ confirmState?.confirmText }}</Button></template>
    </Dialog>
  </main>
</template>
