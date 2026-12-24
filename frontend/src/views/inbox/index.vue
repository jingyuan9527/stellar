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

// ===== 丢入卡（进入页面自动聚焦，灵感速记零点击成本）=====
const captureInput = ref('')
const capturing = ref(false)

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

function selectTab(key: TabKey) {
  activeTab.value = key
  query.pageNum = 1
  query.status = key === 'all' ? undefined : key === 'organizing' ? 0 : key === 'review' ? 2 : key === 'failed' ? 3 : 4
  load()
}

// ===== 列表 =====
const query = reactive({
  pageNum: 1,
  pageSize: 12,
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

onMounted(async () => {
  load()
  loadStats()
  window.addEventListener('inbox:captured', onCaptured)
  // 进入页面即聚焦输入框：直接打字丢入，零点击成本
  await nextTick()
  document.getElementById('inbox-capture-input')?.focus()
})

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
  clearTimeout(searchTimer)
  window.removeEventListener('inbox:captured', onCaptured)
})
</script>

<template>
  <main class="flex min-w-0 flex-col gap-5 pb-6">
    <header class="pt-2">
      <p class="m-0 text-xs font-medium uppercase tracking-[0.16em] text-primary/70">Capture first, organize later</p>
      <h1 class="m-0 mt-2 text-3xl font-semibold tracking-[-0.04em] text-foreground">先记下来，再慢慢整理。</h1>
      <p class="mb-0 mt-2 text-sm leading-7 text-muted-foreground">零散的链接、段落和想法，都可以先放进这里。</p>
    </header>

    <Card class="border-primary/15 bg-accent/35 p-5 shadow-none sm:p-6">
      <div class="flex items-start gap-3 text-sm font-medium text-foreground">
        <span class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary text-primary-foreground">
          <component :is="iconMap.inbox" class="size-4 shrink-0" />
        </span>
        <span class="pt-1.5">丢入 GitHub 地址 / 网址 / 一段话，AI 自动解析意图并整理成笔记</span>
      </div>
      <Textarea
        id="inbox-capture-input"
        v-model="captureInput"
        class="mt-3 min-h-24 resize-y"
        placeholder="随手丢点什么…（Ctrl + Enter 快速丢入）"
        aria-label="丢入内容"
        @keydown="onCaptureKeydown"
      />
      <div class="mt-4 flex flex-wrap items-center justify-between gap-3">
        <span class="text-xs text-muted-foreground">整理完成后在「待审核」中确认推送 Memos</span>
        <Button :disabled="capturing" @click="handleCapture">
          <component :is="iconMap.add" class="size-4" />
          {{ capturing ? '丢入中…' : '丢入' }}
        </Button>
      </div>
    </Card>

    <div class="flex flex-col gap-3 rounded-xl border border-solid border-border bg-card px-3 py-3 sm:flex-row sm:items-center">
      <label class="relative min-w-0 flex-1 sm:max-w-md">
        <span class="sr-only">搜索收集箱</span>
        <component :is="iconMap.search" class="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
        <Input
          v-model="query.keyword"
          class="pl-9 pr-8"
          placeholder="搜索原始内容 / 标题 / 正文 / 标签"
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
      <div class="flex flex-wrap gap-1" role="tablist" aria-label="按状态筛选">
        <button
          v-for="tab in tabs"
          :key="tab.key"
          type="button"
          role="tab"
          :aria-selected="activeTab === tab.key"
          class="ui-focus rounded-md px-3 py-1.5 text-sm text-muted-foreground transition-colors duration-ui hover:bg-muted hover:text-foreground"
          :class="activeTab === tab.key ? 'bg-secondary font-medium text-foreground' : ''"
          @click="selectTab(tab.key)"
        >
          {{ tab.label }}
          <span v-if="tab.count > 0" class="ml-1 text-xs tabular-nums opacity-70">{{ tab.count }}</span>
        </button>
      </div>
    </div>

    <ErrorState v-if="loadError" description="收集箱加载失败，请稍后重试" @retry="load" />
    <Empty
      v-else-if="!loading && !list.length && !query.keyword && activeTab === 'all'"
      title="收集箱还是空的"
      description="在上方输入框丢入第一条内容，也可以在任意页面按 Alt + I 快速丢入"
    />
    <Empty
      v-else-if="!loading && !list.length"
      title="没有匹配的内容"
      description="换个关键词或状态试试"
    />
    <div v-else-if="loading" class="grid gap-3 sm:grid-cols-2" aria-label="正在加载">
      <Skeleton v-for="index in 6" :key="index" class="h-44" />
    </div>
    <template v-else>
      <ul class="m-0 grid list-none gap-3 p-0 sm:grid-cols-2 xl:grid-cols-3">
        <li v-for="note in list" :key="note.id" class="min-w-0">
          <Card class="flex h-full min-w-0 flex-col gap-3 p-5 shadow-none transition-colors duration-ui hover:border-primary/30">
            <div
              role="button"
              tabindex="0"
              class="ui-focus -m-2 flex min-w-0 flex-1 cursor-pointer flex-col gap-3 rounded-md p-2 text-left transition-colors duration-ui hover:bg-muted/45"
              @click="openReview(note)"
              @keydown.enter.prevent="openReview(note)"
              @keydown.space.prevent="openReview(note)"
            >
              <span class="flex min-w-0 items-start gap-2">
                <span class="min-w-0 flex-1 line-clamp-2 break-words text-sm font-semibold text-foreground">
                  {{ note.title || note.rawContent }}
                </span>
                <Badge variant="secondary" class="shrink-0">{{ contentTypeLabel[note.contentType] || '文本' }}</Badge>
              </span>
              <span class="flex flex-wrap gap-1.5">
                <Badge :variant="statusInfo(note).variant">
                  <span
                    v-if="note.status === 0 || note.status === 1"
                    class="mr-1 inline-block size-1.5 animate-pulse rounded-full bg-current motion-reduce:animate-none"
                  />
                  {{ statusInfo(note).text }}
                </Badge>
                <Badge v-for="tag in note.tags" :key="tag" variant="outline">{{ tag }}</Badge>
              </span>
              <span v-if="note.intent" class="flex items-start gap-1.5 text-sm leading-5 text-muted-foreground">
                <component :is="iconMap.bulb" class="mt-0.5 size-3.5 shrink-0 text-primary" />
                <span class="line-clamp-2 break-words">{{ note.intent }}</span>
              </span>
              <span class="line-clamp-3 whitespace-pre-wrap break-words text-xs leading-5 text-muted-foreground">
                {{ note.rawContent }}
              </span>
              <span class="mt-auto flex min-w-0 items-center gap-2 border-t border-solid border-border pt-3 text-xs text-muted-foreground">
                <span>{{ formatTime(note.createTime) }}</span>
                <Tooltip v-if="note.errorMsg" :content="note.errorMsg">
                  <span
                    tabindex="0"
                    class="ui-focus inline-flex size-4 items-center justify-center rounded-full bg-destructive text-xs text-destructive-foreground"
                    :aria-label="note.errorMsg"
                  >!</span>
                </Tooltip>
                <span v-if="note.remoteUid" class="truncate">uid: {{ note.remoteUid }}</span>
                <span class="ml-auto shrink-0 text-primary">审核</span>
              </span>
            </div>
          </Card>
        </li>
      </ul>

      <nav v-if="total > query.pageSize" class="flex items-center justify-center gap-3 py-2" aria-label="收集箱分页">
        <Button variant="outline" size="sm" :disabled="query.pageNum <= 1" @click="onPageChange(query.pageNum - 1)">
          上一页
        </Button>
        <span class="text-sm tabular-nums text-muted-foreground">
          {{ query.pageNum }} / {{ Math.ceil(total / query.pageSize) }}
        </span>
        <Button
          variant="outline"
          size="sm"
          :disabled="query.pageNum * query.pageSize >= total"
          @click="onPageChange(query.pageNum + 1)"
        >
          下一页
        </Button>
      </nav>
    </template>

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
