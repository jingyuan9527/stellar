<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  NButton, NInput, NTag, NDrawer, NDrawerContent, NIcon, NSpin,
  NTooltip, NPopconfirm, NDynamicTags, NForm, NFormItem, NSwitch,
  useMessage,
} from 'naive-ui'
import type { FormInst } from 'naive-ui'
import BrandEmpty from '@/components/BrandEmpty.vue'
import StateError from '@/components/StateError.vue'
import {
  captureInbox, getInboxPage, getInboxStats, reorganizeInbox,
  updateInboxNote, pushInboxNote, deleteInboxNote,
} from '@/api/inbox'
import type { InboxNote, InboxStats } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'
import { renderMarkdown } from '@/utils/markdown'

const message = useMessage()

// ===== 丢入卡（进入页面自动聚焦，灵感速记零点击成本）=====
const captureInput = ref('')
const capturing = ref(false)
const captureRef = ref<InstanceType<typeof NInput> | null>(null)

async function handleCapture() {
  const content = captureInput.value.trim()
  if (!content) {
    message.warning('请输入要丢入的内容')
    return
  }
  capturing.value = true
  try {
    await captureInbox({ content })
    message.success('已丢入，AI 整理中')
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
      return { text: '整理中', type: 'info' as const }
    case 2:
      return { text: '待审核', type: 'warning' as const }
    case 3:
      return { text: '失败', type: 'error' as const }
    default:
      return { text: '已推送', type: 'success' as const }
  }
}

const contentTypeLabel: Record<string, string> = { GITHUB: 'GitHub', URL: '链接', TEXT: '文本' }

// ===== 审核抽屉 =====
const drawerShow = ref(false)
const editing = ref<InboxNote | null>(null)
const formRef = ref<FormInst | null>(null)
const saving = ref(false)
const pushing = ref(false)
const reorganizing = ref(false)
const previewMode = ref(false)

const formModel = reactive({
  title: '',
  intent: '',
  tags: [] as string[],
  organizedContent: '',
})

const formRules = {
  organizedContent: { required: true, message: '整理正文不能为空（推送必需）', trigger: 'blur' },
}

function openReview(note: InboxNote) {
  editing.value = note
  formModel.title = note.title || ''
  formModel.intent = note.intent || ''
  formModel.tags = [...note.tags]
  formModel.organizedContent = note.organizedContent || ''
  previewMode.value = false
  drawerShow.value = true
}

/** 可编辑：待审核/失败；整理中/已推送只读查看 */
const editable = computed(() =>
  editing.value && (editing.value.status === 2 || editing.value.status === 3))

async function handleSave() {
  if (!editing.value) return
  await formRef.value?.validate()
  saving.value = true
  try {
    await updateInboxNote(editing.value.id, { ...formModel })
    message.success('已保存')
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
    message.success('已重新发起整理')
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
  await formRef.value?.validate()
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
    message.success(`已推送 Memos（uid=${res.remoteUid}）`)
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
  message.success('已删除（不影响远端 Memos）')
  drawerShow.value = false
  load()
  loadStats()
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
  captureRef.value?.focus()
})

onBeforeUnmount(() => {
  if (pollTimer) clearInterval(pollTimer)
  clearTimeout(searchTimer)
  window.removeEventListener('inbox:captured', onCaptured)
})
</script>

<template>
  <div class="inbox-page">
    <!-- 丢入卡：进入即聚焦 -->
    <div class="capture-card">
      <div class="capture-hint">
        <n-icon class="capture-icon"><component :is="iconMap.inbox" /></n-icon>
        <span>丢入 GitHub 地址 / 网址 / 一段话 —— AI 自动解析意图并整理成笔记</span>
      </div>
      <n-input
        ref="captureRef"
        v-model:value="captureInput"
        type="textarea"
        :autosize="{ minRows: 2, maxRows: 6 }"
        placeholder="随手丢点什么…（Ctrl + Enter 快速丢入）"
        @keydown="onCaptureKeydown"
      />
      <div class="capture-actions">
        <span class="capture-tip">整理完成后在「待审核」中确认推送 Memos</span>
        <n-button type="primary" :loading="capturing" @click="handleCapture">
          <template #icon><n-icon><component :is="iconMap.add" /></n-icon></template>
          丢入
        </n-button>
      </div>
    </div>

    <!-- 工具栏：搜索 + 状态过滤 -->
    <div class="toolbar">
      <n-input
        v-model:value="query.keyword"
        placeholder="搜索原始内容 / 标题 / 正文 / 标签"
        clearable
        class="search-input"
        @update:value="onSearch"
        @clear="() => { query.pageNum = 1; load() }"
      >
        <template #prefix>
          <n-icon><component :is="iconMap.search" /></n-icon>
        </template>
      </n-input>
      <div class="tab-pills">
        <button
          v-for="t in tabs"
          :key="t.key"
          class="tab-pill"
          :class="{ active: activeTab === t.key }"
          @click="selectTab(t.key)"
        >
          {{ t.label }}
          <span v-if="t.count > 0" class="pill-count">{{ t.count }}</span>
        </button>
      </div>
    </div>

    <!-- 列表 -->
    <StateError v-if="loadError" description="收集箱加载失败，请稍后重试" @retry="load" />

    <BrandEmpty
      v-else-if="!loading && list.length === 0 && !query.keyword && activeTab === 'all'"
      title="收集箱还是空的"
      description="在上方输入框丢入第一条内容，也可以在任意页面按 Alt + I 快速丢入"
    />

    <BrandEmpty
      v-else-if="!loading && list.length === 0"
      title="没有匹配的内容"
      description="换个关键词或状态试试"
    />

    <div v-else-if="loading" class="grid-loading">
      <n-spin size="large" />
    </div>

    <template v-else>
      <div class="cards-grid">
        <div v-for="n in list" :key="n.id" class="inbox-card" @click="openReview(n)">
          <div class="card-head">
            <n-ellipsis class="card-title" :tooltip="false">
              {{ n.title || n.rawContent }}
            </n-ellipsis>
            <n-tag size="small" :bordered="false" class="type-tag">{{ contentTypeLabel[n.contentType] || '文本' }}</n-tag>
            <n-tag :type="statusInfo(n).type" size="small" :bordered="false" class="status-tag">
              <span v-if="n.status === 0 || n.status === 1" class="status-spin"><n-spin :size="12" /></span>
              {{ statusInfo(n).text }}
            </n-tag>
          </div>

          <div v-if="n.intent" class="card-intent">
            <n-icon class="intent-icon"><component :is="iconMap.bulb" /></n-icon>
            <n-ellipsis :line-clamp="2" :tooltip="false">{{ n.intent }}</n-ellipsis>
          </div>

          <div class="card-raw">
            <n-ellipsis :line-clamp="2" :tooltip="false">{{ n.rawContent }}</n-ellipsis>
          </div>

          <div v-if="n.tags.length > 0" class="card-tags">
            <n-tag v-for="t in n.tags" :key="t" size="small" :bordered="false" class="meta-tag">{{ t }}</n-tag>
          </div>

          <div class="card-foot">
            <div class="foot-info">
              <span class="card-time">{{ formatTime(n.createTime) }}</span>
              <n-tooltip v-if="n.errorMsg">
                <template #trigger>
                  <span class="error-text">!</span>
                </template>
                {{ n.errorMsg }}
              </n-tooltip>
              <span v-if="n.remoteUid" class="uid-text">uid: {{ n.remoteUid }}</span>
            </div>
            <span class="card-more">审核 ›</span>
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

    <!-- 审核抽屉 -->
    <n-drawer v-model:show="drawerShow" placement="right" :width="560" class="review-drawer">
      <n-drawer-content :title="editing ? `审核：${editing.title || '未命名笔记'}` : '审核'">
        <div v-if="editing" class="review-body">
          <div class="raw-section">
            <div class="section-title">原始内容（只读）</div>
            <pre class="raw-content">{{ editing.rawContent }}</pre>
          </div>

          <n-form
            ref="formRef"
            :model="formModel"
            :rules="formRules"
            label-placement="top"
            :disabled="!editable"
          >
            <n-form-item label="标题" path="title">
              <n-input v-model:value="formModel.title" placeholder="笔记标题" />
            </n-form-item>
            <n-form-item label="目的（为什么会存它、之后想拿它做什么）" path="intent">
              <n-input v-model:value="formModel.intent" placeholder="一句话说明" />
            </n-form-item>
            <n-form-item label="标签" path="tags">
              <n-dynamic-tags v-model:value="formModel.tags" />
            </n-form-item>
            <n-form-item label="整理正文（Markdown，推送 Memos 的主体）" path="organizedContent">
              <template #label>
                <span>整理正文（Markdown，推送 Memos 的主体）</span>
                <n-switch
                  v-if="formModel.organizedContent"
                  v-model:value="previewMode"
                  size="small"
                  class="preview-switch"
                >
                  <template #checked>预览</template>
                  <template #unchecked>编辑</template>
                </n-switch>
              </template>
              <div v-if="previewMode" class="md-preview" v-html="renderMarkdown(formModel.organizedContent)" />
              <n-input
                v-else
                v-model:value="formModel.organizedContent"
                type="textarea"
                :autosize="{ minRows: 8, maxRows: 20 }"
                placeholder="AI 整理的笔记正文，可编辑"
              />
            </n-form-item>
          </n-form>
        </div>

        <template #footer>
          <div v-if="editing" class="drawer-actions">
            <n-popconfirm @positive-click="handleDelete(editing)">
              <template #trigger>
                <n-button size="small" type="error" secondary>删除</n-button>
              </template>
              确认删除收集箱记录？（不影响远端已推送的 memo）
            </n-popconfirm>
            <n-button
              v-if="editing.status === 2 || editing.status === 3"
              size="small"
              secondary
              :loading="reorganizing"
              @click="handleReorganize"
            >
              重新整理
            </n-button>
            <div class="spacer" />
            <n-button
              v-if="editable"
              size="small"
              :loading="saving"
              @click="handleSave"
            >
              保存
            </n-button>
            <n-button
              v-if="editing.status === 2"
              size="small"
              type="primary"
              :loading="pushing"
              @click="handlePush"
            >
              <template #icon><n-icon><component :is="iconMap.sync" /></n-icon></template>
              推送 Memos
            </n-button>
          </div>
        </template>
      </n-drawer-content>
    </n-drawer>
  </div>
</template>

<style scoped>
.inbox-page {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

/* ===== 丢入卡 ===== */
.capture-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-4);
  border-radius: var(--r-xl);
  background: var(--c-brand-bg);
  border: 1px solid var(--c-brand);
}
.capture-hint {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  font-weight: 500;
}
.capture-icon { color: var(--c-brand); }
.capture-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-2);
}
.capture-tip { font-size: var(--fs-xs); color: var(--c-text-3); }

/* ===== 工具栏 ===== */
.toolbar {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  flex-wrap: wrap;
}
.search-input { width: 280px; }

.tab-pills {
  display: flex;
  align-items: center;
  gap: var(--sp-1);
  flex-wrap: wrap;
}
.tab-pill {
  display: inline-flex;
  align-items: center;
  gap: var(--sp-1);
  padding: var(--sp-1) var(--sp-3);
  border-radius: 999px;
  border: 1px solid var(--c-border);
  background: var(--c-fill);
  color: var(--c-text-2);
  font-size: var(--fs-sm);
  cursor: pointer;
  transition: all 0.2s ease;
}
.tab-pill:hover { border-color: var(--c-brand); color: var(--c-brand); }
.tab-pill.active {
  background: var(--c-brand);
  border-color: var(--c-brand);
  color: #fff;
}
.pill-count {
  font-size: var(--fs-xs);
  padding: 0 6px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.25);
}
.tab-pill:not(.active) .pill-count {
  background: var(--c-fill-2);
  color: var(--c-text-2);
}

/* ===== 列表 ===== */
.grid-loading { display: flex; justify-content: center; padding: 60px 0; }

.cards-grid {
  display: grid;
  grid-template-columns: repeat(1, minmax(0, 1fr));
  gap: var(--sp-4);
}
@media (min-width: 768px) {
  .cards-grid { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
@media (min-width: 1025px) {
  .cards-grid { grid-template-columns: repeat(3, minmax(0, 1fr)); }
}

.inbox-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding: var(--sp-4);
  border-radius: var(--r-xl);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  box-shadow: var(--sh-card);
  cursor: pointer;
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
  animation: list-in 0.5s ease both;
}
.inbox-card:hover {
  transform: translateY(-4px) scale(1.01);
  box-shadow: var(--sh-hover);
  border-color: var(--c-brand);
}

.card-head { display: flex; align-items: center; gap: var(--sp-2); }
.card-title {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-md);
  font-weight: 600;
}
.type-tag, .status-tag { flex-shrink: 0; }
.status-spin { margin-right: 2px; }

.card-intent {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-1);
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  line-height: var(--lh-snug);
}
.intent-icon { flex-shrink: 0; color: var(--c-brand); margin-top: 2px; }

.card-raw {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  line-height: var(--lh-snug);
}

.card-tags { display: flex; flex-wrap: wrap; gap: var(--sp-1); }
.meta-tag { background: var(--c-fill-2); }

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
}
.card-time { font-size: var(--fs-xs); color: var(--c-text-3); white-space: nowrap; }
.error-text {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 16px;
  height: 16px;
  border-radius: 50%;
  background: var(--c-error, #d03050);
  color: #fff;
  font-size: var(--fs-xs);
  cursor: help;
}
.uid-text { font-size: var(--fs-xs); color: var(--c-text-3); }
.card-more { font-size: var(--fs-xs); color: var(--c-brand); }

.pagination { display: flex; justify-content: center; padding: var(--sp-4) 0; }

/* ===== 审核抽屉 ===== */
.review-body { display: flex; flex-direction: column; gap: var(--sp-4); }

.raw-section { display: flex; flex-direction: column; gap: var(--sp-2); }
.section-title {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  font-weight: 600;
}
.raw-content {
  margin: 0;
  padding: var(--sp-3);
  background: var(--c-fill-2);
  border-radius: var(--r-md);
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  white-space: pre-wrap;
  word-break: break-word;
  max-height: 200px;
  overflow-y: auto;
}

.preview-switch { margin-left: var(--sp-2); }
.md-preview {
  padding: var(--sp-3);
  background: var(--c-fill-2);
  border-radius: var(--r-md);
  font-size: var(--fs-sm);
  line-height: var(--lh-snug);
  max-height: 420px;
  overflow-y: auto;
}

.drawer-actions {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  width: 100%;
}
.spacer { flex: 1; }

@media (max-width: 768px) {
  .toolbar { gap: var(--sp-2); }
  .search-input { width: 100%; }
  .cards-grid { grid-template-columns: 1fr; }
}
</style>
