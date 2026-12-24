<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import { buttonVariants } from '@/components/ui/button'
import Badge from '@/components/ui/badge/Badge.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Select from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Table from '@/components/ui/table/Table.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import AiGeneratorLayout from '../components/AiGeneratorLayout.vue'
import AiNotice from '../components/AiNotice.vue'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'
import type { NoticeTone } from '../components/aiNotice'
import { createAiVideo, deleteAiVideo, getAiVideoPage } from '@/api/ai'
import { useAiNotifyStore, type AiNotifyMessage } from '@/store/aiNotify'
import type { AiVideoHistory } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import { iconMap } from '@/utils/icons'
import { useAiModelSelect } from '../composables/useAiModelSelect'
import { useTaskFallback } from '@/composables/useTaskFallback'

const aiNotifyStore = useAiNotifyStore()
const isMobile = useIsMobile()
let disposed = false

const notice = ref<{ message: string; tone: NoticeTone } | null>(null)
const deletingId = ref<number | null>(null)
const modelError = ref('')
const promptError = ref('')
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

const { models, modelId, modelOptions, loadModels } = useAiModelSelect('VIDEO')
const selectModelOptions = computed(() =>
  modelOptions.value.map((option) => ({ value: String(option.value), label: option.label })),
)
const selectedModelValue = computed({
  get: () => (modelId.value === null ? undefined : String(modelId.value)),
  set: (value: string | undefined) => {
    modelId.value = value === undefined ? null : Number(value)
    modelError.value = ''
  },
})

const prompt = ref('')
const ratio = ref('16:9')
const duration = ref('5')
const creating = ref(false)
const generating = ref(false)
const pendingVideoId = ref<number | null>(null)
const history = ref<AiVideoHistory[]>([])
const historyLoading = ref(false)
const historyError = ref(false)
const drawerOpen = ref(false)
const drawerRow = ref<AiVideoHistory | null>(null)

const ratioOptions = [
  { value: '16:9', label: '16:9 横版' },
  { value: '9:16', label: '9:16 竖版' },
  { value: '1:1', label: '1:1 方形' },
]

const durationOptions = [
  { value: '3', label: '约 3 秒（81 帧）' },
  { value: '5', label: '约 5 秒（121 帧）' },
  { value: '10', label: '约 10 秒（241 帧）' },
]

const sizeMap: Record<string, { width: number; height: number }> = {
  '16:9': { width: 1152, height: 768 },
  '9:16': { width: 768, height: 1152 },
  '1:1': { width: 768, height: 768 },
}

const durationMap: Record<string, { numFrames: number; frameRate: number }> = {
  '3': { numFrames: 81, frameRate: 24 },
  '5': { numFrames: 121, frameRate: 24 },
  '10': { numFrames: 241, frameRate: 24 },
}

const pagination = usePagedTable(loadHistory)

function validateForm() {
  modelError.value = modelId.value === null ? '请选择视频模型' : ''
  promptError.value = prompt.value.trim() ? '' : '请输入提示词'
  return !modelError.value && !promptError.value
}

function openDrawer(row: AiVideoHistory) {
  drawerRow.value = row
  drawerOpen.value = true
}

async function loadHistory() {
  if (disposed) return
  historyLoading.value = true
  try {
    const res = await getAiVideoPage({ pageNum: pagination.page, pageSize: pagination.pageSize })
    if (disposed) return
    history.value = res.records
    pagination.itemCount = res.total
    historyError.value = false
  } catch {
    if (!disposed) historyError.value = true
  } finally {
    if (!disposed) historyLoading.value = false
  }
}

async function refreshHistory() {
  pagination.page = 1
  await loadHistory()
}

async function handleCreate() {
  if (!validateForm() || modelId.value === null) return
  creating.value = true
  try {
    const sz = sizeMap[ratio.value]
    const du = durationMap[duration.value]
    await createAiVideo({
      modelId: modelId.value,
      prompt: prompt.value.trim(),
      ratio: ratio.value,
      duration: Number(duration.value),
      width: sz.width,
      height: sz.height,
      numFrames: du.numFrames,
      frameRate: du.frameRate,
    })
    if (disposed) return
    generating.value = true
    showNotice('任务已创建，正在生成…', 'success')
    await refreshHistory()
    pendingVideoId.value = history.value[0]?.id ?? null
  } catch {
    // 错误已由拦截器提示
  } finally {
    if (!disposed) creating.value = false
  }
}

async function handleDelete(taskId: number) {
  deletingId.value = taskId
  try {
    await deleteAiVideo(taskId)
    if (disposed) return
    showNotice('删除成功', 'success')
    await loadHistory()
  } catch {
    // 拦截器提示
  } finally {
    deletingId.value = null
  }
}

function confirmDelete(row: AiVideoHistory) {
  askConfirm('删除视频记录', '删除这条视频生成记录？此操作不可恢复。', () => handleDelete(row.id))
}

function onTaskNotify(msg: AiNotifyMessage) {
  if (disposed || msg.type !== 'video') return
  if (!generating.value) return
  if (pendingVideoId.value !== null && msg.taskId !== pendingVideoId.value) return
  generating.value = false
  pendingVideoId.value = null
  refreshHistory().then(() => {
    if (disposed) return
    const row = history.value.find((item) => item.id === msg.taskId)
    if (msg.status === 'completed') {
      showNotice('视频生成完成', 'success')
      if (row) openDrawer(row)
    } else {
      showNotice(row?.errorMsg || '视频生成失败', 'error')
    }
  })
}

function isVideoTaskSettled(): boolean {
  if (pendingVideoId.value === null) return false
  const row = history.value.find((item) => item.id === pendingVideoId.value)
  return !!row && (row.status === 'completed' || row.status === 'failed')
}

async function handleGeneratingSettled(viaFallback: boolean) {
  const rowId = pendingVideoId.value
  pendingVideoId.value = null
  await refreshHistory()
  const row = rowId !== null ? history.value.find((item) => item.id === rowId) : undefined
  if (row?.status === 'completed') {
    showNotice('视频生成完成', 'success')
    openDrawer(row)
  } else if (row?.status === 'failed') {
    showNotice(row.errorMsg || '视频生成失败', 'error')
  } else {
    showNotice(viaFallback ? '生成任务已结束，请在历史中查看结果' : '生成任务已结束')
  }
}

useTaskFallback({
  generating,
  isSettled: isVideoTaskSettled,
  refresh: refreshHistory,
  onSettled: handleGeneratingSettled,
  timeoutMs: 15 * 60 * 1000,
})

let offNotify: (() => void) | null = null

onMounted(() => {
  disposed = false
  loadModels(() => disposed)
  loadHistory()
  offNotify = aiNotifyStore.onTaskNotify(onTaskNotify)
})

onBeforeUnmount(() => {
  disposed = true
  if (offNotify) offNotify()
})
</script>

<template>
  <div class="min-w-0">
    <AiGeneratorLayout
      aside-title="AI 视频生成"
      drawer-title="视频详情"
      v-model:drawer-open="drawerOpen"
    >
      <template #aside>
        <form class="flex flex-col gap-4" @submit.prevent="handleCreate">
          <AiNotice v-if="notice" :message="notice.message" :tone="notice.tone" @dismiss="notice = null" />
          <p v-if="models.length === 0" class="m-0 rounded-md border border-solid border-warning/30 bg-warning/10 px-3 py-2 text-sm leading-5 text-warning">
            暂无可用的视频模型，请联系管理员在 AI创作 → 模型配置 中添加 VIDEO 类型模型。
          </p>

          <label class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">模型</span>
            <Select
              v-model="selectedModelValue"
              :options="selectModelOptions"
              placeholder="选择视频模型"
              :class="models.length === 0 ? 'pointer-events-none opacity-50' : ''"
            />
            <span v-if="modelError" class="text-xs text-destructive" role="alert">{{ modelError }}</span>
          </label>

          <label class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">提示词</span>
            <Textarea
              v-model="prompt"
              rows="4"
              placeholder="描述要生成的视频，如：一只猫在海滩上散步，夕阳金色光线，电影级写实"
              :aria-invalid="!!promptError"
              @update:model-value="promptError = ''"
            />
            <span v-if="promptError" class="text-xs text-destructive" role="alert">{{ promptError }}</span>
          </label>

          <div class="grid grid-cols-2 gap-3">
            <label class="flex flex-col gap-1.5">
              <span class="text-sm font-medium text-foreground">画面比例</span>
              <Select v-model="ratio" :options="ratioOptions" placeholder="选择比例" />
            </label>
            <label class="flex flex-col gap-1.5">
              <span class="text-sm font-medium text-foreground">时长</span>
              <Select v-model="duration" :options="durationOptions" placeholder="选择时长" />
            </label>
          </div>

          <Button type="submit" class="w-full" :disabled="models.length === 0 || creating || generating">
            {{ creating || generating ? '生成中…' : '生成视频' }}
          </Button>
          <p v-if="generating" class="m-0 rounded-md bg-muted px-3 py-2 text-xs leading-5 text-muted-foreground" aria-live="polite">
            异步任务正在后台生成，通常需要 1–5 分钟。完成后计划自动更新，也可以稍后在历史中查看。
          </p>
          <p class="m-0 rounded-md bg-muted px-3 py-2 text-xs leading-5 text-muted-foreground">
            视频生成为异步任务，创建后后台自动生成，通常 1-5 分钟。每日限 3 次。
          </p>
        </form>
      </template>

      <template #history>
        <div v-if="historyError" class="p-4">
          <ErrorState title="历史加载失败" description="暂时无法取得视频历史，请重试。" @retry="loadHistory" />
        </div>
        <div v-else-if="historyLoading && history.length === 0" class="flex flex-col gap-3 p-4" aria-busy="true" aria-label="正在加载历史">
          <Skeleton v-for="row in 5" :key="row" class="h-9 w-full" />
        </div>
        <Empty
          v-else-if="history.length === 0"
          class="m-4"
          title="还没有生成记录"
          description="在左侧输入提示词生成第一个视频吧"
        />
        <template v-else>
          <ul v-if="isMobile" class="m-0 list-none divide-y divide-border p-0">
            <li v-for="row in history" :key="row.id" class="flex flex-col gap-3 p-5">
              <div class="flex items-start justify-between gap-3">
                <span class="text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</span>
                <Badge :variant="row.status === 'completed' ? 'success' : row.status === 'failed' ? 'destructive' : 'secondary'">
                  {{ row.status === 'completed' ? '成功' : row.status === 'failed' ? '失败' : '生成中' }}
                </Badge>
              </div>
              <p class="m-0 line-clamp-2 break-words text-sm leading-6 text-foreground">{{ row.prompt }}</p>
              <span class="text-xs text-muted-foreground">{{ row.ratio ?? '-' }} / {{ row.duration != null ? `${row.duration}s` : '-' }}</span>
              <div class="flex flex-wrap gap-2">
                <Button size="sm" variant="outline" :disabled="!row.url" @click="openDrawer(row)">查看</Button>
                <Button
                  size="sm"
                  variant="ghost"
                  class="text-destructive"
                  :disabled="deletingId === row.id"
                  @click="confirmDelete(row)"
                >
                  {{ deletingId === row.id ? '删除中…' : '删除' }}
                </Button>
              </div>
            </li>
          </ul>

          <Table v-else aria-label="视频生成历史">
            <thead class="bg-secondary/60 text-xs text-muted-foreground">
              <tr>
                <th class="px-4 py-2.5 font-medium">请求时间</th>
                <th class="px-4 py-2.5 font-medium">提示词</th>
                <th class="px-4 py-2.5 font-medium">比例 / 时长</th>
                <th class="px-4 py-2.5 font-medium">结果</th>
                <th class="px-4 py-2.5 font-medium">耗时</th>
                <th class="px-4 py-2.5 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-border">
              <tr v-for="row in history" :key="row.id" class="transition-colors hover:bg-secondary/45">
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                <td class="max-w-md px-4 py-3">
                  <span class="block truncate text-foreground" :title="row.prompt">{{ row.prompt }}</span>
                </td>
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">
                  {{ row.ratio ?? '-' }} / {{ row.duration != null ? `${row.duration}s` : '-' }}
                </td>
                <td class="px-4 py-3">
                  <Badge :variant="row.status === 'completed' ? 'success' : row.status === 'failed' ? 'destructive' : 'secondary'">
                    {{ row.status === 'completed' ? '成功' : row.status === 'failed' ? '失败' : '生成中' }}
                  </Badge>
                </td>
                <td class="whitespace-nowrap px-4 py-3 text-xs tabular-nums text-muted-foreground">
                  {{ row.durationMs != null ? `${(row.durationMs / 1000).toFixed(1)} s` : '-' }}
                </td>
                <td class="whitespace-nowrap px-4 py-3 text-right">
                  <div class="inline-flex items-center gap-1">
                    <Button size="sm" variant="ghost" :disabled="!row.url" @click="openDrawer(row)">查看</Button>
                    <Button
                      size="sm"
                      variant="ghost"
                      class="text-destructive"
                      :disabled="deletingId === row.id"
                      @click="confirmDelete(row)"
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
        <div v-if="drawerRow" class="flex flex-col gap-3">
          <p class="m-0 text-xs text-muted-foreground">
            {{ formatTime(drawerRow.createTime) }} · {{ drawerRow.ratio ?? '-' }} / {{ drawerRow.duration != null ? drawerRow.duration + 's' : '-' }}
          </p>
          <video
            v-if="drawerRow.url"
            :src="drawerRow.url"
            controls
            autoplay
            class="max-h-[560px] w-full rounded-md border border-solid border-border bg-black"
          />
          <Empty v-else-if="drawerRow.status === 'failed'" title="生成失败" :description="drawerRow.errorMsg || undefined" />
          <Empty v-else title="暂无结果" description="该任务还没有可展示的视频" />
          <p class="m-0 whitespace-pre-wrap break-words text-sm leading-6 text-muted-foreground">{{ drawerRow.prompt }}</p>
          <div v-if="drawerRow.url">
            <a
              :href="drawerRow.url"
              target="_blank"
              rel="noopener"
              download
              :class="buttonVariants({ variant: 'outline' })"
            >
              <component :is="iconMap.download" class="size-4" />
              下载视频
            </a>
          </div>
        </div>
      </template>
    </AiGeneratorLayout>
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
