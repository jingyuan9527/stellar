<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Select from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Table from '@/components/ui/table/Table.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import AiGeneratorLayout from '../components/AiGeneratorLayout.vue'
import AiNotice from '../components/AiNotice.vue'
import type { NoticeTone } from '../components/aiNotice'
import ApiSettingsModal from '../components/ApiSettingsModal.vue'
import CopyResultDetail from '../components/CopyResultDetail.vue'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'
import { useCoverStore } from '@/views/tools/cover/store/cover'
import { useApiConfigStore } from '../store/apiConfig'
import { useUIStore } from '../store/ui'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import { useAiModelSelect } from '../composables/useAiModelSelect'
import { buildPrompt, parseCopyResult } from '../lib/llm'
import {
  clearChatRecords,
  deleteChatRecord,
  getAiTemplatePage,
  getChatRecordPage,
  streamAiChat,
} from '@/api/ai'
import { useAuthStore } from '@/store/auth'
import type { AiChatRecord, AiTemplate, CopyResultData } from '@/types/api'

const router = useRouter()
const coverStore = useCoverStore()
const authStore = useAuthStore()
const apiConfigStore = useApiConfigStore()
const uiStore = useUIStore()
const isMobile = useIsMobile()

const notice = ref<{ message: string; tone: NoticeTone } | null>(null)
const topicError = ref('')
const templateError = ref('')
const deletingId = ref<number | null>(null)
const clearDialogOpen = ref(false)
const confirmOpen = ref(false)
const confirmTitle = ref('')
const confirmDescription = ref('')
const confirmAction = ref<(() => Promise<void>) | null>(null)

function askConfirm(title: string, description: string, action: () => Promise<void>) {
  confirmTitle.value = title
  confirmDescription.value = description
  confirmAction.value = action
  confirmOpen.value = true
}

async function executeConfirm() {
  const action = confirmAction.value
  confirmAction.value = null
  if (action) await action()
}

function showNotice(message: string, tone: NoticeTone = 'neutral') {
  notice.value = { message, tone }
}

const templates = ref<AiTemplate[]>([])
const templateId = ref<number | null>(null)
const templateOptions = computed(() =>
  templates.value.map((t) => ({ value: String(t.id), label: t.name })),
)
const templateValue = computed({
  get: () => (templateId.value === null ? undefined : String(templateId.value)),
  set: (value: string | undefined) => {
    templateId.value = value === undefined ? null : Number(value)
    templateError.value = ''
  },
})

const { models: textModels, modelId: selectedModelId, modelOptions, loadModels } = useAiModelSelect('TEXT')
const modelOptionsForSelect = computed(() =>
  modelOptions.value.map((option) => ({ value: String(option.value), label: option.label })),
)
const selectedModelValue = computed({
  get: () => (selectedModelId.value === null ? undefined : String(selectedModelId.value)),
  set: (value: string | undefined) => {
    selectedModelId.value = value === undefined ? null : Number(value)
  },
})

const configured = computed(() =>
  !authStore.isLogin || textModels.value.length > 0 || !!apiConfigStore.state.endpoint,
)

const topic = ref('')
const streaming = ref(false)
const streamPreview = ref('')
const abortRef = ref<AbortController | null>(null)
const history = ref<AiChatRecord[]>([])
const historyLoading = ref(false)
const historyError = ref(false)
const drawerOpen = ref(false)
const drawerRow = ref<AiChatRecord | null>(null)
const drawerDisplay = computed<CopyResultData | null>(() => {
  const row = drawerRow.value
  if (!row?.result) return null
  return parseCopyResult(row.result)
})

function openDrawer(row: AiChatRecord) {
  drawerRow.value = row
  drawerOpen.value = true
}

const pagination = usePagedTable(loadHistory)

function validateForm() {
  topicError.value = topic.value.trim() ? '' : '请输入文案主题'
  templateError.value = templateId.value === null ? '请选择模板' : ''
  return !topicError.value && !templateError.value
}

onBeforeUnmount(() => abortRef.value?.abort())

async function loadTemplates() {
  try {
    const res = await getAiTemplatePage({ pageNum: 1, pageSize: 100 })
    templates.value = res.records
    if (templateId.value === null && res.records.length > 0) {
      templateId.value = res.records[0].id
    }
  } catch {
    // 错误已由拦截器提示
  }
}

async function loadHistory() {
  historyLoading.value = true
  try {
    const res = await getChatRecordPage({ pageNum: pagination.page, pageSize: pagination.pageSize })
    history.value = res.records
    pagination.itemCount = res.total
    historyError.value = false
  } catch {
    historyError.value = true
  } finally {
    historyLoading.value = false
  }
}

async function refreshHistory() {
  pagination.page = 1
  await loadHistory()
}

async function generate() {
  if (!validateForm()) return
  if (!configured.value) {
    showNotice('请先在 AI创作 → 模型配置 中完成配置', 'warning')
    return
  }
  const template = templates.value.find((item) => item.id === templateId.value)
  if (!template) return
  streaming.value = true
  streamPreview.value = ''
  const controller = new AbortController()
  abortRef.value = controller
  try {
    const full = await streamAiChat(
      buildPrompt(template.prompt, topic.value.trim()),
      (value) => { streamPreview.value = value },
      controller.signal,
      selectedModelId.value
        ? { modelId: selectedModelId.value }
        : apiConfigStore.state.endpoint
          ? apiConfigStore.state
          : {},
    )
    const parsed = parseCopyResult(full)
    if (!parsed) showNotice('未能解析为 JSON，已展示原始文本', 'warning')
    await refreshHistory()
    if (history.value[0]) openDrawer(history.value[0])
  } catch (error) {
    if ((error as Error).name !== 'AbortError') {
      showNotice(`请求失败: ${(error as Error).message}`, 'error')
      await refreshHistory()
    }
  } finally {
    streaming.value = false
    streamPreview.value = ''
  }
}

function stop() {
  abortRef.value?.abort()
}

function sendToCover(title: string) {
  drawerOpen.value = false
  // 外部只给一段标题文案：按换行拆成行，每行一个片段，保持原有断行
  const lines = (title.replace(/\r\n?/g, '\n').split('\n')).map((row) => ({
    id: `s-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`,
    segments: [
      {
        id: `s-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 7)}`,
        text: row,
        size: 1,
        color: coverStore.state.titleLines[0]?.segments[0]?.color ?? '#ffffff',
      },
    ],
  }))
  coverStore.update({ titleLines: lines.length ? lines : coverStore.state.titleLines })
  router.push('/tools/cover')
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    showNotice('已复制', 'success')
  } catch {
    showNotice('复制失败', 'error')
  }
}

async function handleDeleteHistory(id: number) {
  deletingId.value = id
  try {
    await deleteChatRecord(id)
    if (drawerRow.value?.id === id) {
      drawerOpen.value = false
      drawerRow.value = null
    }
    await loadHistory()
  } catch {
    // 错误已由拦截器提示
  } finally {
    deletingId.value = null
  }
}

async function handleClearHistory() {
  clearDialogOpen.value = false
  try {
    await clearChatRecords()
    drawerOpen.value = false
    drawerRow.value = null
    await loadHistory()
    showNotice('已清空全部历史', 'success')
  } catch {
    // 错误已由拦截器提示
  }
}

function confirmDeleteHistory(row: AiChatRecord) {
  askConfirm('删除生成记录', '删除这条文案生成记录？', () => handleDeleteHistory(row.id))
}

onMounted(() => {
  loadTemplates()
  if (authStore.isLogin) loadModels()
  loadHistory()
})
</script>

<template>
  <div class="min-w-0">
    <AiGeneratorLayout
      aside-title="AI 文案生成"
      drawer-title="历史详情"
      v-model:drawer-open="drawerOpen"
    >
      <template #aside>
        <form class="flex flex-col gap-4" @submit.prevent="generate">
          <AiNotice v-if="notice" :message="notice.message" :tone="notice.tone" @dismiss="notice = null" />
          <p v-if="!configured" class="m-0 rounded-md border border-solid border-warning/30 bg-warning/10 px-3 py-2 text-sm leading-5 text-warning">
            AI 接口未配置，请前往 AI创作 → 模型配置 完成设置。
          </p>

          <label class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">文案主题</span>
            <Textarea
              v-model="topic"
              rows="3"
              placeholder="输入要创作的主题，如：周末露营穿搭分享"
              :aria-invalid="!!topicError"
              @update:model-value="topicError = ''"
            />
            <span v-if="topicError" class="text-xs text-destructive" role="alert">{{ topicError }}</span>
          </label>

          <label class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">提示词模板</span>
            <Select v-model="templateValue" :options="templateOptions" placeholder="选择模板" />
            <span v-if="templateError" class="text-xs text-destructive" role="alert">{{ templateError }}</span>
          </label>

          <label v-if="authStore.isLogin && modelOptionsForSelect.length > 0" class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">模型</span>
            <Select v-model="selectedModelValue" clearable :options="modelOptionsForSelect" placeholder="留空则用自带 AI 或默认模型" />
          </label>

          <div class="flex flex-wrap gap-2">
            <Button type="submit" class="flex-1" :disabled="streaming || !configured">
              {{ streaming ? '生成中…' : '生成文案' }}
            </Button>
            <Button v-if="streaming" variant="destructive" @click="stop">停止</Button>
            <Button variant="outline" @click="uiStore.openModal('api')">自己的 AI</Button>
          </div>

          <div v-if="streaming && streamPreview" class="rounded-lg border border-solid border-border/90 bg-secondary/45 p-4" aria-live="polite">
            <div class="mb-1.5 text-xs font-medium text-primary">生成中…</div>
            <div class="ui-scrollbar max-h-64 overflow-y-auto whitespace-pre-wrap break-words text-sm leading-6 text-muted-foreground">{{ streamPreview }}</div>
          </div>

          <p v-if="!authStore.isLogin" class="m-0 rounded-md bg-muted px-3 py-2.5 text-xs leading-6 text-muted-foreground">
            游客每日 5 次（受 IP 限流）。历史按 IP 记录，同网络下他人可见。
          </p>
        </form>
      </template>

      <template #history-extra>
        <Button size="sm" variant="outline" :disabled="history.length === 0" @click="clearDialogOpen = true">
          清空历史
        </Button>
      </template>

      <template #history>
        <div v-if="historyError" class="p-4">
          <ErrorState title="历史加载失败" description="暂时无法取得生成历史，请重试。" @retry="loadHistory" />
        </div>
        <div v-else-if="historyLoading && history.length === 0" class="flex flex-col gap-3 p-4" aria-busy="true" aria-label="正在加载历史">
          <Skeleton v-for="row in 5" :key="row" class="h-9 w-full" />
        </div>
        <Empty
          v-else-if="history.length === 0"
          class="m-4"
          title="还没有生成记录"
          description="在左侧输入主题生成第一条文案吧"
        />
        <template v-else>
          <ul v-if="isMobile" class="m-0 list-none divide-y divide-border p-0">
            <li v-for="row in history" :key="row.id" class="flex flex-col gap-3 p-5">
              <div class="flex items-start justify-between gap-3">
                <span class="text-xs text-muted-foreground">{{ formatTime(row.requestTime) }}</span>
                <Badge :variant="row.status === 'failed' ? 'destructive' : 'secondary'">
                  {{ row.status === 'failed' ? '失败' : row.result ? '已完成' : '处理中' }}
                </Badge>
              </div>
              <p class="m-0 line-clamp-2 break-words text-sm leading-6 text-foreground">{{ row.prompt }}</p>
              <div class="flex flex-wrap gap-2">
                <Button size="sm" variant="outline" @click="openDrawer(row)">查看</Button>
                <Button
                  size="sm"
                  variant="ghost"
                  :disabled="deletingId === row.id"
                  @click="confirmDeleteHistory(row)"
                >
                  {{ deletingId === row.id ? '删除中…' : '删除' }}
                </Button>
              </div>
            </li>
          </ul>

          <Table v-else aria-label="文案生成历史">
            <thead class="bg-secondary/60 text-xs text-muted-foreground">
              <tr>
                <th class="px-4 py-2.5 font-medium">请求时间</th>
                <th class="px-4 py-2.5 font-medium">提示词</th>
                <th class="px-4 py-2.5 font-medium">结果</th>
                <th class="px-4 py-2.5 font-medium">耗时</th>
                <th class="px-4 py-2.5 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-border">
              <tr
                v-for="row in history"
                :key="row.id"
                class="cursor-pointer transition-colors hover:bg-secondary/45"
                @click="openDrawer(row)"
              >
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.requestTime) }}</td>
                <td class="max-w-md px-4 py-3">
                  <span class="block truncate text-foreground" :title="row.prompt">{{ row.prompt }}</span>
                </td>
                <td class="max-w-56 px-4 py-3">
                  <Badge v-if="row.status === 'failed'" variant="destructive" :title="row.errorMsg || '生成失败'">失败</Badge>
                  <span v-else class="block truncate text-sm text-muted-foreground" :title="row.result || undefined">
                    {{ row.result ? (row.result.length > 30 ? row.result.slice(0, 30) + '...' : row.result) : '-' }}
                  </span>
                </td>
                <td class="whitespace-nowrap px-4 py-3 text-xs tabular-nums text-muted-foreground">
                  {{ row.durationMs != null ? `${row.durationMs} ms` : '-' }}
                </td>
                <td class="whitespace-nowrap px-4 py-3 text-right" @click.stop>
                  <div class="inline-flex items-center gap-1">
                    <Button size="sm" variant="ghost" @click="openDrawer(row)">查看</Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      class="text-destructive"
                      :disabled="deletingId === row.id"
                      @click="confirmDeleteHistory(row)"
                    >
                      {{ deletingId === row.id ? '删除中…' : '删除' }}
                    </Button>
                  </div>
                </td>
              </tr>
            </tbody>
          </Table>

          <TablePagination
            v-if="!historyError"
            :page="pagination.page"
            :page-size="pagination.pageSize"
            :total="pagination.itemCount"
            :page-sizes="pagination.pageSizes"
            @page-change="pagination.onChange"
            @size-change="pagination.onUpdatePageSize"
          />
        </template>
      </template>

      <template #drawer>
        <CopyResultDetail
          v-if="drawerDisplay"
          :data="drawerDisplay"
          :meta-time="formatTime(drawerRow?.requestTime)"
          @copy="copyText"
          @send-cover="sendToCover"
        />
        <Empty
          v-else-if="drawerRow?.status === 'failed'"
          title="该条生成失败"
          :description="drawerRow?.errorMsg || undefined"
        />
        <Empty v-else title="无结果内容" description="该记录没有可展示的结果" />
      </template>
    </AiGeneratorLayout>

    <ApiSettingsModal />

    <Dialog
      v-model:open="clearDialogOpen"
      title="清空全部历史？"
      description="所有文案生成记录都会被移除，此操作无法撤销。"
    >
      <template #footer>
        <Button variant="ghost" @click="clearDialogOpen = false">取消</Button>
        <Button variant="destructive" @click="handleClearHistory">清空历史</Button>
      </template>
    </Dialog>
    <AiConfirmDialog
      v-model:open="confirmOpen"
      :title="confirmTitle"
      :description="confirmDescription"
      confirm-text="确认"
      destructive
      @confirm="executeConfirm"
    />
  </div>
</template>
