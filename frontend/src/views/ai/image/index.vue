<script setup lang="ts">
import { h, computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  NSpace, NInput, NSelect, NButton, NEmpty, NAlert, NDataTable, NTag, NPopconfirm, NForm, NFormItem,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules } from 'naive-ui'
import AiGeneratorLayout from '../components/AiGeneratorLayout.vue'
import { createAiImage, deleteAiImage, getAiImagePage, getAiImageTask, getAiModelsByType } from '@/api/ai'
import { useAuthStore } from '@/store/auth'
import { useAiNotifyStore, type AiNotifyMessage } from '@/store/aiNotify'
import type { AiModel, AiImageTask } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useTaskFallback } from '@/composables/useTaskFallback'

const message = useMessage()
const authStore = useAuthStore()
const aiNotifyStore = useAiNotifyStore()
const isMobile = useIsMobile()
let disposed = false

const models = ref<AiModel[]>([])
const modelId = ref<number | null>(null)
const prompt = ref('')
const size = ref('1K')
const ratio = ref('1:1')
const creating = ref(false)
const generating = ref(false)

// 生成参数校验：字段级错误反馈替代 message.warning 手搓
const genFormRef = ref<FormInst | null>(null)
const genRules: FormRules = {
  modelId: [{ required: true, type: 'number', message: '请选择图片模型', trigger: ['blur', 'change'] }],
  prompt: [{ required: true, whitespace: true, message: '请输入提示词', trigger: ['blur', 'input'] }],
}

// 本次生成任务的 taskId（SSE 断线兜底轮询用，成功/失败后复位）
const pendingTaskId = ref<number | null>(null)

// 历史
const history = ref<AiImageTask[]>([])
const historyLoading = ref(false)
const historyError = ref(false)

// 历史详情抽屉：点历史「查看」/生成完成自动弹
const drawerOpen = ref(false)
const drawerRow = ref<AiImageTask | null>(null)

function openDrawer(row: AiImageTask) {
  drawerRow.value = row
  drawerOpen.value = true
}

const modelOptions = computed(() =>
  models.value.map((m) => ({
    value: m.id,
    label: m.providerName ? `${m.model} (${m.providerName})` : m.model,
  })),
)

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



const allColumns: DataTableColumns<AiImageTask> = [
  { title: '请求时间', key: 'createTime', width: 170, render: (row) => formatTime(row.createTime) },
  { title: '提示词', key: 'prompt', ellipsis: { tooltip: true } },
  {
    title: '尺寸/比例', key: 'size', width: 130,
    render: (row) => `${row.size ?? '-'} / ${row.ratio ?? '-'}`,
  },
  {
    title: '结果', key: 'result', width: 90,
    render: (row) => {
      if (row.status === 'completed' && row.url) {
        return h('img', { src: row.url, style: 'width:60px;height:60px;object-fit:contain;border-radius:4px' })
      }
      if (row.status === 'failed') {
        return h(NTag, { type: 'error', size: 'small' }, { default: () => '失败' })
      }
      if (row.status === 'generating') {
        return h(NTag, { size: 'small' }, { default: () => '生成中' })
      }
      return h(NTag, { size: 'small' }, { default: () => row.status })
    },
  },
  { title: '返回时间', key: 'updateTime', width: 170, render: (row) => formatTime(row.updateTime) },
  {
    title: '耗时', key: 'durationMs', width: 90,
    render: (row) => (row.durationMs != null ? `${row.durationMs} ms` : '-'),
  },
  {
    title: '操作', key: 'actions', width: 140, fixed: 'right',
    render: (row) => h(NSpace, { size: 'small' }, {
      default: () => [
        h(NButton, { size: 'small', onClick: () => openDrawer(row) }, { default: () => '查看' }),
        h(NPopconfirm, { onPositiveClick: () => handleDelete(row.taskId) }, {
          trigger: () => h(NButton, { size: 'small', type: 'error' }, { default: () => '删除' }),
          default: () => '确定删除该记录？',
        }),
      ],
    }),
  },
]

const columns = computed<DataTableColumns<AiImageTask>>(() =>
  isMobile.value
    ? allColumns.filter((c) => {
        const key = (c as { key?: string }).key
        return key !== 'updateTime' && key !== 'durationMs'
      })
    : allColumns,
)

const pagination = reactive({
  page: 1,
  pageSize: 10,
  itemCount: 0,
  showSizePicker: true,
  pageSizes: [10, 20, 50],
  onChange: (page: number) => {
    pagination.page = page
    loadHistory()
  },
  onUpdatePageSize: (size: number) => {
    pagination.pageSize = size
    pagination.page = 1
    loadHistory()
  },
})

async function loadModels() {
  try {
    const result = await getAiModelsByType('IMAGE')
    if (disposed) return
    models.value = result
    if (modelId.value === null && models.value.length > 0) {
      const def = models.value.find((m) => m.isDefault === 1)
      modelId.value = def?.id ?? models.value[0].id
    }
  } catch {
    // 错误已由拦截器提示
  }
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
    // 页面级错误占位 + 重试，替代静默失败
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
  try {
    await genFormRef.value?.validate()
  } catch {
    return
  }
  if (!modelId.value) return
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
    message.success('任务已创建，正在生成...')
    await refreshHistory()
  } catch {
    // 错误已由拦截器提示
  } finally {
    if (!disposed) creating.value = false
  }
}

async function handleDelete(taskId: number) {
  try {
    await deleteAiImage(taskId)
    if (disposed) return
    message.success('删除成功')
    await loadHistory()
  } catch {
    // 拦截器提示
  }
}

function onTaskNotify(msg: AiNotifyMessage) {
  if (disposed || msg.type !== 'image') return
  generating.value = false
  pendingTaskId.value = null
  if (msg.status === 'completed') {
    message.success('图片生成完成')
    refreshHistory().then(() => {
      if (!disposed && history.value[0]) openDrawer(history.value[0])
    })
  } else {
    message.error('图片生成失败')
    refreshHistory()
  }
}

// SSE 断线/通知丢失兜底：轮询直查单任务接口（每次拉服务端最新状态，避免读陈旧历史）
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
  const row = taskId !== null ? history.value.find((h) => h.taskId === taskId) : undefined
  if (row?.status === 'completed') {
    message.success('图片生成完成')
    openDrawer(row)
  } else if (row?.status === 'failed') {
    message.error(row.errorMsg || '图片生成失败')
  } else {
    message.info(viaFallback ? '生成任务已结束，请在历史中查看结果' : '生成任务已结束')
  }
}

// 生成中：SSE 断线时低频轮询兜底，超时 5 分钟强制复位（SSE 正常时不干预）
useTaskFallback({
  generating,
  isSettled: isImageTaskSettled,
  onSettled: handleGeneratingSettled,
  timeoutMs: 5 * 60 * 1000,
})

let offNotify: (() => void) | null = null

onMounted(() => {
  disposed = false
  loadModels()
  loadHistory()
  offNotify = aiNotifyStore.onTaskNotify(onTaskNotify)
})

onBeforeUnmount(() => {
  disposed = true
  if (offNotify) offNotify()
})
</script>

<template>
  <div class="image-page">
    <AiGeneratorLayout
      aside-title="AI 图片生成"
      drawer-title="图片详情"
      v-model:drawer-open="drawerOpen"
    >
      <template #aside>
        <NForm ref="genFormRef" :model="{ modelId: modelId, prompt: prompt }" :rules="genRules">
          <NSpace vertical :size="16">
            <NAlert v-if="models.length === 0" type="warning" :bordered="false">
              暂无可用的图片模型，请联系管理员在 AI创作 → AI管理 → AI 配置 中添加 IMAGE 类型模型。
            </NAlert>

            <NFormItem path="modelId" :show-label="false">
              <div class="field-wrap">
                <div class="field-label">模型</div>
                <NSelect
                  v-model:value="modelId"
                  :options="modelOptions"
                  placeholder="选择图片模型"
                  :disabled="models.length === 0"
                />
              </div>
            </NFormItem>

            <NFormItem path="prompt" :show-label="false">
              <div class="field-wrap">
                <div class="field-label">提示词</div>
                <NInput
                  v-model:value="prompt"
                  type="textarea"
                  :autosize="{ minRows: 3, maxRows: 6 }"
                  placeholder="描述要生成的图片，如：一只在月球上弹吉他的猫，赛博朋克风格"
                />
              </div>
            </NFormItem>

            <div>
              <div class="field-label">尺寸档位 / 宽高比</div>
              <NSpace>
              <NSelect v-model:value="size" :options="sizeOptions" class="size-select" />
              <NSelect v-model:value="ratio" :options="ratioOptions" class="size-select" />
              </NSpace>
            </div>

            <NSpace>
              <NButton
                type="primary"
                :loading="creating || generating"
                :disabled="models.length === 0 || generating"
                @click="handleCreate"
              >
                生成图片
              </NButton>
            </NSpace>

            <NAlert v-if="!authStore.isLogin" type="info" :bordered="false">
              游客每日 2 次（受 IP 限流）。历史按 IP 记录，同网络下他人可见。
            </NAlert>
          </NSpace>
        </NForm>
      </template>

      <template #history>
        <StateError v-if="historyError" @retry="loadHistory" />
        <NDataTable
          v-else
          :columns="columns"
          :data="history"
          :loading="historyLoading"
          :pagination="pagination"
          :scroll-x="1000"
          remote
          striped
          size="small"
        >
          <template #empty>
            <BrandEmpty size="small" title="还没有生成记录" description="在左侧输入提示词生成第一张图片吧" />
          </template>
        </NDataTable>
      </template>

      <template #drawer>
        <div v-if="drawerRow" class="drawer-body">
          <div class="result-meta">
            {{ formatTime(drawerRow.createTime) }} · {{ drawerRow.size ?? '-' }} / {{ drawerRow.ratio ?? '-' }}
          </div>
          <img v-if="drawerRow.url" :src="drawerRow.url" alt="历史图片" class="drawer-img" />
          <NEmpty v-else-if="drawerRow.status === 'failed'" :description="drawerRow.errorMsg || '生成失败'" />
          <NEmpty v-else description="该任务暂无结果" />
          <div class="drawer-prompt">{{ drawerRow.prompt }}</div>
          <NButton v-if="drawerRow.url" tag="a" :href="drawerRow.url" target="_blank" download>
            下载图片
          </NButton>
        </div>
      </template>
    </AiGeneratorLayout>
  </div>
</template>

<style scoped>
.image-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.field-wrap {
  width: 100%;
}

.field-label {
  font-size: var(--fs-sm);
  font-weight: 500;
  margin-bottom: 6px;
  opacity: 0.8;
}

.result-meta {
  font-size: var(--fs-xs);
  opacity: 0.6;
}

.drawer-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.drawer-img {
  max-width: 100%;
  max-height: 70vh;
  object-fit: contain;
  border-radius: var(--r-lg);
  display: block;
  margin: 0 auto;
}

.drawer-prompt {
  font-size: var(--fs-sm);
  opacity: 0.8;
  line-height: 1.6;
  word-break: break-word;
}

.size-select {
  width: 160px;
}

@media (max-width: 768px) {
  .size-select {
    width: 100%;
  }
}
</style>
