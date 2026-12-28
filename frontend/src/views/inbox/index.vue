<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import Tooltip from '@/components/ui/tooltip/Tooltip.vue'
import {
  captureInbox, getInboxPage, getInboxStats, reorganizeInbox,
  updateInboxNote, pushInboxNote, deleteInboxNote,
} from '@/api/inbox'
import type { InboxNote, InboxStats } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'
import { renderMarkdown } from '@/utils/markdown'

// ===== 丢入弹窗 =====
const captureDialogShow = ref(false)
const captureInput = ref('')
const capturing = ref(false)

function openCaptureDialog() {
  captureDialogShow.value = true
  nextTick(() => document.getElementById('inbox-capture-input')?.focus())
}

async function handleCapture() {
  const content = captureInput.value.trim()
  if (!content) {
    window.$message?.warning('请输入要丢入的内容')
    return
  }
  capturing.value = true
  try {
    await captureInbox({ content })
    window.$message?.success('已丢入，AI 整理中')
    captureInput.value = ''
    captureDialogShow.value = false
    query.pageNum = 1
    await load()
    loadStats()
  } catch {
    // 拦截器已提示
  } finally {
    capturing.value = false
  }
}

function onCaptureKeydown(e: KeyboardEvent) {
  // Ctrl+Enter 快速提交
  if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) {
    e.preventDefault()
    handleCapture()
  }
}

// ===== 状态过滤 tabs（stats 徽标驱动）=====
type TabKey = 'all' | 'organizing' | 'review' | 'failed' | 'pushed'
const activeTab = ref<TabKey>('all')
const stats = ref<InboxStats | null>(null)

const tabs = computed(() => [
  { key: 'all' as TabKey, label: '全部', count: stats.value?.total ?? 0 },
  { key: 'organizing' as TabKey, label: '整理中', count: stats.value?.organizing ?? 0 },
  { key: 'review' as TabKey, label: '待审核', count: stats.value?.review ?? 0 },
  { key: 'failed' as TabKey, label: '失败', count: stats.value?.failed ?? 0 },
  { key: 'pushed' as TabKey, label: '已推送', count: stats.value?.pushed ?? 0 },
])
const pendingCount = computed(() =>
  stats.value ? stats.value.organizing + stats.value.review + stats.value.failed : 0)

function selectTab(key: TabKey) {
  activeTab.value = key
  query.pageNum = 1
  query.status = key === 'all' ? undefined : key === 'organizing' ? 0 : key === 'review' ? 2 : key === 'failed' ? 3 : 4
  load()
}

// ===== 列表 =====
const query = reactive({
  pageNum: 1,
  pageSize: 8,
  keyword: '',
  status: undefined as number | undefined,
})
const list = ref<InboxNote[]>([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)

async function load(silent = false) {
  if (!silent) {
    loading.value = true
    loadError.value = false
  }
  try {
    const res = await getInboxPage({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      status: query.status,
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

async function loadStats() {
  try {
    stats.value = await getInboxStats()
  } catch {
    // 统计失败不阻塞主列表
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

function onPageChange(page: number) {
  query.pageNum = page
  load()
}
function onPageSizeChange(pageSize: number) {
  query.pageSize = pageSize
  query.pageNum = 1
  load()
}

const cardTime = computed(() => {
  const now = new Date()
  const pad = (value: number) => String(value).padStart(2, '0')
  const today = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}`
  return (input: string | null) => {
    if (!input) return ''
    const time = formatTime(input)
    const [date, clock = ''] = time.split(' ')
    if (date === today) return `今天 ${clock.slice(0, 5)}`
    return `${date} ${clock.slice(0, 5)}`
  }
})

// ===== 状态展示 =====
function statusInfo(note: InboxNote) {
  switch (note.status) {
    case 0:
    case 1:
    return { text: '整理中', variant: 'secondary' as const }
    case 2:
      return { text: '待审核', variant: 'warning' as const }
    case 3:
      return { text: '失败', variant: 'destructive' as const }
    default:
      return { text: '已推送', variant: 'success' as const }
  }
}

const contentTypeLabel: Record<string, string> = { GITHUB: 'GitHub', URL: '链接', TEXT: '文本' }

// ===== 审核抽屉 =====
const drawerShow = ref(false)
const editing = ref<InboxNote | null>(null)
const saving = ref(false)
const pushing = ref(false)
const reorganizing = ref(false)
const previewMode = ref(false)
const contentError = ref('')
const newTag = ref('')
const confirmDelete = ref(false)

const formModel = reactive({
  title: '',
  intent: '',
  tags: [] as string[],
  organizedContent: '',
})

function openReview(note: InboxNote) {
  editing.value = note
  formModel.title = note.title || ''
  formModel.intent = note.intent || ''
  formModel.tags = [...note.tags]
  formModel.organizedContent = note.organizedContent || ''
  previewMode.value = false
  contentError.value = ''
  newTag.value = ''
  drawerShow.value = true
}

/** 可编辑：待审核/失败；整理中/已推送只读查看 */
const editable = computed(() =>
  editing.value && (editing.value.status === 2 || editing.value.status === 3))

async function handleSave() {
  if (!editing.value) return
  if (!formModel.organizedContent.trim()) {
    contentError.value = '整理正文不能为空（推送必需）'
    return
  }
  contentError.value = ''
  saving.value = true
  try {
    await updateInboxNote(editing.value.id, { ...formModel })
    window.$message?.success('已保存')
    drawerShow.value = false
    load()
    loadStats()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

async function handleReorganize() {
  if (!editing.value) return
  reorganizing.value = true
  try {
    await reorganizeInbox(editing.value.id)
    window.$message?.success('已重新发起整理')
    drawerShow.value = false
    load()
    loadStats()
  } catch {
    // 拦截器已提示
  } finally {
    reorganizing.value = false
  }
}

async function handlePush() {
  if (!editing.value) return
  if (!formModel.organizedContent.trim()) {
    contentError.value = '整理正文不能为空（推送必需）'
    return
  }
  contentError.value = ''
  pushing.value = true
  try {
    // 编辑内容有变更时先保存再推送
    const changed = formModel.title !== (editing.value.title || '')
      || formModel.intent !== (editing.value.intent || '')
      || formModel.tags.join(',') !== editing.value.tags.join(',')
      || formModel.organizedContent !== (editing.value.organizedContent || '')
    if (changed) {
      await updateInboxNote(editing.value.id, { ...formModel })
    }
    const res = await pushInboxNote(editing.value.id)
    window.$message?.success(`已推送 Memos（uid=${res.remoteUid}）`)
    drawerShow.value = false
    load()
    loadStats()
  } catch {
    // 拦截器已提示；推送失败保持待审核，error_msg 在列表可见
    load()
  } finally {
    pushing.value = false
  }
}

async function handleDelete(note: InboxNote) {
  await deleteInboxNote(note.id)
  window.$message?.success('已删除（不影响远端 Memos）')
  confirmDelete.value = false
  drawerShow.value = false
  load()
  loadStats()
}

function addTag() {
  const tag = newTag.value.trim()
  if (!tag || formModel.tags.includes(tag)) {
    newTag.value = ''
    return
  }
  formModel.tags = [...formModel.tags, tag]
  newTag.value = ''
}

function removeTag(tag: string) {
  formModel.tags = formModel.tags.filter((item) => item !== tag)
}

// ===== 轮询（有整理中条目时 3s 刷新，完成自动停）=====
const hasPending = computed(() =>
  list.value.some((n) => n.status === 0 || n.status === 1))

let pollTimer: ReturnType<typeof setInterval> | undefined
function ensurePolling() {
  if (!hasPending.value && pollTimer) {
    clearInterval(pollTimer)
    pollTimer = undefined
    return
  }
  if (hasPending.value && !pollTimer) {
    pollTimer = setInterval(() => {
      if (!hasPending.value) {
        clearInterval(pollTimer)
        pollTimer = undefined
        return
      }
      load(true)
      loadStats()
    }, 3000)
  }
}

// ===== 全局快捷丢入成功后刷新（QuickCaptureModal 派发）=====
function onCaptured() {
  if (query.pageNum === 1) load()
  loadStats()
}

onMounted(() => {
  load()
  loadStats()
  window.addEventListener('inbox:captured', onCaptured)
})

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
  clearTimeout(searchTimer)
  window.removeEventListener('inbox:captured', onCaptured)
})
</script>

<template>
  <main class="inbox-page min-h-0 min-w-0">
    <header class="mb-3 flex shrink-0 flex-wrap items-end justify-between gap-3 px-0.5">
      <div class="min-w-0">
        <h1 class="m-0 text-2xl font-semibold text-foreground">收集箱</h1>
        <p class="m-0 mt-1 text-sm text-muted-foreground">一眼看清每条内容，再选择要处理的那一条。</p>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <div class="flex h-10 items-center rounded-lg border border-solid border-border bg-card px-1" aria-label="收集箱摘要">
          <span class="flex h-7 items-baseline gap-1 border-r border-solid border-border px-2.5 text-xs text-muted-foreground">
            <strong class="text-sm tabular-nums text-foreground">{{ pendingCount }}</strong>待处理
          </span>
          <span class="flex h-7 items-baseline gap-1 px-2.5 text-xs text-muted-foreground">
            <strong class="text-sm tabular-nums text-foreground">{{ stats?.total ?? 0 }}</strong>全部
          </span>
        </div>
        <Button @click="openCaptureDialog">
          <component :is="iconMap.add" class="size-4" />
          丢入内容
        </Button>
      </div>
    </header>

    <section class="inbox-content flex min-w-0 flex-1 flex-col overflow-hidden rounded-xl border border-solid border-border bg-card" aria-label="收集箱内容">
      <div class="flex shrink-0 flex-col gap-2.5 border-b border-solid border-border/70 px-3 py-2.5 md:flex-row md:items-center md:gap-3">
        <label class="relative min-w-0 flex-1 md:max-w-80">
          <span class="sr-only">搜索收集箱</span>
          <component :is="iconMap.search" class="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
          <Input
            v-model="query.keyword"
            class="pl-9 pr-8"
            placeholder="搜索标题、正文或标签"
            @update:model-value="onSearch"
            @keydown.esc="query.keyword = ''; query.pageNum = 1; load()"
          />
          <button
            v-if="query.keyword"
            type="button"
            class="ui-focus absolute right-2 top-1/2 -translate-y-1/2 rounded-sm p-1 text-muted-foreground hover:text-foreground"
            aria-label="清除搜索"
            @click="query.keyword = ''; query.pageNum = 1; load()"
          >
            <component :is="iconMap.close" class="size-3.5" />
          </button>
        </label>
        <div class="flex min-w-0 gap-1 overflow-x-auto ui-scrollbar" role="tablist" aria-label="按状态筛选">
          <button
            v-for="tab in tabs"
            :key="tab.key"
            type="button"
            role="tab"
            :aria-selected="activeTab === tab.key"
            class="ui-focus shrink-0 rounded-md px-2.5 py-1.5 text-xs text-muted-foreground transition-colors duration-ui hover:bg-muted hover:text-foreground"
            :class="activeTab === tab.key ? 'bg-secondary font-medium text-foreground' : ''"
            @click="selectTab(tab.key)"
          >
            {{ tab.label }}
            <span v-if="tab.count > 0" class="ml-1 tabular-nums opacity-70">{{ tab.count }}</span>
          </button>
        </div>
        <span class="ml-auto hidden shrink-0 text-[11px] text-muted-foreground 2xl:block">每页显示 {{ query.pageSize }} 条</span>
      </div>

      <div class="min-h-0 flex-1 overflow-y-auto p-3 ui-scrollbar">
        <ErrorState v-if="loadError" description="收集箱加载失败，请稍后重试" @retry="load" />
        <Empty
          v-else-if="!loading && !list.length && !query.keyword && activeTab === 'all'"
          class="flex h-full min-h-72 flex-col justify-center"
          title="收集箱还是空的"
          description="点右上角「丢入内容」添加第一条，也可以在任意页面按 Alt + I 快速丢入"
        />
        <Empty
          v-else-if="!loading && !list.length"
          class="flex h-full min-h-72 flex-col justify-center"
          title="没有匹配的内容"
          description="换个关键词或状态试试"
        />
        <div v-else-if="loading" class="grid auto-rows-[12.5rem] gap-3 sm:grid-cols-2 xl:grid-cols-3 min-[1360px]:grid-cols-4" aria-label="正在加载">
          <Skeleton v-for="index in 8" :key="index" class="h-full rounded-lg" />
        </div>
        <ul v-else class="m-0 grid list-none auto-rows-fr gap-3 p-0 sm:grid-cols-2 xl:grid-cols-3 min-[1360px]:grid-cols-4">
          <li v-for="note in list" :key="note.id" class="min-h-0 min-w-0">
            <Card class="group h-[12.5rem] min-w-0 overflow-hidden rounded-lg shadow-none transition-colors duration-ui hover:border-primary/35">
              <div
                role="button"
                tabindex="0"
                class="ui-focus flex h-full min-w-0 cursor-pointer flex-col p-3 text-left"
                @click="openReview(note)"
                @keydown.enter.prevent="openReview(note)"
                @keydown.space.prevent="openReview(note)"
              >
                <span class="flex min-w-0 shrink-0 items-center justify-between gap-2">
                  <span class="flex min-w-0 items-center gap-1.5 text-[11px] font-medium text-muted-foreground">
                    <component :is="note.contentType === 'TEXT' ? iconMap.edit : iconMap.link" class="size-3.5 shrink-0" />
                    <span class="truncate">{{ contentTypeLabel[note.contentType] || '文本' }}</span>
                  </span>
                  <Badge :variant="statusInfo(note).variant" class="shrink-0">
                    <span
                      v-if="note.status === 0 || note.status === 1"
                      class="mr-1 inline-block size-1.5 animate-pulse rounded-full bg-current motion-reduce:animate-none"
                    />
                    {{ statusInfo(note).text }}
                  </Badge>
                </span>

                <span class="mt-2 min-h-10 shrink-0 break-words text-sm font-semibold leading-5 text-foreground line-clamp-2">
                  {{ note.title || note.rawContent || '未命名内容' }}
                </span>
                <span class="mt-1 h-10 shrink-0 break-words text-xs leading-5 text-muted-foreground line-clamp-2">
                  {{ note.intent || '尚未生成整理目的' }}
                </span>
                <span class="mt-1.5 min-h-0 flex-1 whitespace-pre-wrap break-words text-[11px] leading-[1.45rem] text-muted-foreground/85 line-clamp-2">
                  {{ note.rawContent || '暂无原始内容' }}
                </span>

                <span class="mt-2 flex min-w-0 shrink-0 items-center gap-2 border-t border-solid border-border/70 pt-2 text-[11px] text-muted-foreground">
                  <span class="shrink-0">{{ cardTime(note.createTime) }}</span>
                  <Badge v-if="note.tags[0]" variant="outline" class="min-w-0 max-w-24 truncate px-1.5 py-0 text-[10px]">{{ note.tags[0] }}</Badge>
                  <Tooltip v-if="note.errorMsg" :content="note.errorMsg">
                    <span
                      tabindex="0"
                      class="ui-focus inline-flex size-4 shrink-0 items-center justify-center rounded-full bg-destructive text-xs text-destructive-foreground"
                      :aria-label="note.errorMsg"
                    >!</span>
                  </Tooltip>
                  <component :is="iconMap.arrow" class="ml-auto size-3.5 shrink-0 text-primary opacity-0 transition-opacity duration-ui group-hover:opacity-100" aria-hidden="true" />
                </span>
              </div>
            </Card>
          </li>
        </ul>
      </div>

      <TablePagination
        v-if="!loadError && total > 0"
        :page="query.pageNum"
        :page-size="query.pageSize"
        :total="total"
        :page-sizes="[8, 16, 32]"
        @page-change="onPageChange"
        @size-change="onPageSizeChange"
      />
    </section>

    <Dialog
      v-model:open="captureDialogShow"
      title="丢入内容"
      description="GitHub 地址、网页链接或一段文字都可以，AI 会自动整理。"
    >
      <form class="flex flex-col gap-4" @submit.prevent="handleCapture">
        <Textarea
          id="inbox-capture-input"
          v-model="captureInput"
          class="min-h-44 resize-y"
          placeholder="随手丢点什么…（Ctrl + Enter 快速丢入）"
          aria-label="丢入内容"
          @keydown="onCaptureKeydown"
        />
        <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground">
          <span>整理完成后进入「待审核」，确认后推送 Memos</span>
          <span>Ctrl + Enter</span>
        </div>
      </form>
      <template #footer>
        <Button variant="ghost" @click="captureDialogShow = false">取消</Button>
        <Button :disabled="capturing" @click="handleCapture">
          <component :is="iconMap.add" class="size-4" />
          {{ capturing ? '丢入中…' : '丢入' }}
        </Button>
      </template>
    </Dialog>

    <Drawer
      v-model:open="drawerShow"
      :title="editing ? `审核：${editing.title || '未命名笔记'}` : '审核'"
      class="w-[min(35rem,calc(100%-1rem))]"
    >
      <div v-if="editing" class="flex flex-col gap-5">
        <section>
          <h3 class="m-0 text-xs font-semibold text-muted-foreground">原始内容（只读）</h3>
          <pre class="m-0 mt-2 max-h-48 overflow-auto whitespace-pre-wrap break-words rounded-md bg-muted p-3 text-sm leading-6 text-muted-foreground">{{ editing.rawContent }}</pre>
        </section>

        <form class="flex flex-col gap-4" @submit.prevent="handleSave">
          <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">
            标题
            <Input v-model="formModel.title" :disabled="!editable" placeholder="笔记标题" />
          </label>
          <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">
            目的
            <span class="text-xs font-normal text-muted-foreground">为什么会存它、之后想拿它做什么</span>
            <Input v-model="formModel.intent" :disabled="!editable" placeholder="一句话说明" />
          </label>
          <fieldset class="m-0 flex min-w-0 flex-col gap-2 border-0 p-0" :disabled="!editable">
            <legend class="m-0 p-0 text-sm font-medium text-foreground">标签</legend>
            <div class="flex flex-wrap gap-1.5">
              <span
                v-for="tag in formModel.tags"
                :key="tag"
                class="inline-flex items-center gap-1 rounded-full border border-solid border-border px-2 py-0.5 text-xs text-foreground"
              >
                {{ tag }}
                <button
                  type="button"
                  class="ui-focus rounded-sm text-muted-foreground hover:text-destructive disabled:invisible"
                  :aria-label="'移除标签 ' + tag"
                  :disabled="!editable"
                  @click="removeTag(tag)"
                >
                  <component :is="iconMap.close" class="size-3" />
                </button>
              </span>
            </div>
            <div class="flex gap-2">
              <Input
                v-model="newTag"
                :disabled="!editable"
                placeholder="输入标签，按回车添加"
                aria-label="新增标签"
                @keydown.enter.prevent="addTag"
              />
              <Button variant="outline" :disabled="!editable" @click="addTag">添加</Button>
            </div>
          </fieldset>

          <div class="flex flex-col gap-2">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <label for="inbox-organized-content" class="text-sm font-medium text-foreground">
                整理正文
              </label>
              <div v-if="formModel.organizedContent" class="flex rounded-md bg-muted p-0.5 text-xs">
                <button
                  type="button"
                  class="ui-focus rounded-sm px-2 py-1"
                  :class="!previewMode ? 'bg-card font-medium text-foreground shadow-sm' : 'text-muted-foreground'"
                  :aria-pressed="!previewMode"
                  @click="previewMode = false"
                >编辑</button>
                <button
                  type="button"
                  class="ui-focus rounded-sm px-2 py-1"
                  :class="previewMode ? 'bg-card font-medium text-foreground shadow-sm' : 'text-muted-foreground'"
                  :aria-pressed="previewMode"
                  @click="previewMode = true"
                >预览</button>
              </div>
            </div>
            <span class="text-xs font-normal text-muted-foreground">Markdown，推送 Memos 的主体</span>
            <div
              v-if="previewMode"
              class="inbox-markdown min-h-48 rounded-md border border-solid border-border bg-muted/40 p-3 text-sm leading-6 text-foreground"
              v-html="renderMarkdown(formModel.organizedContent)"
            />
            <Textarea
              v-else
              id="inbox-organized-content"
              v-model="formModel.organizedContent"
              class="min-h-52 resize-y"
              :disabled="!editable"
              placeholder="AI 整理的笔记正文，可编辑"
              aria-describedby="inbox-content-error"
            />
            <p v-if="contentError" id="inbox-content-error" class="m-0 text-xs text-destructive" role="alert">
              {{ contentError }}
            </p>
          </div>
        </form>
      </div>

      <template #footer>
        <div v-if="editing" class="flex w-full flex-wrap items-center gap-2">
          <Button variant="destructive" size="sm" @click="confirmDelete = true">删除</Button>
          <Button
            v-if="editing.status === 2 || editing.status === 3"
            variant="outline"
            size="sm"
            :disabled="reorganizing"
            @click="handleReorganize"
          >
            {{ reorganizing ? '整理中…' : '重新整理' }}
          </Button>
          <span class="flex-1" />
          <Button v-if="editable" variant="outline" size="sm" :disabled="saving" @click="handleSave">
            {{ saving ? '保存中…' : '保存' }}
          </Button>
          <Button v-if="editing.status === 2" size="sm" :disabled="pushing" @click="handlePush">
            <component :is="iconMap.sync" class="size-4" />
            {{ pushing ? '推送中…' : '推送 Memos' }}
          </Button>
        </div>
      </template>
    </Drawer>

    <Dialog
      v-model:open="confirmDelete"
      title="删除收集箱记录？"
      description="不影响远端已推送的 memo。"
    >
      <template #footer>
        <Button variant="ghost" @click="confirmDelete = false">取消</Button>
        <Button variant="destructive" @click="editing && handleDelete(editing)">删除</Button>
      </template>
    </Dialog>
  </main>
</template>

<style scoped>
.inbox-page {
  position: relative;
  box-sizing: border-box;
  height: calc(var(--content-height) - 2rem);
  min-height: 0;
  max-width: 100%;
  flex: none;
  padding-bottom: 4px;
}

.inbox-content {
  position: absolute;
  top: 4.25rem;
  right: 0;
  bottom: 4px;
  left: 0;
  display: flex;
  min-height: 0;
  flex-direction: column;
}

@media (max-width: 1023px) {
  .inbox-page {
    display: block;
    height: auto;
    padding-bottom: 1.5rem;
  }

  .inbox-content {
    position: static;
    height: auto;
  }
}

.inbox-markdown :deep(p),
.inbox-markdown :deep(ul),
.inbox-markdown :deep(ol),
.inbox-markdown :deep(blockquote),
.inbox-markdown :deep(pre) {
  margin: 0 0 0.75rem;
}

.inbox-markdown :deep(h1),
.inbox-markdown :deep(h2),
.inbox-markdown :deep(h3) {
  margin: 1rem 0 0.5rem;
  color: rgb(var(--ui-foreground));
  font-weight: 600;
  line-height: 1.4;
}

.inbox-markdown :deep(a) {
  color: rgb(var(--ui-primary));
  text-decoration: underline;
}

.inbox-markdown :deep(code) {
  border-radius: 0.25rem;
  background: rgb(var(--ui-muted));
  padding: 0.1rem 0.3rem;
  font-size: 0.875em;
}

.inbox-markdown :deep(pre) {
  overflow-x: auto;
  border-radius: 0.5rem;
  background: rgb(var(--ui-muted));
  padding: 0.75rem;
}

.inbox-markdown :deep(pre code) {
  background: transparent;
  padding: 0;
}
</style>
