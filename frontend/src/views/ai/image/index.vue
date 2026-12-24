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
import { createAiImage, deleteAiImage, getAiImagePage, getAiImageTask } from '@/api/ai'
import { useAuthStore } from '@/store/auth'
import { useAiNotifyStore, type AiNotifyMessage } from '@/store/aiNotify'
import type { AiImageTask } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import { iconMap } from '@/utils/icons'
import { useAiModelSelect } from '../composables/useAiModelSelect'
import { useTaskFallback } from '@/composables/useTaskFallback'

const authStore = useAuthStore()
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

const { models, modelId, modelOptions, loadModels } = useAiModelSelect('IMAGE')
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
const size = ref('1K')
const ratio = ref('1:1')
const creating = ref(false)
const generating = ref(false)
const pendingTaskId = ref<number | null>(null)
const history = ref<AiImageTask[]>([])
const historyLoading = ref(false)
const historyError = ref(false)
const drawerOpen = ref(false)
const drawerRow = ref<AiImageTask | null>(null)

const sizeOptions = [
  { value: '1K', label: '1K（约 1024）' },
  { value: '2K', label: '2K（约 2048）' },
  { value: '3K', label: '3K（约 3072）' },
  { value: '4K', label: '4K（约 4096）' },
]

const ratioOptions = [
  { value: '1:1', label: '1:1 方形' },
  { value: '16:9', label: '16:9 横图' },
  { value: '9:16', label: '9:16 竖图' },
  { value: '4:3', label: '4:3 横图' },
  { value: '3:4', label: '3:4 竖图' },
  { value: '2:3', label: '2:3 竖图' },
  { value: '3:2', label: '3:2 横图' },
  { value: '21:9', label: '21:9 超宽' },
]

const pagination = usePagedTable(loadHistory)

function validateForm() {
  modelError.value = modelId.value === null ? '请选择图片模型' : ''
  promptError.value = prompt.value.trim() ? '' : '请输入提示词'
  return !modelError.value && !promptError.value
}

function openDrawer(row: AiImageTask) {
  drawerRow.value = row
  drawerOpen.value = true
}

async function loadHistory() {
  if (disposed) return
  historyLoading.value = true
  try {
    const res = await getAiImagePage({ pageNum: pagination.page, pageSize: pagination.pageSize })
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
    const taskId = await createAiImage({
      modelId: modelId.value,
      prompt: prompt.value.trim(),
      size: size.value,
      ratio: ratio.value,
    })
    if (disposed) return
    pendingTaskId.value = taskId
    generating.value = true
    showNotice('任务已创建，正在生成…', 'success')
    await refreshHistory()
  } catch {
    // 错误已由拦截器提示
  } finally {
    if (!disposed) creating.value = false
  }
}

async function handleDelete(taskId: number) {
  deletingId.value = taskId
  try {
    await deleteAiImage(taskId)
    if (disposed) return
    showNotice('删除成功', 'success')
    await loadHistory()
  } catch {
    // 拦截器提示
  } finally {
    deletingId.value = null
  }
}

function confirmDelete(row: AiImageTask) {
  askConfirm('删除图片记录', '删除这条图片生成记录？此操作不可恢复。', () => handleDelete(row.taskId))
}

function onTaskNotify(msg: AiNotifyMessage) {
  if (disposed || msg.type !== 'image') return
  if (!generating.value) return
  if (pendingTaskId.value !== null && msg.taskId !== pendingTaskId.value) return
  generating.value = false
  pendingTaskId.value = null
  refreshHistory().then(() => {
    if (disposed) return
    const row = history.value.find((item) => item.taskId === msg.taskId)
    if (msg.status === 'completed') {
      showNotice('图片生成完成', 'success')
      if (row) openDrawer(row)
    } else {
      showNotice(row?.errorMsg || '图片生成失败', 'error')
    }
  })
}

async function isImageTaskSettled(): Promise<boolean> {
  if (pendingTaskId.value === null) return false
  try {
    const task = await getAiImageTask(pendingTaskId.value)
    return task.status === 'completed' || task.status === 'failed'
  } catch {
    return false
  }
}

async function handleGeneratingSettled(viaFallback: boolean) {
  const taskId = pendingTaskId.value
  pendingTaskId.value = null
  await refreshHistory()
  const row = taskId !== null ? history.value.find((item) => item.taskId === taskId) : undefined
  if (row?.status === 'completed') {
    showNotice('图片生成完成', 'success')
    openDrawer(row)
  } else if (row?.status === 'failed') {
    showNotice(row.errorMsg || '图片生成失败', 'error')
  } else {
    showNotice(viaFallback ? '生成任务已结束，请在历史中查看结果' : '生成任务已结束')
  }
}

useTaskFallback({
  generating,
  isSettled: isImageTaskSettled,
  onSettled: handleGeneratingSettled,
  timeoutMs: 5 * 60 * 1000,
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
      aside-title="AI 图片生成"
      drawer-title="图片详情"
      v-model:drawer-open="drawerOpen"
    >
      <template #aside>
        <form class="flex flex-col gap-4" @submit.prevent="handleCreate">
          <AiNotice v-if="notice" :message="notice.message" :tone="notice.tone" @dismiss="notice = null" />
          <p v-if="models.length === 0" class="m-0 rounded-md border border-solid border-warning/30 bg-warning/10 px-3 py-2 text-sm leading-5 text-warning">
            暂无可用的图片模型，请联系管理员在 AI创作 → 模型配置 中添加 IMAGE 类型模型。
          </p>

          <label class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">模型</span>
            <Select
              v-model="selectedModelValue"
              :options="selectModelOptions"
              placeholder="选择图片模型"
              :class="models.length === 0 ? 'pointer-events-none opacity-50' : ''"
            />
            <span v-if="modelError" class="text-xs text-destructive" role="alert">{{ modelError }}</span>
          </label>

          <label class="flex flex-col gap-1.5">
            <span class="text-sm font-medium text-foreground">提示词</span>
            <Textarea
              v-model="prompt"
              rows="4"
              placeholder="描述要生成的图片，如：一只在月球上弹吉他的猫，赛博朋克风格"
              :aria-invalid="!!promptError"
              @update:model-value="promptError = ''"
            />
            <span v-if="promptError" class="text-xs text-destructive" role="alert">{{ promptError }}</span>
          </label>

          <div class="grid grid-cols-2 gap-3">
            <label class="flex flex-col gap-1.5">
              <span class="text-sm font-medium text-foreground">尺寸</span>
              <Select v-model="size" :options="sizeOptions" placeholder="尺寸档位" />
            </label>
            <label class="flex flex-col gap-1.5">
              <span class="text-sm font-medium text-foreground">比例</span>
              <Select v-model="ratio" :options="ratioOptions" placeholder="宽高比" />
            </label>
          </div>

          <Button type="submit" class="w-full" :disabled="models.length === 0 || creating || generating">
            {{ creating || generating ? '生成中…' : '生成图片' }}
          </Button>
          <p v-if="generating" class="m-0 rounded-md bg-muted px-3 py-2 text-xs leading-5 text-muted-foreground" aria-live="polite">
            任务已提交，生成完成或失败后会显示结果。可离开本页，回来后会在历史中看到状态。
          </p>
          <p v-if="!authStore.isLogin" class="m-0 rounded-md bg-muted px-3 py-2 text-xs leading-5 text-muted-foreground">
            游客每日 2 次（受 IP 限流）。历史按 IP 记录，同网络下他人可见。
          </p>
        </form>
      </template>

      <template #history>
        <div v-if="historyError" class="p-4">
          <ErrorState title="历史加载失败" description="暂时无法取得图片历史，请重试。" @retry="loadHistory" />
        </div>
        <div v-else-if="historyLoading && history.length === 0" class="flex flex-col gap-3 p-4" aria-busy="true" aria-label="正在加载历史">
          <Skeleton v-for="row in 5" :key="row" class="h-9 w-full" />
        </div>
        <Empty
          v-else-if="history.length === 0"
          class="m-4"
          title="还没有生成记录"
          description="在左侧输入提示词生成第一张图片吧"
        />
        <template v-else>
          <ul v-if="isMobile" class="m-0 list-none divide-y divide-border p-0">
            <li v-for="row in history" :key="row.taskId" class="flex gap-4 p-5">
              <div class="flex size-16 flex-shrink-0 items-center justify-center overflow-hidden rounded-md bg-muted">
                <img v-if="row.status === 'completed' && row.url" :src="row.url" alt="" class="size-full object-contain" />
              </div>
              <div class="min-w-0 flex-1">
                <div class="flex items-start justify-between gap-2">
                  <span class="text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</span>
                  <Badge :variant="row.status === 'completed' ? 'success' : row.status === 'failed' ? 'destructive' : 'secondary'">
                    {{ row.status === 'completed' ? '完成' : row.status === 'failed' ? '失败' : '生成中' }}
                  </Badge>
                </div>
                <p class="mb-2 mt-1 line-clamp-2 break-words text-sm leading-5 text-foreground">{{ row.prompt }}</p>
                <div class="flex flex-wrap gap-2">
                  <Button size="sm" variant="outline" @click="openDrawer(row)">查看</Button>
                  <Button
                    size="sm"
                    variant="ghost"
                    class="text-destructive"
                    :disabled="deletingId === row.taskId"
                    @click="confirmDelete(row)"
                  >
                    {{ deletingId === row.taskId ? '删除中…' : '删除' }}
                  </Button>
                </div>
              </div>
            </li>
          </ul>

          <Table v-else aria-label="图片生成历史">
            <thead class="bg-secondary/60 text-xs text-muted-foreground">
              <tr>
                <th class="px-4 py-2.5 font-medium">请求时间</th>
                <th class="px-4 py-2.5 font-medium">提示词</th>
                <th class="px-4 py-2.5 font-medium">尺寸 / 比例</th>
                <th class="px-4 py-2.5 font-medium">结果</th>
                <th class="px-4 py-2.5 font-medium">耗时</th>
                <th class="px-4 py-2.5 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-border">
              <tr
                v-for="row in history"
                :key="row.taskId"
                class="cursor-pointer transition-colors hover:bg-secondary/45"
                @click="openDrawer(row)"
              >
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                <td class="max-w-md px-4 py-3">
                  <span class="block truncate text-foreground" :title="row.prompt">{{ row.prompt }}</span>
                </td>
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ row.size ?? '-' }} / {{ row.ratio ?? '-' }}</td>
                <td class="px-4 py-3">
                  <img
                    v-if="row.status === 'completed' && row.url"
                    :src="row.url"
                    alt=""
                    class="size-14 rounded-md border border-solid border-border object-contain"
                  />
                  <Badge v-else-if="row.status === 'failed'" variant="destructive">失败</Badge>
                  <Badge v-else-if="row.status === 'generating'" variant="secondary">生成中</Badge>
                  <Badge v-else variant="secondary">{{ row.status }}</Badge>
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
                      :disabled="deletingId === row.taskId"
                      @click="confirmDelete(row)"
                    >
                      {{ deletingId === row.taskId ? '删除中…' : '删除' }}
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
            {{ formatTime(drawerRow.createTime) }} · {{ drawerRow.size ?? '-' }} / {{ drawerRow.ratio ?? '-' }}
          </p>
          <img
            v-if="drawerRow.url"
            :src="drawerRow.url"
            alt="生成的图片"
            class="mx-auto block max-h-[70vh] max-w-full rounded-md border border-solid border-border object-contain"
          />
          <Empty v-else-if="drawerRow.status === 'failed'" title="生成失败" :description="drawerRow.errorMsg || undefined" />
          <Empty v-else title="暂无结果" description="该任务还没有可展示的图片" />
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
              下载图片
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
