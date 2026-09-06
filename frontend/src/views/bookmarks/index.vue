<script setup lang="ts">
import { computed, h, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  NButton, NInput, NSelect, NTag, NDrawer, NDrawerContent, NIcon,
  NSpace, NPopconfirm, NDropdown, NCheckbox,
  NEmpty, NTooltip, useMessage, useDialog,
} from 'naive-ui'
import type { DropdownOption, SelectOption } from 'naive-ui'
import BrandEmpty from '@/components/BrandEmpty.vue'
import StateError from '@/components/StateError.vue'
import BookmarkEditModal from './components/BookmarkEditModal.vue'
import BatchCreateModal from './components/BatchCreateModal.vue'
import BatchCategoryModal from './components/BatchCategoryModal.vue'
import AiClassifyModal from './components/AiClassifyModal.vue'
import CategoryEditModal from './components/CategoryEditModal.vue'
import {
  getBookmarks, updateBookmark, deleteBookmark, deleteBookmarks,
  batchBookmarkVisibility, batchBookmarkSecret, batchBookmarkSummary, batchBookmarkCheck,
  refreshAllBookmarkSummary, checkAllBookmarks,
  getBookmarkCategories,
  deleteBookmarkCategory, reorderBookmarkCategories, importBookmarksHtml,
} from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory, BookmarkJobResult } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'
import { linkHealth } from '@/utils/bookmarkHealth'
import { useBookmarkFavicon } from '@/utils/bookmarkFavicon'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useSettingStore } from '@/store/setting'

const message = useMessage()
const dialog = useDialog()
const isMobile = useIsMobile()
const settingStore = useSettingStore()

// ===== 查询状态 =====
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

// ===== 分类 =====
const categories = ref<BookmarkCategory[]>([])
const activeCategory = ref<number | undefined>(undefined)
const categoryDrawer = ref(false)

// 虚拟分组：全部/公开/私有/失效/未分类/密藏
// 密藏总开关关闭时剔除「密藏」——它是密藏书签在后台的唯一入口
//（默认列表 isSecret=0，密藏书签本就不出现在其他分组里）
const virtualGroups = computed(() => {
  const groups = [
    { key: 'all', label: '全部', icon: 'list' },
    { key: 'public', label: '公开', icon: 'eye' },
    { key: 'private', label: '私有', icon: 'lock' },
    { key: 'invalid', label: '失效', icon: 'closeCircle' },
    { key: 'uncategorized', label: '未分类', icon: 'folder' },
  ]
  if (settingStore.secretEnabled) {
    groups.push({ key: 'secret', label: '密藏', icon: 'lock' })
  }
  return groups
})

// ===== 视图筛选 =====
const viewFilter = ref<'all' | 'public' | 'private' | 'valid' | 'invalid' | 'secret'>('all')
const viewOptions = computed<SelectOption[]>(() => {
  const options: SelectOption[] = [
    { label: '全部', value: 'all' },
    { label: '公开', value: 'public' },
    { label: '私有', value: 'private' },
    { label: '正常', value: 'valid' },
    { label: '失效', value: 'invalid' },
  ]
  if (settingStore.secretEnabled) {
    options.push({ label: '密藏', value: 'secret' })
  }
  return options
})

function applyViewFilter() {
  query.isPublic = viewFilter.value === 'public' ? 1 : viewFilter.value === 'private' ? 0 : undefined
  query.isValid = viewFilter.value === 'valid' ? 1 : viewFilter.value === 'invalid' ? 0 : undefined
  query.isSecret = viewFilter.value === 'secret' ? 1 : undefined
  query.pageNum = 1
  load()
}

// ===== 加载 =====
async function load(silent = false) {
  if (!silent) {
    loading.value = true
    loadError.value = false
  }
  try {
    const res = await getBookmarks({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      isPublic: query.isPublic,
      isValid: query.isValid,
      isSecret: query.isSecret,
      categoryId: query.categoryId,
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
  try {
    categories.value = await getBookmarkCategories()
  } catch {
    // 分类加载失败不阻塞主列表
  }
}

let searchTimer: ReturnType<typeof setTimeout> | undefined
function onSearch() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    query.pageNum = 1
    load()
  }, 300)
}

function clearSearch() {
  query.keyword = ''
  query.pageNum = 1
  load()
}

function selectCategory(key: number | undefined) {
  activeCategory.value = key
  query.categoryId = key
  query.pageNum = 1
  load()
  categoryDrawer.value = false
}

function selectVirtual(g: { key: string }) {
  switch (g.key) {
    case 'all':
      viewFilter.value = 'all'
      activeCategory.value = undefined
      query.categoryId = undefined
      break
    case 'public':
      viewFilter.value = 'public'
      activeCategory.value = undefined
      query.categoryId = undefined
      break
    case 'private':
      viewFilter.value = 'private'
      activeCategory.value = undefined
      query.categoryId = undefined
      break
    case 'invalid':
      viewFilter.value = 'invalid'
      activeCategory.value = undefined
      query.categoryId = undefined
      break
    case 'uncategorized':
      viewFilter.value = 'all'
      activeCategory.value = -1
      query.categoryId = -1
      break
    case 'secret':
      viewFilter.value = 'secret'
      activeCategory.value = undefined
      query.categoryId = undefined
      break
  }
  query.isSecret = viewFilter.value === 'secret' ? 1 : undefined
  query.pageNum = 1
  load()
  categoryDrawer.value = false
}

function onPageChange(page: number) {
  query.pageNum = page
  load()
}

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
  // 先确定密藏开关，再决定查什么：关闭时需把停留在「密藏」的筛选兜底重置为「全部」，
  // 否则会以 isSecret=1 继续查询，页面显示密藏内容却没有任何入口能切走
  await settingStore.loadSecretEnabled()
  if (!settingStore.secretEnabled && viewFilter.value === 'secret') {
    viewFilter.value = 'all'
    query.isSecret = undefined
  }
  load()
  loadCategories()
})

// ===== 弹窗控制（表单/校验/API 已收敛进 components/ 各弹窗组件） =====
const editModalShow = ref(false)
const editing = ref<Bookmark | null>(null)
const batchCreateShow = ref(false)
const batchCategoryShow = ref(false)
const classifyShow = ref(false)
const catModalShow = ref(false)
const catEditing = ref<BookmarkCategory | null>(null)

/** 新增/批量新增默认分类：随当前左侧分类筛选（未分类 -1 视为未选） */
const defaultCategoryId = computed(() =>
  activeCategory.value && activeCategory.value !== -1 ? activeCategory.value : undefined)

function openCreate() {
  editing.value = null
  editModalShow.value = true
}

function openEdit(b: Bookmark) {
  editing.value = b
  editModalShow.value = true
}

function openBatchCreate() {
  batchCreateShow.value = true
}

function openBatchCategory() {
  batchCategoryShow.value = true
}

function openClassify() {
  if (checkedKeys.value.length === 0) {
    message.warning('请先勾选书签')
    return
  }
  if (checkedKeys.value.length > 50) {
    message.warning('AI 分类单次最多 50 条，请分批处理')
    return
  }
  classifyShow.value = true
}

function openCatCreate() {
  catEditing.value = null
  catModalShow.value = true
}

function openCatEdit(c: BookmarkCategory) {
  catEditing.value = c
  catModalShow.value = true
}

/** HTML 书签文件导入（工具栏入口） */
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
    message.success(`导入完成：成功 ${res.inserted} 条，失败 ${res.failed.length} 条`)
  } catch {
    // 拦截器已提示
  } finally {
    importing.value = false
    target.value = ''
  }
}

// ===== 单条操作 =====
async function handleDelete(b: Bookmark) {
  await deleteBookmark(b.id)
  message.success('已删除')
  load()
  loadCategories()
}

async function handleRefreshSummary(b: Bookmark) {
  const res = await batchBookmarkSummary([b.id])
  if (res.success > 0) message.success('简介已刷新')
  else message.error('刷新失败')
  load()
}

async function handleCheckLink(b: Bookmark) {
  const res = await batchBookmarkCheck([b.id])
  if (res.failed > 0) message.error('检测异常，请稍后重试')
  else if (res.invalid > 0) message.warning('检测完成：链接已失效')
  else message.success('检测完成：链接正常')
  load()
}

async function handleTogglePublic(b: Bookmark) {
  await updateBookmark(b.id, {
    url: b.url,
    title: b.title || '',
    summary: b.summary || '',
    note: b.note || '',
    categoryId: b.categoryId,
    isPublic: b.isPublic === 1 ? 0 : 1,
    isSecret: 0,
    isPinned: b.isPinned,
  })
  message.success(b.isPublic === 1 ? '已设为私有' : '已设为公开')
  load()
}

// ===== 批量操作 =====
function onBatchCategoryDone() {
  checkedKeys.value = []
  load()
  loadCategories()
}

async function handleBatchVisibility(isPublic: number) {
  await batchBookmarkVisibility([...checkedKeys.value], isPublic)
  message.success(isPublic === 1 ? '已批量设为公开' : '已批量设为私有')
  checkedKeys.value = []
  load()
}

async function handleBatchSecret(isSecret: number) {
  await batchBookmarkSecret([...checkedKeys.value], isSecret)
  message.success(isSecret === 1 ? '已批量设为密藏' : '已批量移出密藏')
  checkedKeys.value = []
  load()
}

async function handleBatchSummary() {
  const res = await batchBookmarkSummary([...checkedKeys.value])
  message.success(`刷新完成：成功 ${res.success}，失败 ${res.failed}`)
  checkedKeys.value = []
  load()
}

async function handleBatchCheck() {
  const res = await batchBookmarkCheck([...checkedKeys.value])
  const text = checkDoneText(res)
  if (res.invalid > 0 || res.failed > 0) message.warning(text)
  else message.success(text)
  checkedKeys.value = []
  load()
}

async function handleBatchDelete() {
  await deleteBookmarks([...checkedKeys.value])
  message.success('已批量删除')
  checkedKeys.value = []
  load()
  loadCategories()
}

// ===== 全局 AI =====
const globalBusy = ref(false)
async function handleRefreshAllSummary() {
  dialog.warning({
    title: '刷新全部 AI 简介',
    content: `将重新生成全部 ${total.value} 条书签的 AI 简介，消耗 AI 额度且耗时较长，确认继续？`,
    positiveText: '确认刷新',
    negativeText: '取消',
    onPositiveClick: async () => {
      globalBusy.value = true
      try {
        const res = await refreshAllBookmarkSummary()
        message.success(`刷新完成：成功 ${res.success}，失败 ${res.failed}`)
        load()
      } finally {
        globalBusy.value = false
      }
    },
  })
}

async function handleCheckAll() {
  dialog.warning({
    title: '检测全部链接',
    content: `将检测全部 ${total.value} 条书签的链接有效性，耗时较长，确认继续？`,
    positiveText: '确认检测',
    negativeText: '取消',
    onPositiveClick: async () => {
      globalBusy.value = true
      try {
        const res = await checkAllBookmarks()
        const text = checkDoneText(res)
        if (res.invalid > 0 || res.failed > 0) message.warning(text)
        else message.success(text)
        load()
      } finally {
        globalBusy.value = false
      }
    },
  })
}

// ===== 分类管理（弹窗表单已收敛进 CategoryEditModal） =====

async function handleDeleteCategory(c: BookmarkCategory) {
  dialog.warning({
    title: '删除分类',
    content: `删除「${c.name}」后，其下 ${c.count} 条书签将归入「未分类」，确认删除？`,
    positiveText: '确认删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      await deleteBookmarkCategory(c.id)
      message.success('分类已删除')
      if (activeCategory.value === c.id) {
        activeCategory.value = undefined
        query.categoryId = undefined
      }
      loadCategories()
      load()
    },
  })
}

// ===== 移动端更多菜单 =====
const moreOptions = computed<DropdownOption[]>(() => {
  const options: DropdownOption[] = [
    { label: 'AI 智能分类', key: 'ai-classify' },
    { label: '批量改分类', key: 'batch-category' },
    { label: '批量设为公开', key: 'batch-public' },
    { label: '批量设为私有', key: 'batch-private' },
  ]
  if (settingStore.secretEnabled) {
    options.push(
      { label: '批量设为密藏', key: 'batch-secret' },
      { label: '批量移出密藏', key: 'batch-unsecret' },
    )
  }
  options.push(
    { label: '批量刷新简介', key: 'batch-summary' },
    { label: '批量检测链接', key: 'batch-check' },
    { label: '批量删除', key: 'batch-delete' },
  )
  return options
})

function onMoreSelect(key: string) {
  if (checkedKeys.value.length === 0) {
    message.warning('请先勾选书签')
    return
  }
  switch (key) {
    case 'batch-category': openBatchCategory(); break
    case 'batch-public': handleBatchVisibility(1); break
    case 'batch-private': handleBatchVisibility(0); break
    case 'batch-secret': handleBatchSecret(1); break
    case 'batch-unsecret': handleBatchSecret(0); break
    case 'batch-summary': handleBatchSummary(); break
    case 'batch-check': handleBatchCheck(); break
    case 'batch-delete': handleBatchDelete(); break
    case 'ai-classify': openClassify(); break
  }
}

// ===== 卡片操作菜单（移动端）=====
function cardMoreOptions(b: Bookmark): DropdownOption[] {
  return [
    { label: '编辑', key: 'edit' },
    { label: b.isPublic === 1 ? '设为私有' : '设为公开', key: 'toggle-public' },
    { label: '刷新 AI 简介', key: 'refresh-summary' },
    { label: '检测链接', key: 'check-link' },
    { label: '删除', key: 'delete' },
  ]
}

function onCardMoreSelect(key: string, b: Bookmark) {
  switch (key) {
    case 'edit': openEdit(b); break
    case 'toggle-public': handleTogglePublic(b); break
    case 'refresh-summary': handleRefreshSummary(b); break
    case 'check-link': handleCheckLink(b); break
    case 'delete': handleDelete(b); break
  }
}

// ===== 工具函数 =====
const { faviconUrl, onFaviconError } = useBookmarkFavicon()

function categoryName(id: number | null) {
  if (id == null) return '未分类'
  return categories.value.find((c) => c.id === id)?.name || '未分类'
}

// ===== 状态图标提示 =====
const summaryTip = (status: number | null) => {
  if (status === 1) return 'AI 简介生成中…'
  if (status === 3) return 'AI 简介生成失败，可点击重试'
  return '刷新 AI 简介'
}
const checkTip = (status: number | null) => {
  if (status === 1) return '链接检测中…'
  return '检测链接有效性'
}

/** 检测结果文案：有效/失效/异常三计数，异常=未拿到结论（如 URL 非法被拦截）。 */
function checkDoneText(res: BookmarkJobResult) {
  return `检测完成：有效 ${res.valid}，失效 ${res.invalid}，异常 ${res.failed}`
}

// 可见性维度单独成标签，链接健康交给 card-head 的指示灯，避免两种语义挤在一个标签里
function statusTag(b: Bookmark) {
  if (b.isSecret === 1) return { text: '密藏', type: 'warning' as const }
  if (b.isPublic === 1) return { text: '公开', type: 'success' as const }
  return { text: '私有', type: 'info' as const }
}

const hasPending = computed(() =>
  list.value.some((b) => b.summaryStatus === 1 || b.checkStatus === 1),
)

let pollTimer: ReturnType<typeof setInterval> | undefined
function ensurePolling() {
  if (!hasPending.value && pollTimer) {
    clearInterval(pollTimer)
    pollTimer = undefined
    return
  }
  if (hasPending.value && !pollTimer) {
    // 有进行中任务时轻量轮询刷新状态，完成后自动停止
    pollTimer = setInterval(() => {
      if (!hasPending.value) {
        clearInterval(pollTimer)
        pollTimer = undefined
        return
      }
      load(true)
    }, 3000)
  }
}

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
})

function toggleCheck(id: number) {
  const idx = checkedKeys.value.indexOf(id)
  if (idx >= 0) checkedKeys.value.splice(idx, 1)
  else checkedKeys.value.push(id)
}

const isAllChecked = computed(() => list.value.length > 0 && checkedKeys.value.length === list.value.length)
function toggleAll() {
  if (isAllChecked.value) checkedKeys.value = []
  else checkedKeys.value = list.value.map((b) => b.id)
}

</script>

<template>
  <div class="bookmark-page">
    <!-- 顶部功能栏 -->
    <div class="toolbar">
      <n-input
        v-model:value="query.keyword"
        placeholder="搜索标题 / 网址 / 简介 / 备注"
        clearable
        class="search-input"
        @update:value="onSearch"
        @clear="clearSearch"
      >
        <template #prefix>
          <n-icon><component :is="iconMap.search" /></n-icon>
        </template>
      </n-input>

      <n-select
        v-model:value="viewFilter"
        :options="viewOptions"
        class="view-select"
        @update:value="applyViewFilter"
      />

      <n-space class="toolbar-actions">
        <!-- 移动端无左侧分类栏，经此入口打开分类抽屉（筛选/新增分类） -->
        <n-button v-if="isMobile" secondary size="small" @click="categoryDrawer = true">
          <template #icon><n-icon><component :is="iconMap.folder" /></n-icon></template>
          分类
        </n-button>
        <n-button v-if="!isMobile" secondary size="small" :loading="globalBusy" @click="handleCheckAll">
          <template #icon><n-icon><component :is="iconMap.pulse" /></n-icon></template>
          检测全部
        </n-button>
        <n-button v-if="!isMobile" secondary size="small" :loading="globalBusy" @click="handleRefreshAllSummary">
          <template #icon><n-icon><component :is="iconMap.refresh" /></n-icon></template>
          刷新全部简介
        </n-button>
        <n-button type="primary" size="small" @click="openCreate">
          <template #icon><n-icon><component :is="iconMap.bookmark" /></n-icon></template>
          新增书签
        </n-button>
        <n-button size="small" :loading="importing" @click="fileInput?.click()">导入 HTML</n-button>
        <n-checkbox v-model:checked="createCategories" style="margin-left: 8px">按文件夹建分类</n-checkbox>
        <input ref="fileInput" type="file" accept=".html,.htm" style="display: none" @change="onImportBookmarks" />
        <n-button secondary size="small" @click="openBatchCreate">
          <template #icon><n-icon><component :is="iconMap.add" /></n-icon></template>
          批量新增
        </n-button>
      </n-space>
    </div>

    <!-- 批量操作条 -->
    <div v-if="checkedKeys.length > 0" class="batch-bar">
      <n-space align="center" :size="8">
        <n-checkbox :checked="isAllChecked" @update:checked="toggleAll">全选</n-checkbox>
        <span class="batch-count">已选 {{ checkedKeys.length }} 项</span>
        <template v-if="!isMobile">
          <n-button size="tiny" secondary @click="openClassify">AI 分类</n-button>
          <n-button size="tiny" secondary @click="openBatchCategory">改分类</n-button>
          <n-button size="tiny" secondary @click="handleBatchVisibility(1)">公开</n-button>
          <n-button size="tiny" secondary @click="handleBatchVisibility(0)">私有</n-button>
          <template v-if="settingStore.secretEnabled">
            <n-button size="tiny" secondary @click="handleBatchSecret(1)">密藏</n-button>
            <n-button size="tiny" secondary @click="handleBatchSecret(0)">移出密藏</n-button>
          </template>
          <n-button size="tiny" secondary @click="handleBatchSummary">刷新简介</n-button>
          <n-button size="tiny" secondary @click="handleBatchCheck">检测链接</n-button>
          <n-popconfirm @positive-click="handleBatchDelete">
            <template #trigger>
              <n-button size="tiny" type="error" secondary>删除</n-button>
            </template>
            确认删除选中的 {{ checkedKeys.length }} 项？
          </n-popconfirm>
        </template>
        <template v-else>
          <n-dropdown :options="moreOptions" @select="onMoreSelect">
            <n-button size="tiny" secondary>更多</n-button>
          </n-dropdown>
        </template>
      </n-space>
    </div>

    <div class="content">
      <!-- 分类侧栏（桌面） -->
      <aside v-if="!isMobile" class="category-panel">
        <div class="category-title">分类</div>
        <div
          v-for="g in virtualGroups"
          :key="g.key"
          class="category-item"
          :class="{ active: isVirtualActive(g.key) }"
          @click="selectVirtual(g)"
        >
          <n-icon class="category-icon"><component :is="iconMap[g.icon]" /></n-icon>
          <span class="category-name">{{ g.label }}</span>
        </div>
        <div class="category-divider" />
        <div class="category-title category-title-row">
          自定义分类
          <n-button text size="tiny" @click="openCatCreate">
            <template #icon><n-icon><component :is="iconMap.add" /></n-icon></template>
          </n-button>
        </div>
        <div
          v-for="c in categories"
          :key="c.id"
          class="category-item"
          :class="{ active: activeCategory === c.id }"
          @click="selectCategory(c.id)"
        >
          <n-icon class="category-icon"><component :is="iconMap.folder" /></n-icon>
          <span class="category-name">{{ c.name }}</span>
          <span class="category-count">{{ c.count }}</span>
          <n-dropdown
            trigger="hover"
            :options="[
              { label: '编辑', key: 'edit' },
              { label: '删除', key: 'delete' },
            ]"
            @select="(k: string) => k === 'edit' ? openCatEdit(c) : handleDeleteCategory(c)"
          >
            <n-icon class="category-more"><component :is="iconMap.ellipsis" /></n-icon>
          </n-dropdown>
        </div>
      </aside>

      <!-- 卡片网格 -->
      <div class="main">
        <StateError v-if="loadError" description="书签加载失败，请稍后重试" @retry="load" />

        <BrandEmpty
          v-else-if="!loading && list.length === 0 && !query.keyword"
          title="还没有书签"
          description="点击右上角「新增书签」开始收藏"
          show-action
          action-text="新增书签"
          @action="openCreate"
        />

        <BrandEmpty
          v-else-if="!loading && list.length === 0 && query.keyword"
          title="没有匹配的书签"
          description="换个关键词试试"
          show-action
          action-text="清空搜索"
          @action="clearSearch"
        />

        <div v-else-if="loading" class="grid-loading">
          <n-spin size="large" />
        </div>

        <template v-else>
          <div class="cards-grid">
            <div
              v-for="b in list"
              :key="b.id"
              class="bookmark-card"
              :class="{ 'is-invalid': b.isValid === 0 }"
            >
              <div class="card-head">
                <n-checkbox
                  :checked="checkedKeys.includes(b.id)"
                  class="card-check"
                  @update:checked="toggleCheck(b.id)"
                />
                <img v-if="faviconUrl(b.url)" :src="faviconUrl(b.url)" class="favicon" alt="" @error="onFaviconError(b.url)" />
                <div v-else class="favicon favicon-fallback">{{ (b.title || b.url).slice(0, 1) }}</div>
                <n-ellipsis class="card-title" :tooltip="false">
                  <a :href="b.url" target="_blank" rel="noopener noreferrer">{{ b.title || b.url }}</a>
                </n-ellipsis>
                <n-tooltip>
                  <template #trigger>
                    <span class="health-dot" :class="`is-${linkHealth(b).level}`" />
                  </template>
                  {{ linkHealth(b).tip }}
                </n-tooltip>
                <n-tag :type="statusTag(b).type" size="small" :bordered="false" class="status-tag">
                  {{ statusTag(b).text }}
                </n-tag>
              </div>

              <div class="card-summary">
                <template v-if="b.summaryStatus === 1">
                  <span class="summary-generating"><n-spin size="small" class="summary-spin" />简介生成中…</span>
                </template>
                <template v-else-if="b.summary">{{ b.summary }}</template>
                <template v-else-if="b.summaryStatus === 3">
                  <span class="summary-empty summary-failed">生成失败</span>
                  <n-button text size="tiny" type="primary" @click="handleRefreshSummary(b)">重试</n-button>
                </template>
                <template v-else>
                  <span class="summary-empty">暂无简介</span>
                  <n-button text size="tiny" type="primary" @click="handleRefreshSummary(b)">生成</n-button>
                </template>
              </div>

              <div class="card-meta">
                <n-ellipsis class="card-url" :tooltip="false">
                  <a :href="b.url" target="_blank" rel="noopener noreferrer">{{ b.url }}</a>
                </n-ellipsis>
                <n-tag size="small" :bordered="false" class="category-tag" @click="selectCategory(b.categoryId ?? -1)">
                  {{ categoryName(b.categoryId) }}
                </n-tag>
              </div>

              <div class="card-foot">
                <div class="foot-info">
                  <span class="card-time">{{ formatTime(b.createTime) }}</span>
                  <span class="health-text" :class="`is-${linkHealth(b).level}`" :title="linkHealth(b).tip">
                    {{ linkHealth(b).label }}
                  </span>
                </div>
                <div class="card-actions">
                  <template v-if="!isMobile">
                    <n-tooltip>
                      <template #trigger>
                        <n-button text size="tiny" @click="openEdit(b)">
                          <template #icon><n-icon><component :is="iconMap.settings" /></n-icon></template>
                        </n-button>
                      </template>
                      编辑书签
                    </n-tooltip>
                    <n-tooltip>
                      <template #trigger>
                        <n-button text size="tiny" @click="handleRefreshSummary(b)">
                          <template #icon><n-icon><component :is="iconMap.refresh" /></n-icon></template>
                        </n-button>
                      </template>
                      {{ summaryTip(b.summaryStatus) }}
                    </n-tooltip>
                    <n-tooltip>
                      <template #trigger>
                        <n-button text size="tiny" @click="handleCheckLink(b)">
                          <template #icon><n-icon><component :is="iconMap.pulse" /></n-icon></template>
                        </n-button>
                      </template>
                      {{ checkTip(b.checkStatus) }}
                    </n-tooltip>
                    <n-tooltip>
                      <template #trigger>
                        <n-popconfirm @positive-click="handleDelete(b)">
                          <template #trigger>
                            <n-button text size="tiny" type="error">
                              <template #icon><n-icon><component :is="iconMap.trash" /></n-icon></template>
                            </n-button>
                          </template>
                          确认删除该书签？
                        </n-popconfirm>
                      </template>
                      删除书签
                    </n-tooltip>
                  </template>
                  <n-dropdown v-else :options="cardMoreOptions(b)" @select="(k: string) => onCardMoreSelect(k, b)">
                    <n-button text size="tiny">
                      <template #icon><n-icon><component :is="iconMap.ellipsis" /></n-icon></template>
                    </n-button>
                  </n-dropdown>
                </div>
              </div>
            </div>
          </div>

          <div class="pagination">
            <n-pagination
              :page="query.pageNum"
              :page-size="query.pageSize"
              :item-count="total"
              @update:page="onPageChange"
            />
          </div>
        </template>
      </div>
    </div>

    <!-- 移动端分类抽屉 -->
    <n-drawer v-model:show="categoryDrawer" placement="right" :width="isMobile ? '100%' : 320">
      <n-drawer-content title="分类">
        <div class="category-panel mobile">
          <div
            v-for="g in virtualGroups"
            :key="g.key"
            class="category-item"
            :class="{ active: isVirtualActive(g.key) }"
            @click="selectVirtual(g)"
          >
            <n-icon class="category-icon"><component :is="iconMap[g.icon]" /></n-icon>
            <span class="category-name">{{ g.label }}</span>
          </div>
          <div class="category-divider" />
          <div class="category-title category-title-row">
            自定义分类
            <n-button text size="tiny" @click="openCatCreate">
              <template #icon><n-icon><component :is="iconMap.add" /></n-icon></template>
            </n-button>
          </div>
          <div
            v-for="c in categories"
            :key="c.id"
            class="category-item"
            :class="{ active: activeCategory === c.id }"
            @click="selectCategory(c.id)"
          >
            <n-icon class="category-icon"><component :is="iconMap.folder" /></n-icon>
            <span class="category-name">{{ c.name }}</span>
            <span class="category-count">{{ c.count }}</span>
            <n-dropdown
              trigger="hover"
              :options="[
                { label: '编辑', key: 'edit' },
                { label: '删除', key: 'delete' },
              ]"
              @select="(k: string) => k === 'edit' ? openCatEdit(c) : handleDeleteCategory(c)"
            >
              <n-icon class="category-more"><component :is="iconMap.ellipsis" /></n-icon>
            </n-dropdown>
          </div>
        </div>
      </n-drawer-content>
    </n-drawer>

    <!-- 弹窗组：表单/校验/API 自持，父页只控开关与刷新 -->
    <BookmarkEditModal
      v-model:show="editModalShow"
      :editing="editing"
      :categories="categories"
      :default-category-id="defaultCategoryId"
      @saved="() => { load(); loadCategories() }"
    />
    <BatchCreateModal
      v-model:show="batchCreateShow"
      :categories="categories"
      :default-category-id="defaultCategoryId"
      @created="() => { load(); loadCategories() }"
    />
    <BatchCategoryModal
      v-model:show="batchCategoryShow"
      :ids="checkedKeys"
      :categories="categories"
      @done="onBatchCategoryDone"
    />
    <AiClassifyModal
      v-model:show="classifyShow"
      :ids="checkedKeys"
      :bookmarks="list"
      :categories="categories"
      @applied="() => { checkedKeys = []; load(); loadCategories() }"
    />
    <CategoryEditModal
      v-model:show="catModalShow"
      :editing="catEditing"
      @saved="loadCategories"
    />
  </div>
</template>

<style scoped>
.bookmark-page {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.toolbar {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  flex-wrap: wrap;
}
.search-input { width: 280px; }
.view-select { width: 120px; }
.toolbar-actions { margin-left: auto; }

.batch-bar {
  display: flex;
  align-items: center;
  padding: var(--sp-2) var(--sp-3);
  background: var(--c-brand-bg);
  border-radius: var(--r-md);
}
.batch-count { font-size: var(--fs-sm); color: var(--c-text-2); }

.content {
  display: flex;
  gap: var(--sp-4);
  align-items: flex-start;
}

.category-panel {
  width: 200px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--sp-3);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  border-radius: var(--r-lg);
}
.category-panel.mobile { width: 100%; border: none; padding: 0; }
.category-title {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  font-weight: 600;
  padding: var(--sp-2) var(--sp-2) var(--sp-1);
}
.category-title-row { display: flex; align-items: center; justify-content: space-between; }
.category-divider { height: 1px; background: var(--c-border); margin: var(--sp-2) 0; }
.category-item {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  padding: var(--sp-2);
  border-radius: var(--r-sm);
  cursor: pointer;
  transition: background 0.2s ease;
}
.category-item:hover { background: var(--c-fill-2); }
.category-item.active { background: var(--c-brand-bg); color: var(--c-brand); }
.category-icon { flex-shrink: 0; font-size: var(--fs-md); }
.category-name { flex: 1; font-size: var(--fs-sm); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.category-count { font-size: var(--fs-xs); color: var(--c-text-3); }
.category-more { opacity: 0; transition: opacity 0.2s ease; }
.category-item:hover .category-more { opacity: 1; }

.main { flex: 1; min-width: 0; }
.grid-loading { display: flex; justify-content: center; padding: 60px 0; }

.cards-grid {
  display: grid;
  grid-template-columns: repeat(1, minmax(0, 1fr));
  gap: var(--sp-4);
}

@media (min-width: 768px) {
  .cards-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 1025px) {
  .cards-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

.bookmark-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding: var(--sp-4);
  border-radius: var(--r-xl);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  box-shadow: var(--sh-card);
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
  animation: list-in 0.5s ease both;
}
.bookmark-card:hover {
  transform: translateY(-4px) scale(1.01);
  box-shadow: var(--sh-hover);
  border-color: var(--c-brand);
}
.bookmark-card.is-invalid {
  opacity: 0.55;
  background: var(--c-fill-2);
}

.card-head { display: flex; align-items: center; gap: var(--sp-2); }
.card-check { flex-shrink: 0; }
.favicon {
  width: 24px;
  height: 24px;
  border-radius: var(--r-xs);
  flex-shrink: 0;
}
.favicon-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--c-fill-2);
  font-size: var(--fs-sm);
  color: var(--c-brand);
  font-weight: 600;
}
.card-title {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-md);
  font-weight: 600;
}
.card-title a { color: var(--c-text-1); text-decoration: none; }
.card-title a:hover { color: var(--c-brand); }
.status-tag { flex-shrink: 0; }

/* 链接健康指示（.health-dot/.health-text）为全局样式，见 styles/global.css */

.card-summary {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  line-height: var(--lh-snug);
  min-height: 40px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.summary-empty { color: var(--c-text-3); margin-right: var(--sp-1); }
.summary-generating {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-2);
  color: var(--c-text-3);
}
.summary-spin { width: 14px; height: 14px; }
.summary-failed { color: var(--c-error, #d03050); }

.card-meta { display: flex; align-items: center; gap: var(--sp-2); }
.card-url {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}
.card-url a { color: var(--c-text-3); text-decoration: none; }
.card-url a:hover { color: var(--c-brand); }
.category-tag { flex-shrink: 0; cursor: pointer; }

.card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: auto;
  padding-top: var(--sp-2);
  border-top: 1px solid var(--c-border);
}
.foot-info {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  min-width: 0;
  flex: 1 1 auto;
  flex-wrap: wrap;
}
.card-time {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  white-space: nowrap;
  flex: 0 0 auto;
}
.card-actions { display: flex; align-items: center; gap: 2px; }

.pagination { display: flex; justify-content: center; padding: var(--sp-4) 0; }

@media (max-width: 768px) {
  .toolbar { gap: var(--sp-2); }
  .search-input { width: 100%; }
  .view-select { width: 100px; }
  .toolbar-actions { margin-left: 0; width: 100%; justify-content: flex-end; }
  .content { flex-direction: column; }
  .cards-grid { grid-template-columns: 1fr; }
}
</style>