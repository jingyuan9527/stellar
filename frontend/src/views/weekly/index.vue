<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import MarkdownIt from 'markdown-it'
import {
  NButton, NCard, NDrawer, NDrawerContent, NEmpty, NIcon, NInput, NPopconfirm,
  NTag, NTooltip, useMessage,
} from 'naive-ui'
import { TrashOutline, TimeOutline, SendOutline, DocumentTextOutline } from '@vicons/ionicons5'
import SkeletonList from '@/components/SkeletonList.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'
import StateError from '@/components/StateError.vue'
import {
  addWeeklyRecord, deleteWeeklyRecord, generateWeeklyReport, getWeeklyCurrentRecords,
  getWeeklyOverview, getWeeklyReportPage,
} from '@/api/weekly'
import type { WeeklyOverviewVO, WeeklyRecordVO, WeeklyReportVO } from '@/api/weekly'
import { formatTime } from '@/utils/format'
import { sanitizeHtml } from '@/utils/sanitize'
import { useAiNotifyStore } from '@/store/aiNotify'
import { useIsMobile } from '@/composables/useBreakpoint'

const message = useMessage()
const isMobile = useIsMobile()
const aiNotify = useAiNotifyStore()

// 周报正文 Markdown 渲染（html=false 防 XSS，再过 sanitize 双保险）
const markdown = new MarkdownIt({ html: false, linkify: true })
function renderMarkdown(content: string) {
  return sanitizeHtml(markdown.render(content || ''))
}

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
    message.warning('先写点什么吧')
    return
  }
  submitting.value = true
  try {
    await addWeeklyRecord(content)
    recordInput.value = ''
    message.success('已记录')
    await loadAll()
  } finally {
    submitting.value = false
  }
}

async function removeRecord(id: number) {
  await deleteWeeklyRecord(id)
  message.success('已删除')
  await loadAll()
}

const generating = ref(false)
async function generateNow() {
  generating.value = true
  try {
    await generateWeeklyReport()
    message.success('已触发生成，完成后会在页面右上角提醒')
  } finally {
    generating.value = false
  }
}

async function openReport(report: WeeklyReportVO) {
  drawerVisible.value = true
  drawerReport.value = report
}

function statusType(report: WeeklyReportVO) {
  return report.status === 'failed' ? 'error' : 'success'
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
      message.success('本周周报已生成')
    } else {
      message.error('周报生成失败，可在状态卡重试')
    }
    loadReports()
    loadAll()
  })
  await loadAll()
})
onBeforeUnmount(() => {
  offNotify?.()
})

const drawerWidth = computed(() => (isMobile.value ? '100%' : 640))
</script>

<template>
  <div class="weekly-page">
    <div class="weekly-grid">
      <!-- 状态卡 -->
      <NCard class="overview-card area-overview" :bordered="false">
        <div class="overview-row">
          <div class="overview-stat">
            <span class="stat-value">{{ overview?.weekKey ?? '—' }}</span>
            <span class="stat-label">本周</span>
          </div>
          <div class="overview-stat">
            <span class="stat-value">{{ overview?.recordCount ?? 0 }}</span>
            <span class="stat-label">已记条数</span>
          </div>
          <div class="overview-stat">
            <NTooltip :disabled="!overview?.nextGenerateTime">
              <template #trigger>
                <span class="stat-value stat-time">
                  <NIcon :component="TimeOutline" />
                  {{ overview?.nextGenerateTime ? formatTime(overview.nextGenerateTime) : '未排期' }}
                </span>
              </template>
              下次自动生成时间（可在定时任务中心调整）
            </NTooltip>
            <span class="stat-label">自动生成</span>
          </div>
          <div class="overview-action">
            <NPopconfirm @positive-click="generateNow">
              <template #trigger>
                <NButton type="primary" size="small" :loading="generating">立即生成本周周报</NButton>
              </template>
              将汇总本周 {{ overview?.recordCount ?? 0 }} 条速记并覆盖已有本周周报，确认生成？
            </NPopconfirm>
          </div>
        </div>
        <!-- 最近一份周报：overview 已返回，给状态卡一个直达入口 -->
        <div v-if="overview?.latestReport" class="overview-latest" @click="openReport(overview.latestReport)">
          <NIcon :component="DocumentTextOutline" />
          <span class="latest-title">{{ overview.latestReport.title || `周报 ${overview.latestReport.weekKey}` }}</span>
          <span class="latest-meta">
            {{ overview.latestReport.weekKey }} · {{ overview.latestReport.recordCount }} 条速记
          </span>
        </div>
      </NCard>

      <!-- 速记 + 本周时间线 -->
      <NCard class="area-record" :bordered="false" title="本周速记">
        <NInput
          v-model:value="recordInput"
          type="textarea"
          placeholder="今天做了什么？随手记一条（Ctrl + Enter 提交）"
          :autosize="{ minRows: 2, maxRows: 5 }"
          :maxlength="2000"
          show-count
          @keydown.ctrl.enter.prevent="submitRecord"
        />
        <template #footer>
          <div class="record-actions">
            <span class="record-hint">工作日随手记，周五 17:00 自动总结成周报</span>
            <NButton type="primary" size="small" :loading="submitting" @click="submitRecord">
              <template #icon><NIcon :component="SendOutline" /></template>
              记一条
            </NButton>
          </div>
        </template>
      </NCard>

      <NCard class="area-timeline" :bordered="false" title="本周记录时间线">
        <StateError v-if="loadError" @retry="loadAll" />
        <SkeletonList v-else-if="loading" :rows="4" />
        <BrandEmpty
          v-else-if="!currentRecords.length"
          size="small"
          title="本周还没有速记"
          description="在上方输入框随手记一条工作内容"
        />
        <div v-else class="timeline">
          <div v-for="group in groupedRecords" :key="group.date" class="timeline-group">
            <div class="timeline-date">
              {{ group.date.slice(5) }} {{ weekdayLabel(group.date) }}
              <span class="timeline-count">{{ group.items.length }} 条</span>
            </div>
            <div v-for="item in group.items" :key="item.id" class="timeline-item">
              <span class="timeline-time">{{ formatTime(item.createTime) }}</span>
              <span class="timeline-content">{{ item.content }}</span>
              <NPopconfirm @positive-click="removeRecord(item.id)">
                <template #trigger>
                  <NButton quaternary circle size="tiny" class="timeline-delete">
                    <NIcon :component="TrashOutline" />
                  </NButton>
                </template>
                删除这条速记？
              </NPopconfirm>
            </div>
          </div>
        </div>
      </NCard>

      <!-- 历史周报 -->
      <NCard class="area-reports" :bordered="false" title="历史周报">
        <StateError v-if="reportsError" @retry="loadReports" />
        <SkeletonList v-else-if="reportsLoading" :rows="3" />
        <NEmpty v-else-if="!reports.length" description="还没有周报，生成第一份吧" />
        <div v-else class="report-list">
          <div
            v-for="report in reports"
            :key="report.id"
            class="report-item"
            @click="openReport(report)"
          >
            <div class="report-main">
              <span class="report-title">{{ report.title || `周报 ${report.weekKey}` }}</span>
              <span class="report-meta">
                {{ report.weekKey }} · {{ report.recordCount }} 条速记 ·
                {{ formatTime(report.updateTime) }}
              </span>
            </div>
            <div class="report-side">
              <NTag size="small" round :type="statusType(report)">{{ statusText(report) }}</NTag>
              <NTag size="small" round :bordered="false">
                {{ report.generateType === 'AUTO' ? '定时' : '手动' }}
              </NTag>
            </div>
          </div>
        </div>
      </NCard>
    </div>

    <NDrawer v-model:show="drawerVisible" :width="drawerWidth">
      <NDrawerContent
        :title="drawerReport?.title || `周报 ${drawerReport?.weekKey ?? ''}`"
        closable
      >
        <div v-if="drawerReport?.status === 'failed'" class="report-failed">
          <p>生成失败：{{ drawerReport.errorMsg || '未知错误' }}</p>
          <NButton size="small" type="primary" @click="generateNow">重试生成</NButton>
        </div>
        <!-- 周报正文：MarkdownIt(html:false) 渲染 + sanitize 双保险 -->
        <div
          v-else-if="drawerReport?.content"
          class="markdown-body"
          v-html="renderMarkdown(drawerReport.content)"
        />
        <NEmpty v-else description="暂无内容" />
      </NDrawerContent>
    </NDrawer>
  </div>
</template>

<style scoped>
.weekly-page {
  height: calc(var(--content-height) - 32px);
  overflow-y: auto;
}

.weekly-grid {
  display: grid;
  grid-template-columns: minmax(0, 7fr) minmax(0, 5fr);
  grid-template-areas:
    'overview overview'
    'record reports'
    'timeline reports';
  gap: var(--sp-4);
  align-items: start;
}

/* 网格项允许收缩到 0：防止内部不可断内容（时间戳/输入框）把 1fr 轨道撑出视口 */
.weekly-grid > * {
  min-width: 0;
}

.area-overview { grid-area: overview; }
.area-record { grid-area: record; }
.area-timeline { grid-area: timeline; }
.area-reports { grid-area: reports; }

.overview-row {
  display: flex;
  align-items: center;
  gap: var(--sp-6);
  flex-wrap: wrap;
}

.overview-stat {
  display: flex;
  flex-direction: column;
  gap: var(--sp-1);
}

.stat-value {
  font-size: var(--fs-2xl);
  font-weight: 600;
  color: var(--c-text-1);
  display: inline-flex;
  align-items: center;
  gap: var(--sp-1);
}

.stat-time {
  font-size: var(--fs-lg);
}

.stat-label {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}

.overview-action {
  margin-left: auto;
}

.record-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-3);
}

.record-hint {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}

.overview-latest {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: var(--sp-3);
  padding: 8px 12px;
  border-radius: var(--r-md);
  background: var(--c-fill-2);
  cursor: pointer;
  transition: background 0.2s ease;
  min-width: 0;
}

.overview-latest:hover {
  background: var(--c-brand-bg);
}

.latest-title {
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--c-text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  min-width: 0;
}

.latest-meta {
  flex-shrink: 0;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}

.timeline-group {
  margin-bottom: var(--sp-4);
}

.timeline-date {
  font-size: var(--fs-sm);
  font-weight: 600;
  color: var(--c-text-2);
  margin-bottom: var(--sp-2);
}

.timeline-count {
  font-weight: 400;
  color: var(--c-text-3);
  margin-left: var(--sp-2);
  font-size: var(--fs-xs);
}

.timeline-item {
  display: flex;
  align-items: flex-start;
  gap: var(--sp-2);
  padding: var(--sp-2) var(--sp-3);
  border-radius: var(--r-md);
  background: var(--c-fill-2);
  margin-bottom: var(--sp-2);
}

.timeline-time {
  flex-shrink: 0;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  line-height: var(--lh-snug);
}

.timeline-content {
  flex: 1;
  font-size: var(--fs-md);
  color: var(--c-text-1);
  line-height: var(--lh-snug);
  white-space: pre-wrap;
  word-break: break-word;
}

.timeline-delete {
  opacity: 0;
  transition: opacity 0.15s;
}

.timeline-item:hover .timeline-delete {
  opacity: 1;
}

.report-list {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
}

.report-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-3);
  padding: var(--sp-3) var(--sp-4);
  border: 1px solid var(--c-border);
  border-radius: var(--card-radius);
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s;
}

.report-item:hover {
  border-color: var(--c-brand);
  background: var(--c-brand-bg);
}

.report-main {
  display: flex;
  flex-direction: column;
  gap: var(--sp-1);
  min-width: 0;
}

.report-title {
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--c-text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.report-meta {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}

.report-side {
  display: flex;
  gap: var(--sp-2);
  flex-shrink: 0;
}

.report-failed {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  color: var(--c-text-2);
}

/* 移动端单列 */
@media (max-width: 768px) {
  .weekly-page {
    height: calc(var(--content-height) - 24px);
  }

  .weekly-grid {
    grid-template-columns: 1fr;
    grid-template-areas:
      'overview'
      'record'
      'timeline'
      'reports';
  }

  .overview-action {
    margin-left: 0;
  }

  .timeline-delete {
    opacity: 1;
  }
}
</style>
