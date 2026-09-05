<script setup lang="ts">
import { h, computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import {
  NSpace, NInput, NSelect, NButton, NEmpty, NAlert, NDataTable, NTag, NPopconfirm, NForm, NFormItem,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules } from 'naive-ui'
import AiGeneratorLayout from '../components/AiGeneratorLayout.vue'
import { createAiVideo, deleteAiVideo, getAiVideoPage, getAiModelsByType } from '@/api/ai'
import { useAiNotifyStore, type AiNotifyMessage } from '@/store/aiNotify'
import type { AiModel, AiVideoHistory } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useTaskFallback } from '@/composables/useTaskFallback'

const message = useMessage()
const aiNotifyStore = useAiNotifyStore()
const isMobile = useIsMobile()
let disposed = false

const models = ref<AiModel[]>([])
const modelId = ref<number | null>(null)
const prompt = ref('')
const ratio = ref('16:9')
const duration = ref('5')
const creating = ref(false)
const generating = ref(false)

// 生成参数校验：字段级错误反馈替代 message.warning 手搓
const genFormRef = ref<FormInst | null>(null)
const genRules: FormRules = {
  modelId: [{ required: true, type: 'number', message: '请选择视频模型', trigger: ['blur', 'change'] }],
  prompt: [{ required: true, whitespace: true, message: '请输入提示词', trigger: ['blur', 'input'] }],
}

// 本次生成任务的历史行 id（SSE 断线兜底轮询用，成功/失败后复位）
const pendingVideoId = ref<number | null>(null)

// 历史
const history = ref<AiVideoHistory[]>([])
const historyLoading = ref(false)
const historyError = ref(false)

// 历史详情抽屉：点历史「查看」/生成完成自动弹
const drawerOpen = ref(false)
const drawerRow = ref<AiVideoHistory | null>(null)

function openDrawer(row: AiVideoHistory) {
  drawerRow.value = row
  drawerOpen.value = true
}

const modelOptions = computed(() =>
  models.value.map((m) => ({
    value: m.id,
    label: m.providerName ? `${m.model} (${m.providerName})` : m.model,
  })),
)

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

// 比例 → 宽高
const sizeMap: Record<string, { width: number; height: number }> = {
  '16:9': { width: 1152, height: 768 },
  '9:16': { width: 768, height: 1152 },
  '1:1': { width: 768, height: 768 },
}

// 时长 → 帧数/帧率
const durationMap: Record<string, { numFrames: number; frameRate: number }> = {
  '3': { numFrames: 81, frameRate: 24 },
  '5': { numFrames: 121, frameRate: 24 },
  '10': { numFrames: 241, frameRate: 24 },
}



const allColumns: DataTableColumns<AiVideoHistory> = [
  { title: '请求时间', key: 'createTime', width: 170, render: (row) => formatTime(row.createTime) },
  { title: '提示词', key: 'prompt', ellipsis: { tooltip: true } },
  {
    title: '比例/时长', key: 'ratio', width: 130,
    render: (row) => `${row.ratio ?? '-'} / ${row.duration != null ? row.duration + 's' : '-'}`,
  },
  {
    title: '结果', key: 'status', width: 90,
    render: (row) => {
      if (row.status === 'completed') return h(NTag, { type: 'success', size: 'small' }, { default: () => '成功' })
      if (row.status === 'failed') return h(NTag, { type: 'error', size: 'small' }, { default: () => '失败' })
      return h(NTag, { size: 'small' }, { default: () => '生成中' })
    },
  },
  {
    title: '耗时', key: 'durationMs', width: 110,
    render: (row) => (row.durationMs != null ? `${(row.durationMs / 1000).toFixed(1)} s` : '-'),
  },
  {
    title: '操作', key: 'actions', width: 140, fixed: 'right',
    render: (row) => h(NSpace, { size: 'small' }, {
      default: () => [
        h(NButton, { size: 'small', disabled: !row.url, onClick: () => openDrawer(row) }, { default: () => '查看' }),
        h(NPopconfirm, { onPositiveClick: () => handleDelete(row.id) }, {
          trigger: () => h(NButton, { size: 'small', type: 'error' }, { default: () => '删除' }),
          default: () => '确定删除该记录？',
        }),
      ],
    }),
  },
]

const columns = computed<DataTableColumns<AiVideoHistory>>(() =>
  isMobile.value
    ? allColumns.filter((c) => {
        const key = (c as { key?: string }).key
        return key !== 'durationMs'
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
    const result = await getAiModelsByType('VIDEO')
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
    const res = await getAiVideoPage({ pageNum: pagination.page, pageSize: pagination.pageSize })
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
    message.success('任务已创建，正在生成...')
    await refreshHistory()
    // 新任务必在历史第一页第一条（创建时间倒序），快照其行 id 供兜底轮询匹配
    pendingVideoId.value = history.value[0]?.id ?? null
  } catch {
    // 错误已由拦截器提示
  } finally {
    if (!disposed) creating.value = false
  }
}

async function handleDelete(taskId: number) {
  try {
    await deleteAiVideo(taskId)
    if (disposed) return
    message.success('删除成功')
    await loadHistory()
  } catch {
    // 拦截器提示
  }
}

function onTaskNotify(msg: AiNotifyMessage) {
  if (disposed || msg.type !== 'video') return
  // 仅响应本页发起的进行中任务：忽略他人/其他标签页任务的完成通知；
  // SSE 的 taskId 即历史行 id（本地 ai_task 主键），据此精确定位，避免并发提交时错开 history[0]
  if (!generating.value) return
  if (pendingVideoId.value !== null && msg.taskId !== pendingVideoId.value) return
  generating.value = false
  pendingVideoId.value = null
  refreshHistory().then(() => {
    if (disposed) return
    const row = history.value.find((h) => h.id === msg.taskId)
    if (msg.status === 'completed') {
      message.success('视频生成完成')
      if (row) openDrawer(row)
    } else {
      message.error(row?.errorMsg || '视频生成失败')
    }
  })
}

// SSE 断线/通知丢失兜底：轮询先 refreshHistory 拉服务端最新历史，再按 id 判本次任务是否结束
function isVideoTaskSettled(): boolean {
  if (pendingVideoId.value === null) return false
  const row = history.value.find((h) => h.id === pendingVideoId.value)
  return !!row && (row.status === 'completed' || row.status === 'failed')
}

async function handleGeneratingSettled(viaFallback: boolean) {
  const rowId = pendingVideoId.value
  pendingVideoId.value = null
  await refreshHistory()
  const row = rowId !== null ? history.value.find((h) => h.id === rowId) : undefined
  if (row?.status === 'completed') {
    message.success('视频生成完成')
    openDrawer(row)
  } else if (row?.status === 'failed') {
    message.error(row.errorMsg || '视频生成失败')
  } else {
    message.info(viaFallback ? '生成任务已结束，请在历史中查看结果' : '生成任务已结束')
  }
}

// 生成中：SSE 断线时低频轮询兜底（轮询前 refreshHistory 刷新状态），超时 15 分钟强制复位（SSE 正常时不干预）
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
  <div class="video-page">
    <AiGeneratorLayout
      aside-title="AI 视频生成"
      drawer-title="视频详情"
      v-model:drawer-open="drawerOpen"
    >
      <template #aside>
        <NForm ref="genFormRef" :model="{ modelId: modelId, prompt: prompt }" :rules="genRules">
          <NSpace vertical :size="16">
            <NAlert v-if="models.length === 0" type="warning" :bordered="false">
              暂无可用的视频模型，请联系管理员在 AI创作 → 模型配置 中添加 VIDEO 类型模型。
            </NAlert>

            <NFormItem path="modelId" :show-label="false">
              <div class="field-wrap">
                <div class="field-label">模型</div>
                <NSelect
                  v-model:value="modelId"
                  :options="modelOptions"
                  placeholder="选择视频模型"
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
                  placeholder="描述要生成的视频，如：一只猫在海滩上散步，夕阳金色光线，电影级写实"
                />
              </div>
            </NFormItem>

            <NSpace>
              <div class="size-field">
                <div class="field-label">画面比例</div>
                <NSelect v-model:value="ratio" :options="ratioOptions" class="size-select" />
              </div>
              <div class="size-field">
                <div class="field-label">时长</div>
                <NSelect v-model:value="duration" :options="durationOptions" class="size-select" />
              </div>
            </NSpace>

            <NSpace>
              <NButton
                type="primary"
                :loading="creating || generating"
                :disabled="models.length === 0 || generating"
                @click="handleCreate"
              >
                生成视频
              </NButton>
            </NSpace>

            <NAlert type="info" :bordered="false">
              视频生成为异步任务，创建后后台自动生成，通常 1-5 分钟。每日限 3 次。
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
          :scroll-x="700"
          remote
          striped
          size="small"
        >
          <template #empty>
            <BrandEmpty size="small" title="还没有生成记录" description="在左侧输入提示词生成第一个视频吧" />
          </template>
        </NDataTable>
      </template>

      <template #drawer>
        <div v-if="drawerRow" class="drawer-body">
          <div class="result-meta">
            {{ formatTime(drawerRow.createTime) }} · {{ drawerRow.ratio ?? '-' }} / {{ drawerRow.duration != null ? drawerRow.duration + 's' : '-' }}
          </div>
          <video v-if="drawerRow.url" :src="drawerRow.url" controls autoplay class="drawer-video" />
          <NEmpty v-else-if="drawerRow.status === 'failed'" :description="drawerRow.errorMsg || '生成失败'" />
          <NEmpty v-else description="该任务暂无结果" />
          <div class="drawer-prompt">{{ drawerRow.prompt }}</div>
          <NButton v-if="drawerRow.url" tag="a" :href="drawerRow.url" target="_blank" download>
            下载视频
          </NButton>
        </div>
      </template>
    </AiGeneratorLayout>
  </div>
</template>

<style scoped>
.video-page {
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

.drawer-video {
  width: 100%;
  max-height: 560px;
  border-radius: var(--r-lg);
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
  .size-field {
    width: 100%;
  }
}
</style>
