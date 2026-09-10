<script setup lang="ts">
import { ref, reactive, h, onMounted } from 'vue'
import {
  NButton, NCard, NDataTable, NModal, NForm, NFormItem, NInput, NSelect, NSwitch,
  NSpace, NTag, NDrawer, NDrawerContent, NEmpty, useMessage, NPopconfirm,
} from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import {
  getSchedulerPage, createScheduler, updateScheduler, deleteScheduler, runScheduler, getSchedulerLogs,
} from '@/api/scheduler'
import type { ScheduledTaskVO, ScheduledTaskLogVO } from '@/api/scheduler'
import StateError from '@/components/StateError.vue'

const message = useMessage()
const loading = ref(false)
const loadError = ref(false)
const data = ref<ScheduledTaskVO[]>([])
const total = ref(0)
const page = reactive({ pageNum: 1, pageSize: 10 })

const typeOptions = [
  { label: 'AI 模板', value: 'AI_TEMPLATE' },
  { label: '网页抓取', value: 'FETCH_URL' },
  { label: '简报邮件', value: 'REPORT' },
  { label: '周报自动生成', value: 'WEEKLY_REPORT' },
]
const payloadHints: Record<string, string> = {
  AI_TEMPLATE: '{"templateId":1,"vars":{"date":"2026-09-03"}}',
  FETCH_URL: '{"url":"https://example.com"}',
  REPORT: '{"templateId":2,"email":"me@x.com","subject":"每日简报"}',
  WEEKLY_REPORT: '{}',
}

const showModal = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const form = reactive({
  name: '',
  type: 'AI_TEMPLATE',
  cron: '0 9 * * *',
  payload: '',
  enabled: true,
})

async function load() {
  loading.value = true
  try {
    const res = await getSchedulerPage({ pageNum: page.pageNum, pageSize: page.pageSize })
    data.value = res.records
    total.value = res.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingId.value = null
  Object.assign(form, {
    name: '', type: 'AI_TEMPLATE', cron: '0 9 * * *',
    payload: payloadHints['AI_TEMPLATE'], enabled: true,
  })
  showModal.value = true
}

function openEdit(row: ScheduledTaskVO) {
  editingId.value = row.id
  Object.assign(form, {
    name: row.name, type: row.type, cron: row.cron,
    payload: row.payload ?? '', enabled: row.enabled === 1,
  })
  showModal.value = true
}

async function save() {
  if (!form.name || !form.cron) {
    message.warning('请填写名称与 cron 表达式')
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name, type: form.type, cron: form.cron,
      payload: form.payload, enabled: form.enabled ? 1 : 0,
    }
    if (editingId.value) await updateScheduler(editingId.value, payload)
    else await createScheduler(payload)
    message.success('已保存')
    showModal.value = false
    load()
  } catch {
    // 拦截器已提示
  } finally {
    saving.value = false
  }
}

async function remove(row: ScheduledTaskVO) {
  try {
    await deleteScheduler(row.id)
    message.success('已删除')
    load()
  } catch {
    // 拦截器已提示
  }
}

async function run(row: ScheduledTaskVO) {
  try {
    await runScheduler(row.id)
    message.success('已触发执行，稍后可在日志查看结果')
    // 执行是异步的，延迟刷新列表让 status/lastRun 尽快跟上
    setTimeout(load, 3000)
  } catch {
    // 拦截器已提示
  }
}

function statusTag(status: string) {
  const map: Record<string, { type: 'success' | 'error' | 'info' | 'warning' | 'default'; text: string }> = {
    idle: { type: 'default', text: '空闲' },
    running: { type: 'warning', text: '运行中' },
    success: { type: 'success', text: '成功' },
    failed: { type: 'error', text: '失败' },
  }
  const s = map[status] ?? { type: 'default', text: status }
  return h(NTag, { type: s.type, size: 'small' }, { default: () => s.text })
}

function typeLabel(type: string) {
  return typeOptions.find((o) => o.value === type)?.label ?? type
}

// ===== 日志 =====
const showLogs = ref(false)
const logs = ref<ScheduledTaskLogVO[]>([])
const logTotal = ref(0)
const logPage = reactive({ pageNum: 1, pageSize: 10 })
const logTaskId = ref<number | null>(null)

async function openLogs(row: ScheduledTaskVO) {
  logTaskId.value = row.id
  showLogs.value = true
  await loadLogs()
}

async function loadLogs() {
  if (logTaskId.value == null) return
  const res = await getSchedulerLogs(logTaskId.value, { pageNum: logPage.pageNum, pageSize: logPage.pageSize })
  logs.value = res.records
  logTotal.value = res.total
}

const columns: DataTableColumns<ScheduledTaskVO> = [
  { title: '名称', key: 'name', width: 160 },
  { title: '类型', key: 'type', width: 100, render: (row) => typeLabel(row.type) },
  { title: 'Cron', key: 'cron', width: 120 },
  {
    title: '启用', key: 'enabled', width: 70,
    render: (row) => h(NTag, { type: row.enabled === 1 ? 'success' : 'default', size: 'small' },
      { default: () => (row.enabled === 1 ? '开' : '关') }),
  },
  { title: '下次执行', key: 'nextRun', width: 160, render: (row) => row.nextRun ?? '-' },
  { title: '状态', key: 'status', width: 90, render: (row) => statusTag(row.status) },
  {
    title: '操作', key: 'actions', width: 220, fixed: 'right',
    render: (row) => h(NSpace, { size: 'small' }, {
      default: () => [
        h(NButton, { size: 'small', onClick: () => run(row) }, { default: () => '执行' }),
        h(NButton, { size: 'small', onClick: () => openLogs(row) }, { default: () => '日志' }),
        h(NButton, { size: 'small', onClick: () => openEdit(row) }, { default: () => '编辑' }),
        h(NPopconfirm, { onPositiveClick: () => remove(row) }, {
          default: () => '确认删除？',
          trigger: () => h(NButton, { size: 'small', type: 'error' }, { default: () => '删除' }),
        }),
      ],
    }),
  },
]

const logColumns: DataTableColumns<ScheduledTaskLogVO> = [
  {
    title: '状态', key: 'status', width: 90,
    render: (row) => h(NTag, { type: row.status === 'success' ? 'success' : 'error', size: 'small' },
      { default: () => (row.status === 'success' ? '成功' : '失败') }),
  },
  { title: '耗时(ms)', key: 'durationMs', width: 100 },
  { title: '输出', key: 'output', render: (row) => h('div', { class: 'log-output' }, row.output ?? (row.errorMsg ?? '')) },
  { title: '时间', key: 'createTime', width: 180 },
]

onMounted(load)
</script>

<template>
  <div class="scheduler-page">
    <NCard title="定时任务" :bordered="false">
      <template #header-extra>
        <NButton type="primary" size="small" @click="openCreate">新建任务</NButton>
      </template>
      <StateError v-if="loadError" @retry="load" />
      <NDataTable
        v-else
        :columns="columns"
        :data="data"
        :loading="loading"
        :pagination="{ page: page.pageNum, pageSize: page.pageSize, itemCount: total, showSizePicker: true,
          pageSizes: [10, 20, 50], onUpdatePage: (p: number) => { page.pageNum = p; load() },
          onUpdatePageSize: (s: number) => { page.pageSize = s; page.pageNum = 1; load() } }"
        :scroll-x="900"
        :row-key="(row: ScheduledTaskVO) => row.id"
      />
      <div class="hint">Cron 为 6 字段（秒 分 时 日 月 周）。任务由后台每分钟扫描 next_run 到期任务执行；多实例已用 Redis 锁防重。</div>
    </NCard>

    <NModal v-model:show="showModal" preset="card" :title="editingId ? '编辑任务' : '新建任务'" style="width: min(92vw, 560px)">
      <NForm :model="form" label-placement="left" label-width="90">
        <NFormItem label="名称">
          <NInput v-model:value="form.name" placeholder="任务名称" />
        </NFormItem>
        <NFormItem label="类型">
          <NSelect
            v-model:value="form.type"
            :options="typeOptions"
            :disabled="editingId != null && form.type === 'WEEKLY_REPORT'"
            @update:value="(v: string) => (form.payload = payloadHints[v])"
          />
          <span v-if="editingId != null && form.type === 'WEEKLY_REPORT'" class="type-lock-hint">
            周报任务类型不可更改，仅可调整 cron / 启用 / 参数
          </span>
        </NFormItem>
        <NFormItem label="Cron">
          <NInput v-model:value="form.cron" placeholder="0 9 * * *" />
        </NFormItem>
        <NFormItem label="参数(JSON)">
          <NInput v-model:value="form.payload" type="textarea" :rows="4" placeholder="动作参数" />
        </NFormItem>
        <NFormItem label="启用">
          <NSwitch v-model:value="form.enabled" />
        </NFormItem>
        <NFormItem :label="''">
          <NSpace>
            <NButton type="primary" :loading="saving" @click="save">保存</NButton>
          </NSpace>
        </NFormItem>
      </NForm>
    </NModal>

    <NDrawer v-model:show="showLogs" :width="620" placement="right">
      <NDrawerContent title="执行日志" closable>
        <NDataTable
          v-if="logs.length"
          :columns="logColumns"
          :data="logs"
          :pagination="{ page: logPage.pageNum, pageSize: logPage.pageSize, itemCount: logTotal,
            onUpdatePage: (p: number) => { logPage.pageNum = p; loadLogs() } }"
          :scroll-x="700"
          :row-key="(row: ScheduledTaskLogVO) => row.id"
        />
        <NEmpty v-else description="暂无执行记录" />
      </NDrawerContent>
    </NDrawer>
  </div>
</template>

<style scoped>
.scheduler-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.hint { font-size: var(--fs-xs); color: var(--c-text-3); margin-top: 10px; line-height: 1.7; }
.type-lock-hint { font-size: var(--fs-xs); color: var(--c-text-3); margin-left: 10px; }
.log-output {
  font-size: var(--fs-xs);
  color: var(--c-text-2);
  max-height: 120px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
