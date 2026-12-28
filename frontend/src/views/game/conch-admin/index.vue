<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Tabs from '@/components/ui/tabs/Tabs.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import {
  createConchAnswer,
  deleteConchAnswer,
  getConchAnswerAudio,
  getConchAnswerPage,
  getConchRecordPage,
  toggleConchAnswerEnabled,
  updateConchAnswer,
} from '@/api/conch'
import { getSetting, setSetting } from '@/api/ai'
import { uploadFile } from '@/api/file'
import type { ConchAnswer, ConchAnswerQuery, ConchRecord } from '@/types/api'
import { formatTime } from '@/utils/format'
import { iconMap } from '@/utils/icons'

const notice = ref('')
let noticeTimer: number | null = null

function showNotice(text: string) {
  notice.value = text
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = ''
    noticeTimer = null
  }, 2600)
}

const aiEnabled = ref(1)
const aiLoading = ref(false)

async function loadAiConfig() {
  try {
    const value = await getSetting('conch_ai_enabled')
    aiEnabled.value = value === '0' ? 0 : 1
  } catch {
    // 设置读取失败时保持服务端默认策略。
  }
}

async function toggleAi() {
  const previous = aiEnabled.value
  const next = previous === 1 ? 0 : 1
  aiEnabled.value = next
  aiLoading.value = true
  try {
    await setSetting('conch_ai_enabled', String(next))
    showNotice(next === 1 ? '已开启 AI 语义匹配' : '已切换为纯随机模式')
  } catch {
    aiEnabled.value = previous
  } finally {
    aiLoading.value = false
  }
}

const activeTab = ref('answers')
const query = reactive<ConchAnswerQuery>({ answerText: '', enabled: null, pageNum: 1, pageSize: 10 })
const answerTotal = ref(0)
const answerLoading = ref(false)
const answerError = ref(false)
const answerRows = ref<ConchAnswer[]>([])

const enabledOptions = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '已启用' },
  { value: '0', label: '已禁用' },
]
const enabledValue = computed({
  get: () => (query.enabled === null ? 'all' : String(query.enabled)),
  set: (value: string | undefined) => {
    query.enabled = value === 'all' || value === undefined ? null : Number(value)
  },
})

async function loadAnswers(background = false) {
  if (!background) {
    answerLoading.value = true
    answerError.value = false
  }
  try {
    const res = await getConchAnswerPage(query)
    answerRows.value = res.records
    answerTotal.value = res.total
    answerError.value = false
  } catch {
    answerError.value = true
  } finally {
    answerLoading.value = false
  }
}

function searchAnswers() {
  query.pageNum = 1
  void loadAnswers()
}

function changeAnswerPage(page: number) {
  query.pageNum = page
  void loadAnswers()
}

async function toggleAnswer(row: ConchAnswer, enabled: number) {
  try {
    await toggleConchAnswerEnabled(row.id, enabled)
    showNotice(enabled === 1 ? '预设已启用' : '预设已禁用')
    await loadAnswers(true)
  } catch {
    // 请求拦截器负责即时错误提示。
  }
}

const pendingDelete = ref<ConchAnswer | null>(null)
const deleteLoading = ref(false)

async function confirmDelete() {
  if (!pendingDelete.value || deleteLoading.value) return
  deleteLoading.value = true
  try {
    await deleteConchAnswer(pendingDelete.value.id)
    showNotice('预设已删除')
    pendingDelete.value = null
    await loadAnswers(true)
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    deleteLoading.value = false
  }
}

const editOpen = ref(false)
const editError = ref('')
const editSaving = ref(false)
const editing = ref<{
  id: number | null
  answerText: string
  matchDescription: string
  fileId: number | null
} | null>(null)

function openCreate() {
  editing.value = { id: null, answerText: '', matchDescription: '', fileId: null }
  editError.value = ''
  editOpen.value = true
}

function openEdit(row: ConchAnswer) {
  editing.value = {
    id: row.id,
    answerText: row.answerText,
    matchDescription: row.matchDescription || '',
    fileId: row.fileId,
  }
  editError.value = ''
  editOpen.value = true
}

function fileIdFromUrl(url: string) {
  return Number(url.split('/').pop())
}

async function uploadAudio(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || !editing.value) return
  try {
    const url = await uploadFile(file, true, 'conch-audio')
    editing.value.fileId = fileIdFromUrl(url)
    editError.value = ''
    showNotice('音频上传成功')
  } catch {
    editError.value = '音频上传失败，请重试'
  } finally {
    input.value = ''
  }
}

async function saveAnswer() {
  if (!editing.value || editSaving.value) return
  const answerText = editing.value.answerText.trim()
  if (!answerText) {
    editError.value = '请输入回答文本'
    return
  }
  if (!editing.value.fileId) {
    editError.value = '请上传音频'
    return
  }
  editSaving.value = true
  try {
    const payload = {
      answerText,
      matchDescription: editing.value.matchDescription.trim() || undefined,
      fileId: editing.value.fileId,
    }
    if (editing.value.id) {
      await updateConchAnswer({ id: editing.value.id, ...payload })
    } else {
      await createConchAnswer(payload)
    }
    showNotice(editing.value.id ? '预设已更新' : '预设已新增')
    editOpen.value = false
    await loadAnswers(true)
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    editSaving.value = false
  }
}

const currentAudioId = ref<number | null>(null)
const currentAudioUrl = ref<string | null>(null)
const audioLoadingId = ref<number | null>(null)

function revokeAudio() {
  if (currentAudioUrl.value) {
    URL.revokeObjectURL(currentAudioUrl.value)
    currentAudioUrl.value = null
  }
}

async function toggleAudio(row: ConchAnswer) {
  if (currentAudioId.value === row.id) {
    currentAudioId.value = null
    revokeAudio()
    return
  }
  revokeAudio()
  audioLoadingId.value = row.id
  try {
    const blob = await getConchAnswerAudio(row.id)
    currentAudioUrl.value = URL.createObjectURL(blob)
    currentAudioId.value = row.id
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    audioLoadingId.value = null
  }
}

const recordPage = reactive({ pageNum: 1, pageSize: 10 })
const recordLoading = ref(false)
const recordError = ref(false)
const records = ref<ConchRecord[]>([])
const recordTotal = ref(0)
let recordsLoaded = false

async function loadRecords() {
  recordLoading.value = true
  recordError.value = false
  try {
    const res = await getConchRecordPage(recordPage.pageNum, recordPage.pageSize)
    records.value = res.records
    recordTotal.value = res.total
  } catch {
    recordError.value = true
  } finally {
    recordLoading.value = false
  }
}

function changeRecordPage(page: number) {
  recordPage.pageNum = page
  void loadRecords()
}

function changeTab(value: string | undefined) {
  activeTab.value = value || 'answers'
  if (activeTab.value === 'records' && !recordsLoaded && !recordLoading.value) {
    recordsLoaded = true
    void loadRecords()
  }
}

onMounted(() => {
  void loadAiConfig()
  void loadAnswers()
})

onBeforeUnmount(() => {
  revokeAudio()
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})
</script>

<template>
  <main class="conch-admin flex min-h-full flex-col gap-4 overflow-y-auto ui-scrollbar">
    <header class="conch-admin-heading">
      <div>
        <p class="conch-admin-eyebrow">工具 / 神奇海螺</p>
        <h1>海螺管理</h1>
        <p>维护回答库、音频与语义匹配策略，并回看游客和登录用户的提问。</p>
      </div>
      <div class="conch-admin-heading-actions">
        <Button size="sm" variant="outline" @click="loadAnswers()">
          <component :is="iconMap.refresh" class="size-3.5" />刷新
        </Button>
        <Button size="sm" @click="openCreate">
          <component :is="iconMap.add" class="size-3.5" />新增预设
        </Button>
      </div>
    </header>

    <p v-if="notice" class="conch-admin-notice" role="status">{{ notice }}</p>

    <section class="conch-admin-overview" aria-label="当前策略">
      <div class="conch-admin-strategy">
        <div class="conch-admin-strategy-icon" aria-hidden="true"><component :is="iconMap.sparkles" /></div>
        <div>
          <div class="conch-admin-strategy-title">
            <h2>AI 语义匹配</h2>
            <Badge :variant="aiEnabled === 1 ? 'success' : 'secondary'">{{ aiEnabled === 1 ? '已开启' : '纯随机' }}</Badge>
          </div>
          <p>{{ aiEnabled === 1 ? '先理解问题语义，再从最接近的几条回答里随机选一条。回答更贴合，但会调用模型。' : '不调用模型，直接从全部启用回答里随机挑一条。速度更快，相关性会弱一些。' }}</p>
        </div>
        <button
          class="conch-admin-switch ui-focus"
          type="button"
          role="switch"
          :aria-checked="aiEnabled === 1"
          :aria-label="aiEnabled === 1 ? '关闭 AI 语义匹配' : '开启 AI 语义匹配'"
          :disabled="aiLoading"
          :class="aiEnabled === 1 ? 'is-on' : 'is-off'"
          @click="toggleAi"
        >
          <span />
        </button>
      </div>
      <div class="conch-admin-metrics">
        <div><span>当前页启用</span><strong>{{ answerRows.filter((row) => row.enabled === 1).length }}<small>/ {{ answerRows.length }}</small></strong></div>
        <div><span>回答库总数</span><strong>{{ answerTotal }}</strong></div>
        <div><span>当前页命中</span><strong>{{ answerRows.reduce((sum, row) => sum + (row.hits || 0), 0) }}</strong></div>
      </div>
    </section>

    <Tabs v-model="activeTab" :items="[
      { value: 'answers', label: '预设回答' },
      { value: 'records', label: '提问历史' },
    ]" class="conch-admin-tabs" @update:model-value="changeTab">
      <template #content-answers>
        <section class="conch-admin-panel flex min-h-0 flex-col">
          <form class="conch-admin-toolbar" @submit.prevent="searchAnswers">
            <div class="conch-admin-search">
              <component :is="iconMap.search" aria-hidden="true" />
              <Input v-model="query.answerText" type="search" aria-label="搜索回答文本" placeholder="搜索回答文本或匹配描述" />
            </div>
            <div class="conch-admin-filter">
              <Select v-model="enabledValue" :options="enabledOptions" class="w-full" trigger-label="按启用状态筛选" @update:model-value="searchAnswers" />
            </div>
            <Button type="submit" size="sm" variant="outline">筛选</Button>
          </form>

          <ErrorState v-if="answerError" class="conch-admin-state" description="回答库加载失败，请稍后重试" @retry="loadAnswers()" />
          <div v-else-if="answerLoading && !answerRows.length" class="conch-admin-loading" aria-label="正在加载回答库">
            <Skeleton v-for="index in 6" :key="index" class="h-12 w-full" />
          </div>
          <Empty v-else-if="!answerRows.length" title="还没有预设回答" description="新增回答并上传音频后，神奇海螺才会开始说话。">
            <Button size="sm" @click="openCreate">新增预设</Button>
          </Empty>
          <template v-else>
            <div class="conch-admin-table-wrap ui-scrollbar overflow-x-auto">
              <table class="conch-admin-table">
                <thead>
                  <tr>
                    <th class="w-20">回答</th>
                    <th>匹配描述</th>
                    <th class="w-20">状态</th>
                    <th class="w-20">命中</th>
                    <th class="w-20">音频</th>
                    <th class="w-36">创建时间</th>
                    <th class="w-32 text-right">操作</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in answerRows" :key="row.id">
                    <td>
                      <div class="conch-admin-answer">
                        <span class="conch-admin-answer-id">#{{ row.id }}</span>
                        <strong>{{ row.answerText }}</strong>
                      </div>
                    </td>
                    <td><p class="conch-admin-description">{{ row.matchDescription || '—' }}</p></td>
                    <td><Badge :variant="row.enabled === 1 ? 'success' : 'secondary'">{{ row.enabled === 1 ? '启用' : '禁用' }}</Badge></td>
                    <td class="tabular-nums">{{ row.hits ?? 0 }}</td>
                    <td>
                      <Button size="sm" variant="link" :disabled="audioLoadingId === row.id" @click="toggleAudio(row)">
                        {{ audioLoadingId === row.id ? '加载中' : currentAudioId === row.id ? '停止' : '试听' }}
                      </Button>
                    </td>
                    <td class="whitespace-nowrap text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                    <td>
                      <div class="conch-admin-row-actions">
                        <Button size="sm" variant="ghost" @click="openEdit(row)">编辑</Button>
                        <Button size="sm" variant="ghost" class="text-destructive" @click="pendingDelete = row">删除</Button>
                      </div>
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="conch-admin-mobile-list">
              <article v-for="row in answerRows" :key="row.id" class="conch-admin-mobile-card">
                <div class="conch-admin-mobile-card-head">
                  <div class="conch-admin-answer">
                    <span class="conch-admin-answer-id">#{{ row.id }}</span>
                    <strong>{{ row.answerText }}</strong>
                  </div>
                  <Badge :variant="row.enabled === 1 ? 'success' : 'secondary'">{{ row.enabled === 1 ? '启用' : '禁用' }}</Badge>
                </div>
                <p v-if="row.matchDescription" class="conch-admin-description">{{ row.matchDescription }}</p>
                <div class="conch-admin-mobile-meta">
                  <span>命中 {{ row.hits ?? 0 }} 次</span>
                  <span>{{ formatTime(row.createTime) }}</span>
                </div>
                <div class="conch-admin-row-actions">
                  <Button size="sm" variant="outline" :disabled="audioLoadingId === row.id" @click="toggleAudio(row)">
                    {{ audioLoadingId === row.id ? '加载中' : currentAudioId === row.id ? '停止' : '试听' }}
                  </Button>
                  <Button size="sm" variant="ghost" @click="toggleAnswer(row, row.enabled === 1 ? 0 : 1)">{{ row.enabled === 1 ? '禁用' : '启用' }}</Button>
                  <Button size="sm" variant="ghost" @click="openEdit(row)">编辑</Button>
                  <Button size="sm" variant="ghost" class="text-destructive" @click="pendingDelete = row">删除</Button>
                </div>
              </article>
            </div>
          </template>
          <TablePagination :page="query.pageNum" :page-size="query.pageSize" :total="answerTotal" :page-sizes="[10]" @page-change="changeAnswerPage" />
        </section>
        <audio v-if="currentAudioUrl" :src="currentAudioUrl" controls autoplay class="mt-3 w-full" @ended="currentAudioId = null"></audio>
      </template>

      <template #content-records>
        <section class="conch-admin-panel flex min-h-0 flex-col">
          <ErrorState v-if="recordError" class="conch-admin-state" description="提问历史加载失败，请稍后重试" @retry="loadRecords" />
          <div v-else-if="recordLoading && !records.length" class="conch-admin-loading" aria-label="正在加载提问历史">
            <Skeleton v-for="index in 6" :key="index" class="h-12 w-full" />
          </div>
          <Empty v-else-if="!records.length" title="还没有提问记录" description="游客和登录用户在神奇海螺页面提问后，会出现在这里。" />
          <template v-else>
            <div class="conch-admin-table-wrap ui-scrollbar overflow-x-auto">
              <table class="conch-admin-table conch-admin-records-table">
                <thead>
                  <tr>
                    <th class="w-20">记录</th>
                    <th>用户问题</th>
                    <th>命中回答</th>
                    <th class="w-24">用户</th>
                    <th class="w-36">提问时间</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in records" :key="row.id">
                    <td class="tabular-nums text-muted-foreground">#{{ row.id }}</td>
                    <td><p class="conch-admin-question">{{ row.questionText }}</p></td>
                    <td><p class="conch-admin-description">{{ row.answerText || '未命中预设' }}</p></td>
                    <td><Badge variant="secondary">{{ row.userId || '游客' }}</Badge></td>
                    <td class="whitespace-nowrap text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="conch-admin-mobile-list">
              <article v-for="row in records" :key="row.id" class="conch-admin-mobile-card">
                <p class="conch-admin-question">{{ row.questionText }}</p>
                <p class="conch-admin-description">{{ row.answerText || '未命中预设' }}</p>
                <div class="conch-admin-mobile-meta">
                  <Badge variant="secondary">{{ row.userId || '游客' }}</Badge>
                  <span>{{ formatTime(row.createTime) }}</span>
                </div>
              </article>
            </div>
          </template>
          <TablePagination :page="recordPage.pageNum" :page-size="recordPage.pageSize" :total="recordTotal" :page-sizes="[10]" @page-change="changeRecordPage" />
        </section>
      </template>
    </Tabs>

    <Drawer v-model:open="editOpen" :title="editing?.id ? '编辑预设回答' : '新增预设回答'" class="conch-admin-drawer">
      <form v-if="editing" class="conch-admin-edit-form" @submit.prevent="saveAnswer">
        <div class="conch-admin-form-intro">
          <span aria-hidden="true"><component :is="iconMap.conch" /></span>
          <p>{{ editing.id ? '修改回答后，海螺会立即使用新版本。' : '回答会进入海螺的声音库，选得越具体，匹配越准确。' }}</p>
        </div>
        <label>
          <span>回答文本</span>
          <Textarea v-model="editing.answerText" :rows="3" maxlength="200" placeholder="如：先别急着找答案，把问题再说得具体一点。" aria-label="回答文本" />
          <small>{{ editing.answerText.length }} / 200</small>
        </label>
        <label>
          <span>匹配描述</span>
          <Textarea v-model="editing.matchDescription" :rows="4" maxlength="500" placeholder="帮助 AI 理解这条回答适合什么问题，如：适合犹豫不决、需要鼓励的问题。" aria-label="匹配描述" />
          <small>{{ editing.matchDescription.length }} / 500</small>
        </label>
        <div class="conch-admin-audio-field">
          <span>回答音频</span>
          <audio v-if="editing.fileId" :src="`/file/${editing.fileId}`" controls class="h-10 max-w-full" />
          <label class="conch-admin-upload">
            <component :is="iconMap.volume" class="size-4" />
            {{ editing.fileId ? '重新上传音频' : '上传音频' }}
            <input type="file" accept="audio/*" class="sr-only" @change="uploadAudio" />
          </label>
          <small>游客也会听到这段语音，上传后请试听确认。</small>
        </div>
        <p v-if="editError" class="conch-admin-form-error" role="alert">{{ editError }}</p>
        <div class="conch-admin-form-actions">
          <Button type="button" variant="outline" @click="editOpen = false">取消</Button>
          <Button type="submit" :disabled="editSaving">{{ editSaving ? '保存中…' : editing.id ? '保存修改' : '新增回答' }}</Button>
        </div>
      </form>
    </Drawer>

    <Dialog :open="pendingDelete !== null" title="删除这条预设？" description="删除后，海螺将不再使用这条回答，此操作无法撤销。"
      @update:open="(open: boolean | undefined) => { if (!open) pendingDelete = null }">
      <p class="conch-admin-delete-copy">确定删除“{{ pendingDelete?.answerText }}”？</p>
      <template #footer>
        <Button variant="outline" @click="pendingDelete = null">取消</Button>
        <Button variant="destructive" :disabled="deleteLoading" @click="confirmDelete">{{ deleteLoading ? '删除中…' : '确认删除' }}</Button>
      </template>
    </Dialog>
  </main>
</template>

<style scoped>
.conch-admin {
  width: 100%;
  max-width: 1280px;
  margin: 0 auto;
  padding: 0 0 16px;
  color: rgb(var(--ui-foreground));
}

.conch-admin-heading {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 20px;
  padding-bottom: 16px;
  border-bottom: 1px solid rgb(var(--ui-border));
}

.conch-admin-eyebrow {
  margin: 0 0 6px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 11px;
  font-weight: 700;
  letter-spacing: .06em;
}

.conch-admin-heading h1 {
  margin: 0;
  font-size: 24px;
  font-weight: 700;
  letter-spacing: -.03em;
}

.conch-admin-heading p:last-child {
  max-width: 42em;
  margin: 7px 0 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 13px;
  line-height: 1.65;
}

.conch-admin-heading-actions {
  display: flex;
  flex: 0 0 auto;
  gap: 8px;
}

.conch-admin-notice {
  margin: 0;
  padding: 8px 12px;
  border: 1px solid rgb(var(--ui-border));
  border-radius: 6px;
  color: rgb(var(--ui-foreground));
  background: rgb(var(--ui-muted) / .48);
  font-size: 12px;
}

.conch-admin-overview {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(260px, .85fr);
  gap: 12px;
}

.conch-admin-strategy {
  min-height: 112px;
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 17px;
  border: 1px solid rgb(var(--ui-border));
  border-radius: 8px;
  background: rgb(var(--ui-card));
}

.conch-admin-strategy-icon {
  width: 34px;
  height: 34px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border-radius: 7px;
  color: rgb(var(--ui-primary));
  background: rgb(var(--ui-accent));
}

.conch-admin-strategy-icon svg {
  width: 17px;
  height: 17px;
}

.conch-admin-strategy-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.conch-admin-strategy-title h2 {
  margin: 0;
  font-size: 14px;
  font-weight: 700;
}

.conch-admin-strategy p {
  max-width: 42em;
  margin: 6px 0 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 12px;
  line-height: 1.65;
}

.conch-admin-switch {
  width: 42px;
  height: 24px;
  flex: 0 0 auto;
  margin: 2px 0 0 auto;
  padding: 2px;
  border-radius: 999px;
  background: rgb(var(--ui-muted));
  transition: background-color 160ms ease;
}

.conch-admin-switch span {
  width: 20px;
  height: 20px;
  display: block;
  border-radius: 50%;
  background: rgb(var(--ui-card));
  box-shadow: 0 1px 3px rgb(0 0 0 / .2);
  transition: transform 160ms ease;
}

.conch-admin-switch.is-on { background: rgb(var(--ui-primary)); }
.conch-admin-switch.is-on span { transform: translateX(18px); }
.conch-admin-switch:disabled { cursor: wait; opacity: .6; }

.conch-admin-metrics {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.conch-admin-metrics > div {
  min-width: 0;
  padding: 13px 12px;
  border: 1px solid rgb(var(--ui-border));
  border-radius: 8px;
  background: rgb(var(--ui-card));
}

.conch-admin-metrics span {
  display: block;
  color: rgb(var(--ui-muted-foreground));
  font-size: 10px;
  white-space: nowrap;
}

.conch-admin-metrics strong {
  display: block;
  margin-top: 8px;
  font-size: 23px;
  font-weight: 700;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.conch-admin-metrics small {
  margin-left: 3px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 11px;
  font-weight: 400;
}

.conch-admin-tabs {
  min-height: 0;
  flex: 1;
}

.conch-admin-panel {
  overflow: hidden;
  border: 1px solid rgb(var(--ui-border));
  border-radius: 8px;
  background: rgb(var(--ui-card));
}

.conch-admin-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 11px;
  border-bottom: 1px solid rgb(var(--ui-border));
  background: rgb(var(--ui-muted) / .22);
}

.conch-admin-search {
  min-width: 180px;
  flex: 1;
  position: relative;
}

.conch-admin-search > svg {
  width: 15px;
  height: 15px;
  position: absolute;
  left: 10px;
  top: 50%;
  z-index: 1;
  color: rgb(var(--ui-muted-foreground));
  transform: translateY(-50%);
}

.conch-admin-search :deep(input) {
  padding-left: 31px;
}

.conch-admin-filter {
  flex: 0 0 auto;
  width: 164px;
}

.conch-admin-table-wrap {
  overflow-x: auto;
}

.conch-admin-table {
  width: 100%;
  min-width: 880px;
  border-collapse: collapse;
  text-align: left;
  font-size: 13px;
}

.conch-admin-records-table { min-width: 760px; }

.conch-admin-table th {
  padding: 9px 12px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 11px;
  font-weight: 600;
  white-space: nowrap;
}

.conch-admin-table td {
  padding: 11px 12px;
  border-top: 1px solid rgb(var(--ui-border));
  vertical-align: middle;
}

.conch-admin-table tbody tr:hover {
  background: rgb(var(--ui-muted) / .28);
}

.conch-admin-answer {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
}

.conch-admin-answer strong {
  min-width: 0;
  overflow: hidden;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.conch-admin-answer-id {
  flex: 0 0 auto;
  color: rgb(var(--ui-muted-foreground));
  font-family: var(--mono-font);
  font-size: 10px;
}

.conch-admin-description {
  max-width: 26em;
  margin: 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 12px;
  line-height: 1.6;
}

.conch-admin-question {
  max-width: 28em;
  margin: 0;
  font-weight: 500;
  line-height: 1.65;
}

.conch-admin-row-actions {
  display: flex;
  justify-content: flex-end;
  gap: 2px;
}

.conch-admin-state,
.conch-admin-loading {
  min-height: 260px;
  padding: 20px;
}

.conch-admin-loading {
  display: grid;
  align-content: center;
  gap: 8px;
}

.conch-admin-mobile-list { display: none; }

.conch-admin-mobile-card {
  padding: 15px;
  border-top: 1px solid rgb(var(--ui-border));
}

.conch-admin-mobile-card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
}

.conch-admin-mobile-card-head .conch-admin-answer strong {
  white-space: normal;
}

.conch-admin-mobile-card > .conch-admin-description {
  margin-top: 8px;
}

.conch-admin-mobile-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 11px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 11px;
}

.conch-admin-mobile-card .conch-admin-row-actions {
  justify-content: flex-start;
  margin-top: 12px;
}

.conch-admin-edit-form {
  display: flex;
  flex-direction: column;
  gap: 19px;
}

.conch-admin-form-intro {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 11px 12px;
  border-radius: 6px;
  background: rgb(var(--ui-muted) / .55);
}

.conch-admin-form-intro > span {
  width: 24px;
  height: 24px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  color: rgb(var(--ui-primary));
}

.conch-admin-form-intro svg { width: 17px; height: 17px; }
.conch-admin-form-intro p { margin: 2px 0 0; color: rgb(var(--ui-muted-foreground)); font-size: 12px; line-height: 1.65; }

.conch-admin-edit-form label > span,
.conch-admin-audio-field > span {
  display: block;
  margin-bottom: 7px;
  font-size: 13px;
  font-weight: 600;
}

.conch-admin-edit-form label > small,
.conch-admin-audio-field > small {
  display: block;
  margin-top: 6px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 11px;
  line-height: 1.55;
}

.conch-admin-edit-form label > small { text-align: right; }

.conch-admin-audio-field {
  padding: 14px;
  border: 1px dashed rgb(var(--ui-border));
  border-radius: 8px;
}

.conch-admin-audio-field audio { margin-bottom: 10px; }

.conch-admin-upload {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  min-height: 36px;
  padding: 0 12px;
  border: 1px solid rgb(var(--ui-input));
  border-radius: 6px;
  color: rgb(var(--ui-foreground));
  cursor: pointer;
  font-size: 12px;
  font-weight: 600;
}

.conch-admin-upload:hover { background: rgb(var(--ui-muted)); }

.conch-admin-form-error {
  margin: 0;
  color: rgb(var(--ui-destructive));
  font-size: 12px;
}

.conch-admin-form-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 14px;
  border-top: 1px solid rgb(var(--ui-border));
}

.conch-admin-delete-copy {
  margin: 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 13px;
  line-height: 1.65;
}

@media (max-width: 1024px) {
  .conch-admin-overview { grid-template-columns: 1fr; }
}

@media (max-width: 768px) {
  .conch-admin { padding-bottom: 18px; }
  .conch-admin-heading { align-items: flex-start; flex-direction: column; gap: 14px; }
  .conch-admin-heading-actions { width: 100%; }
  .conch-admin-heading-actions > * { flex: 1; }
  .conch-admin-strategy { padding: 14px; }
  .conch-admin-metrics { gap: 6px; }
  .conch-admin-metrics > div { padding: 11px 9px; }
  .conch-admin-metrics strong { font-size: 20px; }
  .conch-admin-toolbar { align-items: stretch; flex-wrap: wrap; }
  .conch-admin-search { flex: 1 0 100%; }
  .conch-admin-filter { flex: 1; width: auto; }
  .conch-admin-table-wrap { display: none; }
  .conch-admin-mobile-list { display: block; }
  .conch-admin-mobile-card:first-child { border-top: 0; }
}

@media (prefers-reduced-motion: reduce) {
  .conch-admin-switch,
  .conch-admin-switch span { transition: none; }
}
</style>
