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
import Table from '@/components/ui/table/Table.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import {
  createScheduler,
  deleteScheduler,
  getSchedulerLogs,
  getSchedulerPage,
  runScheduler,
  updateScheduler,
} from '@/api/scheduler'
import type { ScheduledTaskLogVO, ScheduledTaskVO } from '@/api/scheduler'

const loading = ref(false)
const loadError = ref(false)
const data = ref<ScheduledTaskVO[]>([])
const total = ref(0)
const page = reactive({ pageNum: 1, pageSize: 10 })
const notice = ref<{ text: string; tone: 'neutral' | 'error' } | null>(null)
let noticeTimer: number | null = null
let refreshTimer: number | null = null

function showNotice(text: string, tone: 'neutral' | 'error' = 'neutral') {
  notice.value = { text, tone }
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = null
    noticeTimer = null
  }, 2800)
}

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

function onPageChange(nextPage: number) {
  page.pageNum = nextPage
  void load()
}

function onSizeChange(size: number) {
  page.pageSize = size
  page.pageNum = 1
  void load()
}

const showModal = ref(false)
const editingId = ref<number | null>(null)
const saving = ref(false)
const formError = ref('')
const form = reactive({ name: '', type: 'AI_TEMPLATE', cron: '0 9 * * *', payload: '', enabled: true })
const weeklyTypeLocked = ref(false)

const typeValue = computed({
  get: () => form.type,
  set: (value: string | undefined) => {
    if (!value) return
    form.type = value
    form.payload = payloadHints[value] ?? ''
  },
})

function openCreate() {
  editingId.value = null
  weeklyTypeLocked.value = false
  formError.value = ''
  Object.assign(form, {
    name: '',
    type: 'AI_TEMPLATE',
    cron: '0 9 * * *',
    payload: payloadHints.AI_TEMPLATE,
    enabled: true,
  })
  showModal.value = true
}

function openEdit(row: ScheduledTaskVO) {
  editingId.value = row.id
  weeklyTypeLocked.value = row.type === 'WEEKLY_REPORT'
  formError.value = ''
  Object.assign(form, {
    name: row.name,
    type: row.type,
    cron: row.cron,
    payload: row.payload ?? '',
    enabled: row.enabled === 1,
  })
  showModal.value = true
}

async function save() {
  formError.value = ''
  if (!form.name.trim() || !form.cron.trim()) {
    formError.value = '请填写名称与 cron 表达式'
    return
  }
  saving.value = true
  try {
    const payload = {
      name: form.name,
      type: form.type,
      cron: form.cron,
      payload: form.payload,
      enabled: form.enabled ? 1 : 0,
    }
    if (editingId.value) await updateScheduler(editingId.value, payload)
    else await createScheduler(payload)
    showNotice('已保存')
    showModal.value = false
    await load()
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    saving.value = false
  }
}

const deleteTarget = ref<ScheduledTaskVO | null>(null)
const deleting = ref(false)

async function remove() {
  if (!deleteTarget.value) return
  deleting.value = true
  try {
    await deleteScheduler(deleteTarget.value.id)
    showNotice('已删除')
    deleteTarget.value = null
    await load()
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    deleting.value = false
  }
}

async function run(row: ScheduledTaskVO) {
  try {
    await runScheduler(row.id)
    showNotice('已触发执行，稍后可在日志查看结果')
    // 执行是异步的，延迟刷新列表让 status/lastRun 尽快跟上。
    if (refreshTimer !== null) window.clearTimeout(refreshTimer)
    refreshTimer = window.setTimeout(() => void load(), 3000)
  } catch {
    // 请求拦截器负责展示错误。
  }
}

const statusMap: Record<string, { variant: 'secondary' | 'warning' | 'success' | 'destructive'; text: string }> = {
  idle: { variant: 'secondary', text: '空闲' },
  running: { variant: 'warning', text: '运行中' },
  success: { variant: 'success', text: '成功' },
  failed: { variant: 'destructive', text: '失败' },
}

function typeLabel(type: string) {
  return typeOptions.find((option) => option.value === type)?.label ?? type
}

const showLogs = ref(false)
const logs = ref<ScheduledTaskLogVO[]>([])
const logTotal = ref(0)
const logPage = reactive({ pageNum: 1, pageSize: 10 })
const logTaskId = ref<number | null>(null)
const logLoading = ref(false)
const logError = ref(false)

async function openLogs(row: ScheduledTaskVO) {
  logTaskId.value = row.id
  logPage.pageNum = 1
  showLogs.value = true
  await loadLogs()
}

async function loadLogs() {
  if (logTaskId.value == null) return
  logLoading.value = true
  logError.value = false
  try {
    const res = await getSchedulerLogs(logTaskId.value, { pageNum: logPage.pageNum, pageSize: logPage.pageSize })
    logs.value = res.records
    logTotal.value = res.total
  } catch {
    logError.value = true
  } finally {
    logLoading.value = false
  }
}

function onLogPageChange(nextPage: number) {
  logPage.pageNum = nextPage
  void loadLogs()
}

function onLogSizeChange(size: number) {
  logPage.pageSize = size
  logPage.pageNum = 1
  void loadLogs()
}

onMounted(load)
onBeforeUnmount(() => {
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  if (refreshTimer !== null) window.clearTimeout(refreshTimer)
})
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="m-0 text-2xl font-semibold text-foreground">定时任务</h1>
        <p class="mb-0 mt-1 text-sm text-muted-foreground">管理任务计划、执行状态与运行日志。</p>
      </div>
      <Button @click="openCreate">新建任务</Button>
    </header>

    <div v-if="notice" role="status" class="rounded-md border border-solid px-3 py-2 text-sm" :class="notice.tone === 'error' ? 'border-destructive/30 bg-destructive/10 text-destructive' : 'border-border bg-muted text-foreground'">
      {{ notice.text }}
    </div>

    <ErrorState v-if="loadError" @retry="load" />
    <div v-else class="overflow-hidden rounded-lg border border-solid border-border bg-card shadow-ui">
      <div v-if="loading" class="space-y-2 p-4" aria-label="正在加载定时任务">
        <Skeleton v-for="index in 5" :key="index" class="h-10 w-full" />
      </div>
      <Empty v-else-if="!data.length" title="暂无定时任务" description="创建任务后可按计划自动执行" />
      <template v-else>
        <div class="hidden overflow-x-auto md:block">
          <Table>
            <thead>
              <tr class="border-b border-solid border-border text-xs text-muted-foreground">
                <th class="px-4 py-3 font-medium">名称</th>
                <th class="px-4 py-3 font-medium">类型</th>
                <th class="px-4 py-3 font-medium">Cron</th>
                <th class="px-4 py-3 font-medium">启用</th>
                <th class="px-4 py-3 font-medium">下次执行</th>
                <th class="px-4 py-3 font-medium">状态</th>
                <th class="px-4 py-3 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in data" :key="row.id" class="border-b border-solid border-border last:border-0">
                <td class="px-4 py-3 font-medium text-foreground">{{ row.name }}</td>
                <td class="px-4 py-3 text-muted-foreground">{{ typeLabel(row.type) }}</td>
                <td class="px-4 py-3 font-mono text-xs text-foreground">{{ row.cron }}</td>
                <td class="px-4 py-3"><Badge :variant="row.enabled === 1 ? 'success' : 'secondary'">{{ row.enabled === 1 ? '开' : '关' }}</Badge></td>
                <td class="whitespace-nowrap px-4 py-3 text-muted-foreground">{{ row.nextRun ?? '-' }}</td>
                <td class="px-4 py-3"><Badge :variant="statusMap[row.status]?.variant ?? 'secondary'">{{ statusMap[row.status]?.text ?? row.status }}</Badge></td>
                <td class="px-4 py-3">
                  <div class="flex justify-end gap-1">
                    <Button variant="ghost" size="sm" @click="run(row)">执行</Button>
                    <Button variant="ghost" size="sm" @click="openLogs(row)">日志</Button>
                    <Button variant="ghost" size="sm" @click="openEdit(row)">编辑</Button>
                    <Button variant="ghost" size="sm" class="text-destructive hover:text-destructive" @click="deleteTarget = row">删除</Button>
                  </div>
                </td>
              </tr>
            </tbody>
          </Table>
        </div>

        <ul class="m-0 list-none divide-y divide-border p-0 md:hidden">
          <li v-for="row in data" :key="row.id" class="flex flex-col gap-3 p-4">
            <div class="flex items-start justify-between gap-3">
              <div class="min-w-0">
                <p class="m-0 font-medium text-foreground">{{ row.name }}</p>
                <p class="mb-0 mt-1 text-xs text-muted-foreground">{{ typeLabel(row.type) }} · {{ row.cron }}</p>
              </div>
              <Badge :variant="statusMap[row.status]?.variant ?? 'secondary'">{{ statusMap[row.status]?.text ?? row.status }}</Badge>
            </div>
            <div class="flex flex-wrap gap-1">
              <Button variant="outline" size="sm" @click="run(row)">执行</Button>
              <Button variant="outline" size="sm" @click="openLogs(row)">日志</Button>
              <Button variant="outline" size="sm" @click="openEdit(row)">编辑</Button>
              <Button variant="outline" size="sm" class="text-destructive" @click="deleteTarget = row">删除</Button>
            </div>
          </li>
        </ul>
        <TablePagination :page="page.pageNum" :page-size="page.pageSize" :total="total" @page-change="onPageChange" @size-change="onSizeChange" />
      </template>
    </div>
    <p class="m-0 text-xs leading-6 text-muted-foreground">
      Cron 为 6 字段（秒 分 时 日 月 周）。任务由后台每分钟扫描 next_run 到期任务执行；多实例已用 Redis 锁防重。
    </p>

    <Dialog v-model:open="showModal" :title="editingId ? '编辑任务' : '新建任务'" description="配置任务名称、触发类型和 Cron 计划。">
      <form class="grid gap-5" novalidate @submit.prevent="save">
        <label class="grid gap-1.5 text-sm font-medium">
          名称
          <Input v-model="form.name" placeholder="任务名称" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          类型
          <Select v-model="typeValue" :options="typeOptions" :disabled="weeklyTypeLocked" placeholder="选择任务类型" />
          <span v-if="weeklyTypeLocked" class="text-xs font-normal text-muted-foreground">周报任务类型不可更改，仅可调整 cron、启用状态或参数。</span>
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          Cron
          <Input v-model="form.cron" placeholder="0 9 * * *" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          参数（JSON）
          <Textarea v-model="form.payload" class="min-h-28 font-mono text-xs" placeholder="动作参数" />
        </label>
        <label class="flex items-center gap-2 text-sm font-medium">
          <input v-model="form.enabled" type="checkbox" class="size-4 accent-primary" />
          启用任务
        </label>
        <p v-if="formError" role="alert" class="m-0 text-sm text-destructive">{{ formError }}</p>
        <div class="flex justify-end gap-2 pt-1">
          <Button variant="outline" :disabled="saving" @click="showModal = false">取消</Button>
          <Button type="submit" :disabled="saving">{{ saving ? '保存中...' : '保存' }}</Button>
        </div>
      </form>
    </Dialog>

    <Dialog :open="Boolean(deleteTarget)" title="删除定时任务" :description="deleteTarget ? `确认删除「${deleteTarget.name}」？` : ''" @update:open="(value) => { if (!value && !deleting) deleteTarget = null }">
      <template #footer>
        <Button variant="outline" :disabled="deleting" @click="deleteTarget = null">取消</Button>
        <Button variant="destructive" :disabled="deleting" @click="remove">{{ deleting ? '删除中...' : '删除' }}</Button>
      </template>
    </Dialog>

    <Drawer v-model:open="showLogs" title="执行日志" class="w-[min(38rem,calc(100%-1rem))]">
      <ErrorState v-if="logError" @retry="loadLogs" />
      <div v-else-if="logLoading" class="space-y-2">
        <Skeleton v-for="index in 5" :key="index" class="h-12 w-full" />
      </div>
      <Empty v-else-if="!logs.length" title="暂无执行记录" description="任务执行后将在此显示结果。" />
      <template v-else>
        <div class="space-y-3">
          <article v-for="row in logs" :key="row.id" class="rounded-md border border-solid border-border p-3">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <Badge :variant="row.status === 'success' ? 'success' : 'destructive'">{{ row.status === 'success' ? '成功' : '失败' }}</Badge>
              <span class="text-xs text-muted-foreground">{{ row.durationMs }} ms · {{ row.createTime }}</span>
            </div>
            <pre class="mb-0 mt-3 max-h-32 overflow-auto whitespace-pre-wrap break-all text-xs leading-5 text-muted-foreground">{{ row.output ?? row.errorMsg ?? '' }}</pre>
          </article>
        </div>
        <TablePagination :page="logPage.pageNum" :page-size="logPage.pageSize" :total="logTotal" @page-change="onLogPageChange" @size-change="onLogSizeChange" />
      </template>
    </Drawer>
  </div>
</template>
