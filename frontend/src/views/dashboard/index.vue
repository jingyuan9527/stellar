<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { EChartsCoreOption } from 'echarts/core'
import Chart from '@/components/Chart.vue'
import StateError from '@/components/StateError.vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Card from '@/components/ui/card/Card.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import { useAuthStore } from '@/store/auth'
import { useThemeStore } from '@/store/theme'
import { getChartColors } from '@/utils/chartColors'
import { iconMap } from '@/utils/icons'
import { getDashboardStats } from '@/api/dashboard'
import type { DashboardStats, DashboardTaskStat } from '@/types/api'

const authStore = useAuthStore()
const themeStore = useThemeStore()
const stats = ref<DashboardStats | null>(null)
// 首屏整页加载骨架 / 失败占位（消除数据未回空白）
const loading = ref(false)
const loadError = ref(false)

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '凌晨好'
  if (hour < 12) return '上午好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

/** 欢迎区右侧日期（zh-CN 长格式，如 9月4日星期五） */
const todayText = computed(() =>
  new Date().toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', weekday: 'long' }),
)

/** KPI 卡配色：brand/info 两色交替（跟随主题色 + token 信息色） */
const kpiPalette = computed(() => {
  void themeStore.darkMode
  return [themeStore.primaryColor, getChartColors().info]
})

/** 环比涨跌幅：prev 为 0 返回 null（无基准不渲染），返回上升/下降 + 绝对百分比 */
interface KpiDelta {
  up: boolean
  pct: number
}

interface AiKpiCard {
  label: string
  value: number
  icon: string
  color: string
  delta?: KpiDelta | null
}

function deltaPct(curr: number, prev: number): KpiDelta | null {
  if (!prev) return null
  const pct = Math.round(((curr - prev) / prev) * 100)
  return { up: pct >= 0, pct: Math.abs(pct) }
}

const aiKpiCards = computed<AiKpiCard[]>(() => {
  const u = stats.value?.aiUsage
  const cur = {
    tokens: u?.periodTokens ?? 0,
    calls: u?.periodCalls ?? 0,
  }
  const prev = {
    tokens: u?.prevPeriodTokens ?? 0,
    calls: u?.prevPeriodCalls ?? 0,
  }
  return [
    { label: '总 Token 消耗', value: u?.totalTokens ?? 0, icon: 'sparkles', color: kpiPalette.value[0] },
    { label: '近7日 Token', value: cur.tokens, icon: 'pulse', color: kpiPalette.value[0], delta: deltaPct(cur.tokens, prev.tokens) },
    { label: '今日 Token', value: u?.todayTokens ?? 0, icon: 'info', color: kpiPalette.value[1] },
    { label: '总调用次数', value: u?.totalCalls ?? 0, icon: 'grid', color: kpiPalette.value[0] },
    { label: '近7日调用', value: cur.calls, icon: 'bulb', color: kpiPalette.value[1], delta: deltaPct(cur.calls, prev.calls) },
    { label: '今日调用', value: u?.todayCalls ?? 0, icon: 'list', color: kpiPalette.value[1] },
  ]
})

const todayKpiCards = computed(() => [
  { label: '今日文案生成', value: stats.value?.textGen?.today ?? 0, icon: 'log', color: kpiPalette.value[0], sub: todayShare.value },
  { label: '今日图片生成', value: stats.value?.imageTask?.today ?? 0, icon: 'image', color: kpiPalette.value[1], sub: todayShare.value },
  { label: '今日视频生成', value: stats.value?.videoTask?.today ?? 0, icon: 'film', color: kpiPalette.value[0], sub: todayShare.value },
  { label: '今日 TTS 合成', value: stats.value?.tts?.today ?? 0, icon: 'volume', color: kpiPalette.value[1], sub: todayShare.value },
])

/** 今日生成占近 7 日比例（今日调用 / 近 7 日调用总和） */
const todayShare = computed<number | null>(() => {
  const trend = stats.value?.aiUsage?.dailyTrend ?? []
  const total = trend.reduce((s, d) => s + d.calls, 0)
  const today = stats.value?.aiUsage?.todayCalls ?? 0
  if (!total || !today) return null
  return Math.round((today / total) * 100)
})

// ===== 近 7 日趋势（双轴柱状：Token / 调用） =====
const trendOption = computed<EChartsCoreOption>(() => {
  void themeStore.darkMode
  const c = getChartColors()
  const trend = stats.value?.aiUsage?.dailyTrend ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 8, right: 8, top: 32, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      data: trend.map((d) => d.date.slice(5)),
      axisLabel: { color: c.text3 },
      axisLine: { lineStyle: { color: c.border } },
    },
    yAxis: [
      { type: 'value', axisLabel: { color: c.text3 }, splitLine: { lineStyle: { color: c.border } } },
      { type: 'value', axisLabel: { color: c.text3 }, splitLine: { show: false } },
    ],
    series: [
      { name: 'Token', type: 'bar', yAxisIndex: 0, data: trend.map((d) => d.tokens), itemStyle: { color: c.brand }, barMaxWidth: 16 },
      { name: '调用', type: 'bar', yAxisIndex: 1, data: trend.map((d) => d.calls), itemStyle: { color: c.info }, barMaxWidth: 16 },
    ],
  }
})

// ===== 近 7 日趋势解读（后半周 vs 前半周 + 峰值，纯前端推导） =====
const trendInsight = computed<{ total: number; up: boolean; pct: number; peakDate: string; peakCalls: number } | null>(() => {
  const t = stats.value?.aiUsage?.dailyTrend ?? []
  if (t.length < 2) return null
  const mid = Math.ceil(t.length / 2)
  const firstHalf = t.slice(0, mid).reduce((s, d) => s + d.calls, 0)
  const secondHalf = t.slice(mid).reduce((s, d) => s + d.calls, 0)
  const delta = secondHalf - firstHalf
  const pct = firstHalf ? Math.round((Math.abs(delta) / firstHalf) * 100) : 0
  const peak = t.reduce((a, b) => (b.calls > a.calls ? b : a), t[0])
  return {
    total: t.reduce((s, d) => s + d.calls, 0),
    up: delta >= 0,
    pct,
    peakDate: peak.date,
    peakCalls: peak.calls,
  }
})

// ===== 模型类型 / 供应商 =====
const modelTypeLabels: Record<string, string> = {
  TEXT: '文本对话',
  IMAGE: '图片生成',
  AUDIO: '语音合成',
  EMBEDDING: '向量嵌入',
  VIDEO: '视频生成',
}
function typeLabel(t: string): string {
  return modelTypeLabels[t] ?? t
}

const modelTypeOption = computed<EChartsCoreOption>(() => {
  void themeStore.darkMode
  const c = getChartColors()
  const byType = stats.value?.aiUsage?.byType ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 8, right: 8, top: 28, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      data: byType.map((t) => typeLabel(t.modelType)),
      axisLabel: { color: c.text3 },
      axisLine: { lineStyle: { color: c.border } },
    },
    yAxis: { type: 'value', axisLabel: { color: c.text3 }, splitLine: { lineStyle: { color: c.border } } },
    series: [
      { name: 'Token', type: 'bar', data: byType.map((t) => t.tokens), itemStyle: { color: c.brand }, barMaxWidth: 28 },
    ],
  }
})

const providerOption = computed<EChartsCoreOption>(() => {
  void themeStore.darkMode
  const c = getChartColors()
  const byProvider = stats.value?.aiUsage?.byProvider ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 8, right: 8, top: 28, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      data: byProvider.map((p) => p.providerName || '未知'),
      axisLabel: { color: c.text3, interval: 0, rotate: byProvider.length > 4 ? 30 : 0 },
      axisLine: { lineStyle: { color: c.border } },
    },
    yAxis: { type: 'value', axisLabel: { color: c.text3 }, splitLine: { lineStyle: { color: c.border } } },
    series: [
      { name: 'Token', type: 'bar', data: byProvider.map((p) => p.tokens), itemStyle: { color: c.info }, barMaxWidth: 28 },
    ],
  }
})

// ===== AI 生成质量（文案/图片/视频）=====
const taskQualityCards = computed(() => [
  { title: '文案生成', icon: 'log', color: kpiPalette.value[0], stat: stats.value?.textGen, unit: 'ms' as const },
  { title: '图片生成', icon: 'image', color: kpiPalette.value[1], stat: stats.value?.imageTask, unit: 's' as const },
  { title: '视频生成', icon: 'film', color: kpiPalette.value[0], stat: stats.value?.videoTask, unit: 's' as const },
])

// ===== 文件存储 =====
const fileTypeOption = computed<EChartsCoreOption>(() => {
  void themeStore.darkMode
  const c = getChartColors()
  const byType = stats.value?.file?.byType ?? []
  return {
    tooltip: { trigger: 'axis' },
    grid: { left: 8, right: 8, top: 28, bottom: 4, containLabel: true },
    xAxis: {
      type: 'category',
      data: byType.map((t) => fileTypeLabels[t.type] ?? t.type),
      axisLabel: { color: c.text3 },
      axisLine: { lineStyle: { color: c.border } },
    },
    yAxis: { type: 'value', axisLabel: { color: c.text3 }, splitLine: { lineStyle: { color: c.border } } },
    series: [
      { name: '数量', type: 'bar', data: byType.map((t) => t.count), itemStyle: { color: c.brand }, barMaxWidth: 28 },
    ],
  }
})
const fileTypeLabels: Record<string, string> = { image: '图片', audio: '音频', other: '其他' }

// ===== 格式化辅助 =====
function formatNumber(n: number | undefined | null): string {
  return (n ?? 0).toLocaleString('zh-CN')
}

function formatBytes(n: number | undefined | null): string {
  const v = n ?? 0
  if (v < 1024) return v + ' B'
  if (v < 1024 * 1024) return (v / 1024).toFixed(1) + ' KB'
  if (v < 1024 * 1024 * 1024) return (v / 1024 / 1024).toFixed(1) + ' MB'
  return (v / 1024 / 1024 / 1024).toFixed(2) + ' GB'
}

function formatDuration(stat: DashboardTaskStat | null | undefined, unit: 'ms' | 's'): string {
  if (!stat || !stat.avgDuration) return '-'
  if (unit === 'ms') {
    if (stat.avgDuration < 1000) return stat.avgDuration + ' ms'
    const s = stat.avgDuration / 1000
    if (s < 60) return s.toFixed(1) + ' 秒'
    const m = Math.floor(s / 60)
    const sec = Math.round(s % 60)
    return `${m} 分 ${sec} 秒`
  }
  const s = stat.avgDuration
  if (s < 60) return s + ' 秒'
  const m = Math.floor(s / 60)
  const sec = Math.round(s % 60)
  return `${m} 分 ${sec} 秒`
}

function formatRate(rate: number | undefined | null): string {
  return (rate ?? 0) + '%'
}

async function loadStats() {
  loading.value = true
  loadError.value = false
  try {
    stats.value = await getDashboardStats()
  } catch {
    loadError.value = true
    // 错误已由拦截器提示，页面下方展示 StateError 占位
  } finally {
    loading.value = false
  }
}

onMounted(loadStats)
</script>

<template>
  <div class="mx-auto flex w-full max-w-[1240px] min-w-0 flex-col gap-7 px-0.5 pb-6">
    <header class="flex flex-wrap items-end justify-between gap-4 border-b border-border pb-6">
      <div class="min-w-0">
        <p class="m-0 text-xs font-medium text-primary">个人工作台</p>
        <h1 class="m-0 mt-2 text-3xl font-semibold leading-tight text-foreground sm:text-4xl">
          {{ greeting }}，{{ authStore.userInfo?.nickname || '用户' }}
        </h1>
        <p class="mb-0 mt-3 max-w-2xl text-sm leading-6 text-muted-foreground">
          你的知识、工具和实验，都在这里留下一点轨迹。
        </p>
      </div>
      <span class="inline-flex items-center rounded-full border border-solid border-border bg-card px-3 py-1.5 text-xs text-muted-foreground">
        {{ todayText }}
      </span>
    </header>

    <StateError v-if="loadError" @retry="loadStats" />

    <template v-else>
      <section aria-labelledby="ai-overview-title">
        <h2 id="ai-overview-title" class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
          <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
          AI 调用概览
        </h2>
        <div class="mt-3 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <Card v-for="item in aiKpiCards" :key="item.label" class="p-4">
            <div class="flex items-center gap-3">
              <span class="flex size-10 flex-shrink-0 items-center justify-center rounded-md bg-secondary" :style="{ color: item.color }">
                <component :is="iconMap[item.icon]" class="size-5" aria-hidden="true" />
              </span>
              <div class="min-w-0 flex-1">
                <p class="m-0 text-xs text-muted-foreground">{{ item.label }}</p>
                <Skeleton v-if="loading" class="mt-2 h-6 w-20" />
                <p v-else class="m-0 mt-1 text-xl font-semibold text-foreground">{{ formatNumber(item.value) }}</p>
              </div>
              <Badge
                v-if="item.delta"
                :variant="item.delta.up ? 'success' : 'destructive'"
                :title="`较前 7 日${item.delta.up ? '上升' : '下降'} ${item.delta.pct}%`"
              >
                <component :is="item.delta.up ? iconMap.arrowUp : iconMap.arrowDown" class="size-3" aria-hidden="true" />
                {{ item.delta.pct }}%
              </Badge>
            </div>
          </Card>
        </div>
      </section>

      <section aria-labelledby="today-title">
        <h2 id="today-title" class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
          <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
          今日生成
        </h2>
        <div class="mt-3 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Card v-for="item in todayKpiCards" :key="item.label" class="p-4">
            <div class="flex items-center gap-3">
              <span class="flex size-10 flex-shrink-0 items-center justify-center rounded-md bg-secondary" :style="{ color: item.color }">
                <component :is="iconMap[item.icon]" class="size-5" aria-hidden="true" />
              </span>
              <div class="min-w-0 flex-1">
                <p class="m-0 text-xs text-muted-foreground">{{ item.label }}</p>
                <Skeleton v-if="loading" class="mt-2 h-6 w-16" />
                <p v-else class="m-0 mt-1 text-xl font-semibold text-foreground">{{ formatNumber(item.value) }}</p>
              </div>
            </div>
            <p v-if="item.sub != null" class="mb-0 mt-3 text-xs text-muted-foreground">今日占近 7 日 {{ item.sub }}%</p>
          </Card>
        </div>
      </section>

      <Card class="p-5">
        <h2 class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
          <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
          近 7 日 AI 调用趋势
        </h2>
        <Skeleton v-if="loading" class="mt-4 h-60 w-full" />
        <template v-else-if="stats?.aiUsage?.dailyTrend?.length">
          <Chart :option="trendOption" height="240px" />
          <p v-if="trendInsight" class="mb-0 mt-3 flex flex-wrap items-center gap-1.5 text-sm text-muted-foreground">
            <component
              :is="trendInsight.up ? iconMap.arrowUp : iconMap.arrowDown"
              class="size-4"
              :class="trendInsight.up ? 'text-success' : 'text-destructive'"
              aria-hidden="true"
            />
            近 7 日共 {{ formatNumber(trendInsight.total) }} 次调用，后半周较前半周
            <strong :class="trendInsight.up ? 'text-success' : 'text-destructive'">
              {{ trendInsight.up ? '上升' : '下降' }} {{ trendInsight.pct }}%
            </strong>
            ；峰值 {{ trendInsight.peakDate }}（{{ formatNumber(trendInsight.peakCalls) }} 次）
          </p>
        </template>
        <Empty v-else class="mt-4" title="暂无数据" />
      </Card>

      <section aria-labelledby="quality-title">
        <h2 id="quality-title" class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
          <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
          AI 生成质量
        </h2>
        <div class="mt-3 grid gap-4 lg:grid-cols-3">
          <Card v-for="item in taskQualityCards" :key="item.title" class="p-4">
            <div class="flex items-center gap-2">
              <span class="flex size-9 items-center justify-center rounded-md bg-secondary" :style="{ color: item.color }">
                <component :is="iconMap[item.icon]" class="size-4" aria-hidden="true" />
              </span>
              <h3 class="m-0 flex-1 text-sm font-semibold text-foreground">{{ item.title }}</h3>
              <Badge variant="success">{{ formatRate(item.stat?.successRate) }}</Badge>
            </div>
            <Skeleton v-if="loading" class="mt-4 h-24 w-full" />
            <div v-else class="mt-4 grid grid-cols-2 gap-2">
              <div class="rounded-md bg-muted/60 p-3">
                <p class="m-0 text-xs text-muted-foreground">总数</p>
                <p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(item.stat?.total) }}</p>
              </div>
              <div class="rounded-md bg-muted/60 p-3">
                <p class="m-0 text-xs text-muted-foreground">今日</p>
                <p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(item.stat?.today) }}</p>
              </div>
              <div class="rounded-md bg-muted/60 p-3">
                <p class="m-0 text-xs text-muted-foreground">成功</p>
                <p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(item.stat?.successCount) }}</p>
              </div>
              <div class="rounded-md bg-muted/60 p-3">
                <p class="m-0 text-xs text-muted-foreground">平均耗时</p>
                <p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatDuration(item.stat, item.unit) }}</p>
              </div>
            </div>
          </Card>
        </div>
      </section>

      <div class="grid gap-4 lg:grid-cols-2">
        <Card class="p-5">
          <h2 class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
            <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
            文件存储
          </h2>
          <Skeleton v-if="loading" class="mt-4 h-60 w-full" />
          <template v-else-if="stats?.file">
            <div class="mt-4 grid grid-cols-3 gap-2 rounded-md bg-muted/60 p-3">
              <div><p class="m-0 text-xs text-muted-foreground">总文件数</p><p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(stats.file.total) }}</p></div>
              <div><p class="m-0 text-xs text-muted-foreground">今日上传</p><p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(stats.file.todayUpload) }}</p></div>
              <div><p class="m-0 text-xs text-muted-foreground">总占用</p><p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatBytes(stats.file.totalSize) }}</p></div>
            </div>
            <Chart v-if="stats.file.byType?.length" :option="fileTypeOption" height="200px" />
            <Empty v-else class="mt-4" title="暂无数据" />
          </template>
          <Empty v-else class="mt-4" title="暂无数据" />
        </Card>
        <Card class="p-5">
          <h2 class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
            <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
            TTS 语音合成
          </h2>
          <Skeleton v-if="loading" class="mt-4 h-28 w-full" />
          <div v-else-if="stats?.tts" class="mt-4 grid grid-cols-3 gap-2 rounded-md bg-muted/60 p-3">
            <div><p class="m-0 text-xs text-muted-foreground">总合成数</p><p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(stats.tts.total) }}</p></div>
            <div><p class="m-0 text-xs text-muted-foreground">今日合成</p><p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatNumber(stats.tts.today) }}</p></div>
            <div><p class="m-0 text-xs text-muted-foreground">总音频大小</p><p class="m-0 mt-1 text-lg font-semibold text-foreground">{{ formatBytes(stats.tts.totalSize) }}</p></div>
          </div>
          <Empty v-else class="mt-4" title="暂无数据" />
        </Card>
        <Card class="p-5">
          <h2 class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
            <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
            按模型类型
          </h2>
          <Skeleton v-if="loading" class="mt-4 h-52 w-full" />
          <Chart v-else-if="stats?.aiUsage?.byType?.length" :option="modelTypeOption" height="200px" />
          <Empty v-else class="mt-4" title="暂无数据" />
        </Card>
        <Card class="p-5">
          <h2 class="m-0 flex items-center gap-2 text-base font-semibold text-foreground">
            <span class="size-1.5 rounded-full bg-primary" aria-hidden="true"></span>
            按供应商
          </h2>
          <Skeleton v-if="loading" class="mt-4 h-52 w-full" />
          <Chart v-else-if="stats?.aiUsage?.byProvider?.length" :option="providerOption" height="200px" />
          <Empty v-else class="mt-4" title="暂无数据" />
        </Card>
      </div>
    </template>
  </div>
</template>
