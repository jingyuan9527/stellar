<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Tabs from '@/components/ui/tabs/Tabs.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import { iconMap } from '@/utils/icons'
import {
  getConchAnswerPage, createConchAnswer, updateConchAnswer,
  deleteConchAnswer, toggleConchAnswerEnabled, getConchRecordPage,
  getConchAnswerAudio,
} from '@/api/conch'
import { formatTime } from '@/utils/format'
import { uploadFile } from '@/api/file'
import { getSetting, setSetting } from '@/api/ai'
import type { ConchAnswer, ConchAnswerQuery, ConchRecord } from '@/types/api'
const notice = ref('')
let noticeTimer: number | null = null

function showNotice(text: string) {
  notice.value = text
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = ''
    noticeTimer = null
  }, 2400)
}

// ===== AI 匹配开关 =====
const conchAiEnabled = ref(1)
const aiSwitchLoading = ref(false)

async function loadAiConfig() {
  try {
    const v = await getSetting('conch_ai_enabled')
    conchAiEnabled.value = v === '0' ? 0 : 1
  } catch {
    // 静默
  }
}

async function handleToggleAi(v: number) {
  conchAiEnabled.value = v
  aiSwitchLoading.value = true
  try {
    await setSetting('conch_ai_enabled', String(v))
    showNotice(v === 1 ? '已开启 AI 匹配' : '已关闭 AI 匹配（纯随机）')
  } catch {
    conchAiEnabled.value = v === 1 ? 0 : 1
  } finally {
    aiSwitchLoading.value = false
  }
}

// ===== 预设管理 =====
const query = reactive<ConchAnswerQuery>({ answerText: '', enabled: null, pageNum: 1, pageSize: 10 })
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<ConchAnswer[]>([])
const total = ref(0)
const activeTab = ref('answers')
const pendingDeleteId = ref<number | null>(null)

const enabledOptions = [
  { value: 'all', label: '全部状态' },
  { value: '1', label: '启用' },
  { value: '0', label: '禁用' },
]
const enabledValue = computed({
  get: () => (query.enabled === null ? 'all' : String(query.enabled)),
  set: (value: string | undefined) => {
    query.enabled = value === 'all' || value === undefined ? null : Number(value)
  },
})



const currentAudioId = ref<number | null>(null)
const currentAudioUrl = ref<string | null>(null)
const audioLoadingId = ref<number | null>(null)

function revokeAudioUrl() {
  if (currentAudioUrl.value) {
    URL.revokeObjectURL(currentAudioUrl.value)
    currentAudioUrl.value = null
  }
}

async function togglePlay(id: number) {
  if (currentAudioId.value === id) {
    currentAudioId.value = null
    revokeAudioUrl()
    return
  }
  revokeAudioUrl()
  audioLoadingId.value = id
  try {
    const blob = await getConchAnswerAudio(id)
    currentAudioUrl.value = URL.createObjectURL(blob)
    currentAudioId.value = id
  } catch {
    // 错误已由拦截器提示
  } finally {
    audioLoadingId.value = null
  }
}

async function loadData() {
  loading.value = true
  try {
    const res = await getConchAnswerPage(query)
    tableData.value = res.records
    total.value = res.total
    loadError.value = false
  } catch {
    // 页面级错误占位 + 重试，替代静默失败
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadData()
}

function handlePageChange(page: number) {
  query.pageNum = page
  loadData()
}

async function handleToggle(id: number, enabled: number) {
  try {
    await toggleConchAnswerEnabled(id, enabled)
    showNotice(enabled === 1 ? '已启用' : '已禁用')
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleDelete(id: number) {
  try {
    await deleteConchAnswer(id)
    showNotice('已删除')
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 新增/编辑 =====
const editShow = ref(false)
const editError = ref('')
const editSaving = ref(false)
const editing = ref<{ id: number | null; answerText: string; matchDescription: string; fileId: number | null } | null>(null)

function startAdd() {
  editing.value = { id: null, answerText: '', matchDescription: '', fileId: null }
  editError.value = ''
  editShow.value = true
}

function startEdit(row: ConchAnswer) {
  editing.value = {
    id: row.id,
    answerText: row.answerText,
    matchDescription: row.matchDescription || '',
    fileId: row.fileId,
  }
  editError.value = ''
  editShow.value = true
}

function parseFileId(url: string): number {
  return Number(url.split('/').pop())
}

async function customUpload(event: Event) {
  const input = event.target as HTMLInputElement
  const f = input.files?.[0]
  if (!f) {
    return
  }
  try {
    // 海螺预设音频游客可播放，需标记公开
    const url = await uploadFile(f, true, 'conch-audio')
    editing.value!.fileId = parseFileId(url)
    editError.value = ''
    showNotice('音频上传成功')
  } catch {
    editError.value = '音频上传失败，请重试'
  } finally {
    input.value = ''
  }
}

async function handleSave() {
  if (!editing.value || editSaving.value) return
  if (!editing.value.answerText.trim()) {
    editError.value = '请输入回答文本'
    return
  }
  if (!editing.value.fileId) {
    editError.value = '请上传音频'
    return
  }
  editSaving.value = true
  try {
    if (editing.value.id) {
      await updateConchAnswer({
        id: editing.value.id,
        answerText: editing.value.answerText,
        matchDescription: editing.value.matchDescription || undefined,
        fileId: editing.value.fileId,
      })
    } else {
      await createConchAnswer({
        answerText: editing.value.answerText,
        matchDescription: editing.value.matchDescription || undefined,
        fileId: editing.value.fileId,
      })
    }
    showNotice('已保存')
    editShow.value = false
    loadData()
  } catch {
    // 错误已由拦截器提示
  } finally {
    editSaving.value = false
  }
}

// ===== 提问历史 =====
const recordLoading = ref(false)
const recordData = ref<ConchRecord[]>([])
const recordTotal = ref(0)
const recordPage = reactive({ pageNum: 1, pageSize: 10 })

async function loadRecords() {
  recordLoading.value = true
  try {
    const res = await getConchRecordPage(recordPage.pageNum, recordPage.pageSize)
    recordData.value = res.records
    recordTotal.value = res.total
  } catch {
    // 错误已由拦截器提示
  } finally {
    recordLoading.value = false
  }
}

function handleRecordPageChange(page: number) {
  recordPage.pageNum = page
  loadRecords()
}

function handleTabChange(name: string | undefined) {
  if (name === 'records' && recordData.value.length === 0) {
    loadRecords()
  }
}

async function confirmDelete() {
  const id = pendingDeleteId.value
  pendingDeleteId.value = null
  if (id !== null) {
    await handleDelete(id)
  }
}

onBeforeUnmount(() => {
  revokeAudioUrl()
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})

onMounted(() => {
  loadData()
  loadAiConfig()
})
</script>

<template>
  <div class="mx-auto flex w-full max-w-7xl flex-col gap-6 pb-8">
    <header>
      <h1 class="m-0 text-2xl font-semibold text-foreground">神奇海螺</h1>
      <p class="m-0 mt-1 text-sm text-muted-foreground">维护回答库、匹配开关与游客提问记录。</p>
    </header>

    <section class="flex flex-col gap-4 rounded-lg border border-solid border-border bg-card p-4 text-card-foreground sm:flex-row sm:items-center sm:justify-between">
      <div>
        <label for="conch-ai-toggle" class="text-sm font-semibold">AI 语义匹配</label>
        <p class="m-0 mt-1 text-xs leading-5 text-muted-foreground">
          {{ conchAiEnabled === 1 ? '开启：AI 选 top-3 随机选 1（调用模型，较慢）' : '关闭：纯随机，不调用模型（较快）' }}
        </p>
      </div>
      <button
        id="conch-ai-toggle"
        class="conch-ai-toggle ui-focus relative inline-flex h-6 w-11 shrink-0 items-center rounded-full border border-solid border-transparent transition-colors duration-ui disabled:opacity-50"
        type="button"
        role="switch"
        :aria-checked="conchAiEnabled === 1"
        :disabled="aiSwitchLoading"
        :class="conchAiEnabled === 1 ? 'bg-primary' : 'bg-muted'"
        @click="handleToggleAi(conchAiEnabled === 1 ? 0 : 1)"
      >
        <span class="size-5 rounded-full bg-card shadow-sm transition-[margin] duration-ui" :class="conchAiEnabled === 1 ? 'ml-5' : 'ml-0'" />
        <span class="sr-only">切换 AI 语义匹配</span>
      </button>
    </section>

    <Tabs v-model="activeTab" :items="[
      { value: 'answers', label: '预设管理' },
      { value: 'records', label: '提问历史' },
    ]" @update:model-value="handleTabChange">
      <template #content-answers>
        <section class="rounded-lg border border-solid border-border bg-card text-card-foreground">
          <form class="flex flex-wrap items-end gap-2 border-b border-solid border-border p-4" @submit.prevent="handleSearch">
            <label class="flex min-w-40 flex-1 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
              回答文本
              <Input v-model="query.answerText" placeholder="回答文本" aria-label="回答文本" />
            </label>
            <label class="flex w-32 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
              状态
              <Select v-model="enabledValue" :options="enabledOptions" placeholder="全部状态" @update:model-value="handleSearch" />
            </label>
            <Button type="submit" variant="outline"><component :is="iconMap.search" class="size-4" />搜索</Button>
            <Button type="button" @click="startAdd"><component :is="iconMap.add" class="size-4" />新增预设</Button>
          </form>

          <ErrorState v-if="loadError" class="p-6" @retry="loadData" />
          <Empty v-else-if="!loading && !tableData.length" title="暂无预设回答" description="添加海螺可选择的回答，并上传对应音频。" class="py-12" />
          <div v-else-if="loading && !tableData.length" class="space-y-2 p-4" aria-label="正在加载">
            <Skeleton v-for="i in 5" :key="i" class="h-11 w-full" />
          </div>
          <div v-else class="hidden overflow-x-auto md:block">
            <table class="w-full min-w-[860px] border-collapse text-left text-sm">
              <thead class="text-xs text-muted-foreground">
                <tr class="border-b border-solid border-border">
                  <th class="w-16 px-4 py-2.5 font-medium">ID</th>
                  <th class="px-3 py-2.5 font-medium">回答文本</th>
                  <th class="px-3 py-2.5 font-medium">匹配描述</th>
                  <th class="w-20 px-3 py-2.5 text-right font-medium">命中</th>
                  <th class="w-20 px-3 py-2.5 font-medium">启用</th>
                  <th class="w-20 px-3 py-2.5 font-medium">音频</th>
                  <th class="w-40 px-3 py-2.5 font-medium">创建时间</th>
                  <th class="w-32 px-4 py-2.5 text-right font-medium">操作</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="row in tableData" :key="row.id" class="border-b border-solid border-border last:border-0">
                  <td class="px-4 py-3 tabular-nums text-muted-foreground">{{ row.id }}</td>
                  <td class="max-w-72 px-3 py-3 font-medium">{{ row.answerText }}</td>
                  <td class="max-w-64 px-3 py-3 text-xs leading-5 text-muted-foreground">{{ row.matchDescription || '—' }}</td>
                  <td class="px-3 py-3 text-right tabular-nums">{{ row.hits ?? 0 }}</td>
                  <td class="px-3 py-3">
                    <button type="button" role="switch" :aria-checked="row.enabled === 1" :aria-label="`启用 ${row.answerText}`" class="ui-focus inline-flex rounded-md px-1 py-1 text-xs font-medium" :class="row.enabled === 1 ? 'text-success' : 'text-muted-foreground'" @click="handleToggle(row.id, row.enabled === 1 ? 0 : 1)">
                      {{ row.enabled === 1 ? '已启用' : '已禁用' }}
                    </button>
                  </td>
                  <td class="px-3 py-3">
                    <Button size="sm" variant="link" :disabled="audioLoadingId === row.id" @click="togglePlay(row.id)">
                      {{ audioLoadingId === row.id ? '加载中…' : currentAudioId === row.id ? '停止' : '试听' }}
                    </Button>
                  </td>
                  <td class="whitespace-nowrap px-3 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                  <td class="px-4 py-3">
                    <div class="flex justify-end gap-1">
                      <Button size="sm" variant="ghost" @click="startEdit(row)">编辑</Button>
                      <Button size="sm" variant="ghost" class="text-destructive" @click="pendingDeleteId = row.id">删除</Button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="divide-y divide-solid divide-border md:hidden">
            <article v-for="row in tableData" :key="row.id" class="p-4">
              <div class="flex items-start justify-between gap-3">
                <p class="m-0 font-medium">{{ row.answerText }}</p>
                <span class="shrink-0 text-xs text-muted-foreground">{{ row.enabled === 1 ? '启用' : '禁用' }}</span>
              </div>
              <p v-if="row.matchDescription" class="mb-0 mt-1.5 text-xs leading-5 text-muted-foreground">{{ row.matchDescription }}</p>
              <div class="mt-3 flex flex-wrap items-center gap-1">
                <Button size="sm" variant="outline" :disabled="audioLoadingId === row.id" @click="togglePlay(row.id)">{{ currentAudioId === row.id ? '停止' : '试听' }}</Button>
                <Button size="sm" variant="ghost" @click="handleToggle(row.id, row.enabled === 1 ? 0 : 1)">{{ row.enabled === 1 ? '禁用' : '启用' }}</Button>
                <Button size="sm" variant="ghost" @click="startEdit(row)">编辑</Button>
                <Button size="sm" variant="ghost" class="text-destructive" @click="pendingDeleteId = row.id">删除</Button>
              </div>
            </article>
          </div>
          <TablePagination :page="query.pageNum" :page-size="query.pageSize" :total="total" :page-sizes="[10]" @page-change="handlePageChange" />
        </section>
        <audio v-if="currentAudioUrl" :src="currentAudioUrl" controls autoplay class="mt-4 w-full" />
      </template>

      <template #content-records>
        <section class="overflow-hidden rounded-lg border border-solid border-border bg-card text-card-foreground">
          <div v-if="recordLoading && !recordData.length" class="space-y-2 p-4"><Skeleton v-for="i in 5" :key="i" class="h-10 w-full" /></div>
          <Empty v-else-if="!recordData.length" title="暂无提问记录" class="py-12" />
          <template v-else>
            <div class="hidden overflow-x-auto md:block">
              <table class="w-full min-w-[740px] border-collapse text-left text-sm">
                <thead class="text-xs text-muted-foreground"><tr class="border-b border-solid border-border"><th class="w-16 px-4 py-2.5 font-medium">ID</th><th class="px-3 py-2.5 font-medium">问题</th><th class="px-3 py-2.5 font-medium">命中回答</th><th class="w-24 px-3 py-2.5 font-medium">用户</th><th class="w-40 px-4 py-2.5 font-medium">时间</th></tr></thead>
                <tbody>
                  <tr v-for="row in recordData" :key="row.id" class="border-b border-solid border-border last:border-0">
                    <td class="px-4 py-3 tabular-nums text-muted-foreground">{{ row.id }}</td>
                    <td class="max-w-80 px-3 py-3">{{ row.questionText }}</td>
                    <td class="max-w-64 px-3 py-3 text-sm">{{ row.answerText || '—' }}</td>
                    <td class="px-3 py-3"><Badge variant="secondary">{{ row.userId || '游客' }}</Badge></td>
                    <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="divide-y divide-solid divide-border md:hidden">
              <article v-for="row in recordData" :key="row.id" class="p-4">
                <p class="m-0 text-sm font-medium">{{ row.questionText }}</p>
                <p class="mb-0 mt-1.5 text-sm text-muted-foreground">{{ row.answerText || '未命中预设' }}</p>
                <p class="mb-0 mt-2 text-xs text-muted-foreground">{{ row.userId || '游客' }} · {{ formatTime(row.createTime) }}</p>
              </article>
            </div>
          </template>
          <TablePagination :page="recordPage.pageNum" :page-size="recordPage.pageSize" :total="recordTotal" :page-sizes="[10]" @page-change="handleRecordPageChange" />
        </section>
      </template>
    </Tabs>

    <Dialog v-model:open="editShow" :title="editing?.id ? '编辑预设' : '新增预设'" :description="editing?.id ? '更新回答文本、匹配描述或音频。' : '添加一条海螺可选择的回答。'" class="max-w-xl">
      <form v-if="editing" class="grid gap-4" @submit.prevent="handleSave">
        <label class="grid gap-1.5 text-sm font-medium">回答文本<Input v-model="editing.answerText" maxlength="200" placeholder="如：确实如此" aria-label="回答文本" /></label>
        <label class="grid gap-1.5 text-sm font-medium">匹配描述<Textarea v-model="editing.matchDescription" maxlength="500" rows="3" placeholder="辅助 AI 语义匹配，如：适合肯定类问题" aria-label="匹配描述" /></label>
        <div class="grid gap-2">
          <span class="text-sm font-medium">音频</span>
          <div class="flex flex-wrap items-center gap-3">
            <label class="ui-focus inline-flex h-9 cursor-pointer items-center rounded-md border border-solid border-input bg-card px-4 text-sm font-medium">
              {{ editing.fileId ? '重新上传' : '上传音频' }}
              <input type="file" accept="audio/*" class="sr-only" @change="customUpload" />
            </label>
            <audio v-if="editing.fileId" :src="`/file/${editing.fileId}`" controls class="h-9 max-w-full" />
          </div>
        </div>
        <p v-if="editError" class="m-0 text-sm text-destructive" role="alert">{{ editError }}</p>
        <footer class="mt-2 flex justify-end gap-2">
          <Button type="button" variant="ghost" @click="editShow = false">取消</Button>
          <Button type="submit" :disabled="editSaving">{{ editSaving ? '保存中…' : '保存' }}</Button>
        </footer>
      </form>
    </Dialog>

    <Dialog :open="pendingDeleteId !== null" title="删除这条预设？" description="删除后，海螺将不再使用这条回答，此操作无法撤销。"
      @update:open="(open: boolean | undefined) => { if (!open) pendingDeleteId = null }">
      <footer class="flex justify-end gap-2">
        <Button variant="ghost" @click="pendingDeleteId = null">取消</Button>
        <Button variant="destructive" @click="confirmDelete">删除</Button>
      </footer>
    </Dialog>

    <p v-if="notice" class="fixed inset-x-0 bottom-6 z-50 mx-auto w-fit rounded-md bg-foreground px-4 py-2 text-sm text-background shadow-ui" role="status">{{ notice }}</p>
  </div>
</template>

<style scoped>
@media (prefers-reduced-motion: reduce) {
  .conch-ai-toggle span {
    transition: none;
  }
}
</style>
