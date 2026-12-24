<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import Tooltip from '@/components/ui/tooltip/Tooltip.vue'
import {
  addWeeklyRecord, deleteWeeklyRecord, generateWeeklyReport, getWeeklyCurrentRecords,
  getWeeklyOverview, getWeeklyReportPage,
} from '@/api/weekly'
import type { WeeklyOverviewVO, WeeklyRecordVO, WeeklyReportVO } from '@/api/weekly'
import { formatTime } from '@/utils/format'
import { iconMap } from '@/utils/icons'
import { useAiNotifyStore } from '@/store/aiNotify'

const aiNotify = useAiNotifyStore()

// 周报正文 Markdown 渲染：统一走 utils/markdown（sanitize 白名单净化，防外部内容 XSS）
import { renderMarkdown } from '@/utils/markdown'

const loading = ref(false)
const loadError = ref(false)
const submitting = ref(false)
const recordInput = ref('')

const overview = ref<WeeklyOverviewVO | null>(null)
const currentRecords = ref<WeeklyRecordVO[]>([])
const reports = ref<WeeklyReportVO[]>([])
const reportsLoading = ref(false)
const reportsError = ref(false)

const drawerVisible = ref(false)
const drawerReport = ref<WeeklyReportVO | null>(null)
const confirmGenerate = ref(false)
const deleteTarget = ref<WeeklyRecordVO | null>(null)

// 记录按日期分组展示
const groupedRecords = computed(() => {
  const groups = new Map<string, WeeklyRecordVO[]>()
  for (const record of currentRecords.value) {
    const list = groups.get(record.recordDate) ?? []
    list.push(record)
    groups.set(record.recordDate, list)
  }
  return [...groups.entries()].map(([date, items]) => ({ date, items }))
})

function weekdayLabel(dateStr: string) {
  const days = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
  return days[new Date(`${dateStr}T00:00:00`).getDay()]
}

async function loadAll() {
  loadError.value = false
  loading.value = true
  try {
    const [ov, records] = await Promise.all([getWeeklyOverview(), getWeeklyCurrentRecords()])
    overview.value = ov
    currentRecords.value = records
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
  await loadReports()
}

async function loadReports() {
  reportsLoading.value = true
  reportsError.value = false
  try {
    const page = await getWeeklyReportPage({ pageNum: 1, pageSize: 20 })
    reports.value = page.records
  } catch {
    reportsError.value = true
  } finally {
    reportsLoading.value = false
  }
}

async function submitRecord() {
  const content = recordInput.value.trim()
  if (!content) {
    window.$message?.warning('先写点什么吧')
    return
  }
  submitting.value = true
  try {
    await addWeeklyRecord(content)
    recordInput.value = ''
    window.$message?.success('已记录')
    await loadAll()
  } finally {
    submitting.value = false
  }
}

async function removeRecord(id: number) {
  await deleteWeeklyRecord(id)
  window.$message?.success('已删除')
  deleteTarget.value = null
  await loadAll()
}

const generating = ref(false)
async function generateNow() {
  generating.value = true
  try {
    await generateWeeklyReport()
    window.$message?.success('已触发生成，完成后会在页面右上角提醒')
    confirmGenerate.value = false
  } finally {
    generating.value = false
  }
}

async function openReport(report: WeeklyReportVO) {
  drawerVisible.value = true
  drawerReport.value = report
}

function statusVariant(report: WeeklyReportVO) {
  return report.status === 'failed' ? 'destructive' as const : 'success' as const
}

function statusText(report: WeeklyReportVO) {
  return report.status === 'failed' ? '生成失败' : '已生成'
}

// SSE：周报生成完成后自动刷新
let offNotify: (() => void) | null = null
// 连接由 BasicLayout 全局负责（connect 幂等），本页只订阅 weekly 事件
onMounted(async () => {
  offNotify = aiNotify.onTaskNotify((msg) => {
    if (msg.type !== 'weekly') return
    if (msg.status === 'completed') {
      window.$message?.success('本周周报已生成')
    } else {
      window.$message?.error('周报生成失败，可在状态卡重试')
    }
    loadReports()
    loadAll()
  })
  await loadAll()
})
onBeforeUnmount(() => {
  offNotify?.()
})

</script>

<template>
  <main class="flex min-w-0 flex-col gap-5 pb-6">
    <header class="pt-2">
      <p class="m-0 text-xs font-medium uppercase tracking-[0.16em] text-primary/70">A week, in passing</p>
      <h1 class="m-0 mt-2 text-3xl font-semibold tracking-[-0.04em] text-foreground">把这一周，慢慢留下来。</h1>
      <p class="mb-0 mt-2 text-sm leading-7 text-muted-foreground">平时随手记，周五自动汇成一份可以回看的周报。</p>
    </header>

    <Card class="border-primary/15 bg-accent/35 p-4 shadow-none sm:p-5">
      <div class="flex flex-col gap-4 lg:flex-row lg:items-center">
        <dl class="m-0 grid flex-1 grid-cols-2 gap-4 sm:grid-cols-3">
          <div>
            <dt class="text-xs text-muted-foreground">本周</dt>
            <dd class="m-0 mt-1 text-xl font-semibold text-foreground">{{ overview?.weekKey ?? '—' }}</dd>
          </div>
          <div>
            <dt class="text-xs text-muted-foreground">已记条数</dt>
            <dd class="m-0 mt-1 text-xl font-semibold text-foreground">{{ overview?.recordCount ?? 0 }}</dd>
          </div>
          <div class="col-span-2 sm:col-span-1">
            <dt class="text-xs text-muted-foreground">自动生成</dt>
            <dd class="m-0 mt-1 text-base font-medium text-foreground">
              <Tooltip v-if="overview?.nextGenerateTime" :content="'下次自动生成时间（可在定时任务中心调整）'">
                <span class="inline-flex items-center gap-1.5">
                  <component :is="iconMap.timer" class="size-4 text-muted-foreground" />
                  {{ formatTime(overview.nextGenerateTime) }}
                </span>
              </Tooltip>
              <span v-else>未排期</span>
            </dd>
          </div>
        </dl>
        <Button :disabled="generating" @click="confirmGenerate = true">立即生成本周周报</Button>
      </div>

      <button
        v-if="overview?.latestReport"
        type="button"
        class="ui-focus mt-4 flex w-full min-w-0 items-center gap-2 rounded-md border border-solid border-border bg-muted/40 px-3 py-2 text-left transition-colors duration-ui hover:bg-muted"
        @click="openReport(overview.latestReport)"
      >
        <component :is="iconMap.log" class="size-4 shrink-0 text-muted-foreground" />
        <span class="min-w-0 flex-1 truncate text-sm font-medium text-foreground">
          {{ overview.latestReport.title || `周报 ${overview.latestReport.weekKey}` }}
        </span>
        <span class="hidden text-xs text-muted-foreground sm:inline">
          {{ overview.latestReport.weekKey }} · {{ overview.latestReport.recordCount }} 条速记
        </span>
      </button>
    </Card>

    <div class="grid min-w-0 gap-4 lg:grid-cols-[minmax(0,7fr)_minmax(0,5fr)] lg:items-start">
      <div class="flex min-w-0 flex-col gap-4">
        <Card class="p-4 shadow-none sm:p-5">
          <h2 class="m-0 text-base font-semibold text-foreground">本周速记</h2>
          <Textarea
            v-model="recordInput"
            class="mt-3 min-h-24 resize-y"
            maxlength="2000"
            placeholder="今天做了什么？随手记一条（Ctrl + Enter 提交）"
            aria-label="本周速记内容"
            @keydown.ctrl.enter.prevent="submitRecord"
            @keydown.meta.enter.prevent="submitRecord"
          />
          <div class="mt-3 flex flex-wrap items-center justify-between gap-3">
            <span class="text-xs text-muted-foreground">工作日随手记，周五 17:00 自动总结成周报</span>
            <div class="flex items-center gap-3">
              <span class="text-xs tabular-nums text-muted-foreground">{{ recordInput.length }}/2000</span>
              <Button :disabled="submitting" @click="submitRecord">
                <component :is="iconMap.add" class="size-4" />
                {{ submitting ? '记录中…' : '记一条' }}
              </Button>
            </div>
          </div>
        </Card>

        <Card class="min-w-0 p-4 shadow-none sm:p-5">
          <h2 class="m-0 text-base font-semibold text-foreground">本周记录时间线</h2>
          <ErrorState v-if="loadError" class="mt-4" @retry="loadAll" />
          <div v-else-if="loading" class="mt-4 space-y-2" aria-label="正在加载">
            <Skeleton v-for="index in 4" :key="index" class="h-12" />
          </div>
          <Empty
            v-else-if="!currentRecords.length"
            class="mt-4"
            title="本周还没有速记"
            description="在上方输入框随手记一条工作内容"
          />
          <div v-else class="mt-4 space-y-5">
            <section v-for="group in groupedRecords" :key="group.date">
              <h3 class="m-0 mb-2 text-sm font-semibold text-foreground">
                {{ group.date.slice(5) }} {{ weekdayLabel(group.date) }}
                <span class="ml-1 font-normal text-muted-foreground">{{ group.items.length }} 条</span>
              </h3>
              <ul class="m-0 list-none space-y-2 p-0">
                <li
                  v-for="item in group.items"
                  :key="item.id"
                  class="flex min-w-0 items-start gap-3 rounded-md border border-solid border-border px-3 py-2"
                >
                  <time class="shrink-0 pt-0.5 text-xs text-muted-foreground">{{ formatTime(item.createTime) }}</time>
                  <span class="min-w-0 flex-1 whitespace-pre-wrap break-words text-sm leading-6 text-foreground">
                    {{ item.content }}
                  </span>
                  <button
                    type="button"
                    class="ui-focus inline-flex shrink-0 rounded-sm p-1 text-muted-foreground hover:bg-muted hover:text-destructive"
                    :aria-label="'删除速记：' + item.content"
                    @click="deleteTarget = item"
                  >
                    <component :is="iconMap.trash" class="size-3.5" />
                  </button>
                </li>
              </ul>
            </section>
          </div>
        </Card>
      </div>

      <Card class="min-w-0 p-4 shadow-none sm:p-5 lg:sticky lg:top-4">
        <h2 class="m-0 text-base font-semibold text-foreground">历史周报</h2>
        <ErrorState v-if="reportsError" class="mt-4" @retry="loadReports" />
        <div v-else-if="reportsLoading" class="mt-4 space-y-2" aria-label="正在加载">
          <Skeleton v-for="index in 3" :key="index" class="h-16" />
        </div>
        <Empty v-else-if="!reports.length" class="mt-4" title="还没有周报" description="生成第一份吧" />
        <ul v-else class="m-0 mt-3 list-none divide-y divide-border p-0">
          <li v-for="report in reports" :key="report.id">
            <button
              type="button"
              class="ui-focus flex w-full min-w-0 flex-col gap-2 rounded-md px-2 py-3 text-left transition-colors duration-ui hover:bg-muted/60 sm:flex-row sm:items-center"
              @click="openReport(report)"
            >
              <span class="min-w-0 flex-1">
                <span class="block truncate text-sm font-medium text-foreground">
                  {{ report.title || `周报 ${report.weekKey}` }}
                </span>
                <span class="mt-1 block text-xs text-muted-foreground">
                  {{ report.weekKey }} · {{ report.recordCount }} 条速记 · {{ formatTime(report.updateTime) }}
                </span>
              </span>
              <span class="flex shrink-0 gap-1.5">
                <Badge :variant="statusVariant(report)">{{ statusText(report) }}</Badge>
                <Badge variant="secondary">{{ report.generateType === 'AUTO' ? '定时' : '手动' }}</Badge>
              </span>
            </button>
          </li>
        </ul>
      </Card>
    </div>

    <Dialog
      v-model:open="confirmGenerate"
      title="立即生成本周周报？"
      :description="`将汇总本周 ${overview?.recordCount ?? 0} 条速记并覆盖已有本周周报。`"
    >
      <template #footer>
        <Button variant="ghost" @click="confirmGenerate = false">取消</Button>
        <Button :disabled="generating" @click="generateNow">
          {{ generating ? '生成中…' : '确认生成' }}
        </Button>
      </template>
    </Dialog>

    <Dialog
      :open="deleteTarget !== null"
      title="删除这条速记？"
      description="删除后无法恢复。"
      @update:open="(open) => { if (!open) deleteTarget = null }"
    >
      <p v-if="deleteTarget" class="m-0 whitespace-pre-wrap break-words text-sm leading-6 text-muted-foreground">
        {{ deleteTarget.content }}
      </p>
      <template #footer>
        <Button variant="ghost" @click="deleteTarget = null">取消</Button>
        <Button
          variant="destructive"
          @click="deleteTarget && removeRecord(deleteTarget.id)"
        >
          删除
        </Button>
      </template>
    </Dialog>

    <Drawer
      v-model:open="drawerVisible"
      :title="drawerReport?.title || `周报 ${drawerReport?.weekKey ?? ''}`"
      class="w-[min(40rem,calc(100%-1rem))]"
    >
      <div v-if="drawerReport?.status === 'failed'" class="flex flex-col items-start gap-3">
        <p class="m-0 text-sm text-muted-foreground">
          生成失败：{{ drawerReport.errorMsg || '未知错误' }}
        </p>
        <Button size="sm" :disabled="generating" @click="generateNow">重试生成</Button>
      </div>
      <div
        v-else-if="drawerReport?.content"
        class="weekly-markdown text-sm leading-7 text-foreground"
        v-html="renderMarkdown(drawerReport.content)"
      />
      <Empty v-else title="暂无内容" />
    </Drawer>
  </main>
</template>

<style scoped>
.weekly-markdown :deep(p),
.weekly-markdown :deep(ul),
.weekly-markdown :deep(ol),
.weekly-markdown :deep(blockquote),
.weekly-markdown :deep(pre) {
  margin: 0 0 1rem;
}

.weekly-markdown :deep(h1),
.weekly-markdown :deep(h2),
.weekly-markdown :deep(h3) {
  margin: 1.25rem 0 0.75rem;
  color: rgb(var(--ui-foreground));
  font-weight: 600;
  line-height: 1.4;
}

.weekly-markdown :deep(a) {
  color: rgb(var(--ui-primary));
  text-decoration: underline;
}

.weekly-markdown :deep(code) {
  border-radius: 0.25rem;
  background: rgb(var(--ui-muted));
  padding: 0.1rem 0.3rem;
  font-size: 0.875em;
}

.weekly-markdown :deep(pre) {
  overflow-x: auto;
  border-radius: 0.5rem;
  background: rgb(var(--ui-muted));
  padding: 0.75rem;
}

.weekly-markdown :deep(pre code) {
  background: transparent;
  padding: 0;
}

.weekly-markdown :deep(img) {
  max-width: 100%;
}
</style>
