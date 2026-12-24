<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import * as echarts from 'echarts/core'
import type { ECharts, EChartsCoreOption } from 'echarts/core'
import { PieChart, BarChart } from 'echarts/charts'
import { TooltipComponent, GridComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import { iconMap } from '@/utils/icons'
import { exportMonitorReport, getMonitorOverview } from '@/api/monitor'
import { getChartColors } from '@/utils/chartColors'
import type { MonitorOverview } from '@/types/api'

// 按需注册监控页用到的 echarts 组件，缩小该 chunk 体积（pie/bar + tooltip/grid 已覆盖本页全部图表）
echarts.use([PieChart, BarChart, TooltipComponent, GridComponent, CanvasRenderer])

const overview = ref<MonitorOverview | null>(null)
const loading = ref(true)

const heapChartRef = ref<HTMLDivElement>()
const cpuChartRef = ref<HTMLDivElement>()
const diskChartRef = ref<HTMLDivElement>()
const httpChartRef = ref<HTMLDivElement>()
const poolChartRef = ref<HTMLDivElement>()

let heapChart: ECharts | null = null
let cpuChart: ECharts | null = null
let diskChart: ECharts | null = null
let httpChart: ECharts | null = null
let poolChart: ECharts | null = null

let timer: ReturnType<typeof setInterval> | null = null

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

function formatDuration(seconds: number | undefined | null): string {
  const s = seconds ?? 0
  if (s < 60) return s + ' 秒'
  const days = Math.floor(s / 86400)
  const hours = Math.floor((s % 86400) / 3600)
  const mins = Math.floor((s % 3600) / 60)
  if (days > 0) return `${days} 天 ${hours} 时 ${mins} 分`
  if (hours > 0) return `${hours} 时 ${mins} 分`
  return `${mins} 分 ${s % 60} 秒`
}

function formatTime(ms: number | undefined | null): string {
  if (!ms) return '-'
  return new Date(ms).toLocaleString('zh-CN')
}

function formatMs(ms: number | undefined | null): string {
  const v = ms ?? 0
  if (v < 1000) return v + ' ms'
  return (v / 1000).toFixed(2) + ' s'
}

// ===== 派生 =====
const heapPercent = computed(() => {
  const h = overview.value?.jvm
  if (!h || !h.heapMax) return 0
  return Math.min(100, Math.round((h.heapUsed / h.heapMax) * 100))
})

const nonHeapPercent = computed(() => {
  const h = overview.value?.jvm
  if (!h || h.nonHeapMax <= 0) return 0
  return Math.min(100, Math.round((h.nonHeapUsed / h.nonHeapMax) * 100))
})

const diskUsedPercent = computed(() => {
  const s = overview.value?.system
  if (!s || !s.diskTotal) return 0
  const used = s.diskTotal - s.diskFree
  return Math.min(100, Math.round((used / s.diskTotal) * 100))
})

const poolUsedPercent = computed(() => {
  const p = overview.value?.hikariPool
  if (!p || !p.maximumPoolSize) return 0
  return Math.min(100, Math.round(((p.activeConnections + p.pendingConnections) / p.maximumPoolSize) * 100))
})

const healthTagVariant = computed<'success' | 'warning' | 'destructive'>(() => {
  const st = overview.value?.health?.status
  if (st === 'UP') return 'success'
  if (st === 'DOWN') return 'destructive'
  return 'warning'
})

const healthTagText = computed(() => overview.value?.health?.status || '未知')
const loadError = ref(false)

function statusVariant(status: string): 'success' | 'warning' | 'destructive' {
  return status === 'UP' ? 'success' : status === 'DOWN' ? 'destructive' : 'warning'
}

/** JVM 参数值友好化：内存类字节数转可读单位，ThreadStackSize 单位为 KB */
const BYTE_ARGS = new Set([
  'InitialHeapSize',
  'MaxHeapSize',
  'NewSize',
  'MaxNewSize',
  'MetaspaceSize',
  'MaxMetaspaceSize',
  'MaxDirectMemorySize',
])
function formatArgValue(arg: { name: string; value: string }): string {
  if (BYTE_ARGS.has(arg.name)) return formatBytes(Number(arg.value))
  if (arg.name === 'ThreadStackSize') return arg.value + ' KB'
  return arg.value
}

async function downloadReport() {
  try {
    const blob = await exportMonitorReport()
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `stellar-monitor-${new Date().toISOString().slice(0, 19).replace(/[-T:]/g, '')}.md`
    a.click()
    URL.revokeObjectURL(url)
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== ECharts =====
/** 图表色每次轮询重读 CSS token，切主题后自动跟随 */

function initCharts() {
  if (heapChartRef.value) heapChart = echarts.init(heapChartRef.value)
  if (cpuChartRef.value) cpuChart = echarts.init(cpuChartRef.value)
  if (diskChartRef.value) diskChart = echarts.init(diskChartRef.value)
  if (httpChartRef.value) httpChart = echarts.init(httpChartRef.value)
  if (poolChartRef.value) poolChart = echarts.init(poolChartRef.value)
  window.addEventListener('resize', resizeCharts)
}

function resizeCharts() {
  heapChart?.resize()
  cpuChart?.resize()
  diskChart?.resize()
  httpChart?.resize()
  poolChart?.resize()
}

function ringOption(percent: number, color: string, label: string): EChartsCoreOption {
  const c = getChartColors()
  return {
    series: [
      {
        type: 'pie',
        radius: ['72%', '90%'],
        avoidLabelOverlap: false,
        label: { show: false },
        silent: true,
        data: [
          { value: percent, itemStyle: { color } },
          { value: Math.max(0, 100 - percent), itemStyle: { color: c.border } },
        ],
      },
    ],
    graphic: [
      {
        type: 'text',
        left: 'center',
        top: 'center',
        style: { text: `${percent}%`, fontSize: 20, fontWeight: 600, fill: color, align: 'center', verticalAlign: 'middle' },
      },
      {
        type: 'text',
        left: 'center',
        top: '72%',
        style: { text: label, fontSize: 12, fill: c.text3, align: 'center' },
      },
    ],
  }
}

function updateCharts() {
  const o = overview.value
  if (!o) return
  const c = getChartColors()
  heapChart?.setOption(ringOption(heapPercent.value, c.info, '堆内存'), true)
  const cpu = o.system.processCpuUsage
  const cpuPct = cpu < 0 ? 0 : Math.min(100, Math.round(cpu * 100))
  cpuChart?.setOption(ringOption(cpuPct, c.brand, '进程 CPU'), true)
  diskChart?.setOption(ringOption(diskUsedPercent.value, c.warning, '磁盘使用率'), true)

  httpChart?.setOption(
    {
      tooltip: { trigger: 'axis' },
      grid: { left: 48, right: 16, top: 24, bottom: 28 },
      xAxis: { type: 'category', data: ['2xx 成功', '4xx 客户端', '5xx 服务端'], axisLabel: { fontSize: 12 } },
      yAxis: { type: 'value', minInterval: 1 },
      series: [
        {
          type: 'bar',
          barWidth: 36,
          data: [
            { value: o.http.status2xx, itemStyle: { color: c.brand } },
            { value: o.http.status4xx, itemStyle: { color: c.warning } },
            { value: o.http.status5xx, itemStyle: { color: c.error } },
          ],
        },
      ],
    },
    true,
  )

  poolChart?.setOption(
    {
      tooltip: { trigger: 'axis' },
      grid: { left: 48, right: 16, top: 24, bottom: 28 },
      xAxis: { type: 'category', data: ['空闲', '活跃', '等待'], axisLabel: { fontSize: 12 } },
      yAxis: { type: 'value', minInterval: 1 },
      series: [
        {
          type: 'bar',
          barWidth: 36,
          data: [
            { value: o.hikariPool.idleConnections, itemStyle: { color: c.brand } },
            { value: o.hikariPool.activeConnections, itemStyle: { color: c.info } },
            {
              value: o.hikariPool.pendingConnections,
              itemStyle: { color: o.hikariPool.pendingConnections > 0 ? c.error : c.brand },
            },
          ],
        },
      ],
    },
    true,
  )
}

async function loadData() {
  try {
    overview.value = await getMonitorOverview()
    loadError.value = false
  } catch {
    loadError.value = true
    // 错误已由拦截器提示，轮询继续
  } finally {
    loading.value = false
  }
  updateCharts()
}

function startPolling() {
  stopPolling()
  timer = setInterval(loadData, 4000)
}

function stopPolling() {
  if (timer) {
    clearInterval(timer)
    timer = null
  }
}

function onVisibilityChange() {
  if (document.hidden) {
    // 切后台暂停轮询，避免后台持续打 overview 浪费资源
    stopPolling()
  } else {
    // 回前台立即刷新一次再恢复轮询
    loadData()
    startPolling()
  }
}

onMounted(async () => {
  await loadData()
  await nextTick()
  initCharts()
  updateCharts()
  startPolling()
  document.addEventListener('visibilitychange', onVisibilityChange)
})

onBeforeUnmount(() => {
  stopPolling()
  document.removeEventListener('visibilitychange', onVisibilityChange)
  window.removeEventListener('resize', resizeCharts)
  heapChart?.dispose()
  cpuChart?.dispose()
  diskChart?.dispose()
  httpChart?.dispose()
  poolChart?.dispose()
})
</script>

<template>
  <main class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3 border-b border-border pb-4">
      <div>
        <h1 class="m-0 text-2xl font-semibold text-foreground">系统监控</h1>
        <p class="mb-0 mt-1 text-sm text-muted-foreground">运行时与健康状态每 4 秒刷新，后台标签页暂停轮询。</p>
      </div>
      <Button variant="outline" size="sm" @click="downloadReport">
        <component :is="iconMap.download" class="size-4" aria-hidden="true" />导出报告
      </Button>
    </header>

    <ErrorState v-if="loadError && !overview" @retry="loadData" />
    <div v-else-if="loading && !overview" class="grid gap-3 sm:grid-cols-2" aria-busy="true" aria-label="正在加载监控数据">
      <Skeleton v-for="row in 6" :key="row" class="h-24 w-full" />
    </div>

    <template v-else-if="overview">
      <section aria-labelledby="overview-title">
        <h2 id="overview-title" class="m-0 text-sm font-semibold text-foreground">运行概览</h2>
        <div class="mt-3 grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <Card class="p-4"><span class="block text-xs text-muted-foreground">运行时长</span><strong class="mt-1 block text-xl font-semibold text-foreground">{{ formatDuration(overview.app.upTimeSeconds) }}</strong></Card>
          <Card class="p-4"><span class="block text-xs text-muted-foreground">启动耗时</span><strong class="mt-1 block text-xl font-semibold text-foreground">{{ formatMs(overview.app.startCostMs) }}</strong></Card>
          <Card class="p-4"><span class="block text-xs text-muted-foreground">启动时间</span><strong class="mt-1 block text-base font-semibold text-foreground">{{ formatTime(overview.app.startTimeMillis) }}</strong></Card>
          <Card class="p-4"><span class="block text-xs text-muted-foreground">整体健康</span><div class="mt-2 flex items-center gap-2"><Badge :variant="healthTagVariant">{{ healthTagText }}</Badge></div></Card>
        </div>
      </section>

      <Card class="p-4">
        <h2 class="m-0 text-sm font-semibold text-foreground">健康组件</h2>
        <div v-if="overview.health.components && Object.keys(overview.health.components).length" class="mt-3 flex flex-wrap gap-2">
          <div v-for="(status, name) in overview.health.components" :key="name" class="flex items-center gap-2 rounded-md bg-muted px-3 py-2 text-sm">
            <span class="text-foreground">{{ name }}</span><Badge :variant="statusVariant(status)">{{ status }}</Badge>
          </div>
        </div>
        <p v-else class="mb-0 mt-3 text-sm text-muted-foreground">暂无健康组件</p>
      </Card>

      <section aria-labelledby="jvm-title">
        <h2 id="jvm-title" class="m-0 text-sm font-semibold text-foreground">JVM 内存</h2>
        <div class="mt-3 grid gap-4 lg:grid-cols-2">
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">堆内存</h3>
            <div class="mt-2 h-52"><div ref="heapChartRef" class="size-full" role="img" aria-label="堆内存使用率环形图" /></div>
            <dl class="m-0 grid grid-cols-3 gap-2 text-center text-xs">
              <div><dt class="text-muted-foreground">已用</dt><dd class="m-0 mt-1 font-semibold text-foreground">{{ formatBytes(overview.jvm.heapUsed) }}</dd></div>
              <div><dt class="text-muted-foreground">最大</dt><dd class="m-0 mt-1 font-semibold text-foreground">{{ formatBytes(overview.jvm.heapMax) }}</dd></div>
              <div><dt class="text-muted-foreground">非堆已用</dt><dd class="m-0 mt-1 font-semibold text-foreground">{{ formatBytes(overview.jvm.nonHeapUsed) }}</dd></div>
            </dl>
          </Card>
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">线程与类加载</h3>
            <div class="mt-3 grid grid-cols-2 gap-2">
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">活跃线程</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.jvm.threadActive) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">守护线程</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.jvm.threadDaemon) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">线程峰值</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.jvm.threadPeak) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">已加载类</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.jvm.loadedClasses) }}</strong></div>
            </div>
          </Card>
        </div>
      </section>

      <section aria-labelledby="gc-title">
        <h2 id="gc-title" class="m-0 text-sm font-semibold text-foreground">GC 垃圾回收</h2>
        <div class="mt-3 grid gap-4 lg:grid-cols-2">
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">汇总</h3>
            <div class="mt-3 grid grid-cols-2 gap-2">
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">Young GC 次数</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.jvm.youngGcCount) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">Young GC 耗时</span><strong class="mt-1 block text-xl text-foreground">{{ formatMs(overview.jvm.youngGcTimeMs) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">Full GC 次数</span><strong class="mt-1 block text-xl" :class="(overview.jvm.fullGcCount ?? 0) > 0 ? 'text-destructive' : 'text-foreground'">{{ formatNumber(overview.jvm.fullGcCount) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">Full GC 耗时</span><strong class="mt-1 block text-xl text-foreground">{{ formatMs(overview.jvm.fullGcTimeMs) }}</strong></div>
            </div>
          </Card>
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">收集器明细</h3>
            <div v-if="overview.jvm.gcCollectors?.length" class="mt-3 overflow-x-auto">
              <table class="w-full min-w-[400px] text-left text-xs"><thead class="text-muted-foreground"><tr><th class="py-2 font-medium">收集器</th><th class="py-2 font-medium">次数</th><th class="py-2 font-medium">累计耗时</th><th class="py-2 font-medium">平均单次</th></tr></thead><tbody class="divide-y divide-border"><tr v-for="c in overview.jvm.gcCollectors" :key="c.name"><td class="py-2.5 font-medium text-foreground">{{ c.name }}</td><td class="py-2.5 text-muted-foreground">{{ formatNumber(c.count) }}</td><td class="py-2.5 text-muted-foreground">{{ formatMs(c.timeMs) }}</td><td class="py-2.5 text-muted-foreground">{{ formatMs(c.avgTimeMs) }}</td></tr></tbody></table>
            </div>
            <p v-else class="mb-0 mt-3 text-sm text-muted-foreground">无 GC 数据</p>
          </Card>
        </div>
      </section>

      <Card class="p-4">
        <h2 class="m-0 text-sm font-semibold text-foreground">JVM 生效参数</h2>
        <div v-if="overview.jvm.keyJvmArgs?.length" class="mt-3 grid gap-2 lg:grid-cols-2">
          <div v-for="a in overview.jvm.keyJvmArgs" :key="a.name" class="flex min-w-0 flex-col gap-1 rounded-md bg-muted px-3 py-2 text-xs sm:flex-row sm:items-center sm:gap-3">
            <span class="text-muted-foreground sm:w-44 sm:shrink-0">{{ a.name }}</span><code class="break-all font-mono text-foreground">{{ formatArgValue(a) }}</code>
          </div>
        </div>
        <p v-else class="mb-0 mt-3 text-sm text-muted-foreground">当前 JVM 不支持读取参数（需 HotSpot）</p>
      </Card>

      <section aria-labelledby="resources-title">
        <h2 id="resources-title" class="m-0 text-sm font-semibold text-foreground">系统资源</h2>
        <div class="mt-3 grid gap-4 lg:grid-cols-3">
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">进程 CPU</h3>
            <div class="mt-2 h-52"><div ref="cpuChartRef" class="size-full" role="img" aria-label="进程 CPU 使用率环形图" /></div>
            <p class="mb-0 text-center text-sm text-muted-foreground">系统 CPU：{{ (overview.system.systemCpuUsage ?? 0) < 0 ? '未知' : ((overview.system.systemCpuUsage ?? 0) * 100).toFixed(1) + '%' }}</p>
          </Card>
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">磁盘</h3>
            <div class="mt-2 h-52"><div ref="diskChartRef" class="size-full" role="img" aria-label="磁盘使用率环形图" /></div>
            <dl class="m-0 grid grid-cols-2 gap-2 text-center text-xs"><div><dt class="text-muted-foreground">总量</dt><dd class="m-0 mt-1 font-semibold text-foreground">{{ formatBytes(overview.system.diskTotal) }}</dd></div><div><dt class="text-muted-foreground">剩余</dt><dd class="m-0 mt-1 font-semibold text-foreground">{{ formatBytes(overview.system.diskFree) }}</dd></div></dl>
          </Card>
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">文件句柄</h3>
            <div class="mt-3">
              <div v-if="overview.system.fileOpenDescriptors != null"><strong class="block text-2xl text-foreground">{{ formatNumber(overview.system.fileOpenDescriptors) }}</strong><span class="text-sm text-muted-foreground">/ {{ formatNumber(overview.system.fileMaxDescriptors) }}</span></div>
              <p v-else class="m-0 text-sm text-muted-foreground">当前平台不支持（Linux 生产环境可用）</p>
            </div>
          </Card>
        </div>
      </section>

      <section aria-labelledby="http-title">
        <h2 id="http-title" class="m-0 text-sm font-semibold text-foreground">HTTP 请求</h2>
        <div class="mt-3 grid gap-4 xl:grid-cols-3">
          <Card class="p-4 xl:col-span-2"><h3 class="m-0 text-sm font-medium text-foreground">状态码分布（累计）</h3><div class="mt-2 h-64"><div ref="httpChartRef" class="size-full" role="img" aria-label="HTTP 状态码分布柱状图" /></div></Card>
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">请求指标</h3>
            <div class="mt-3 grid grid-cols-2 gap-2">
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">请求总数</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.http.totalRequests) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">最大耗时</span><strong class="mt-1 block text-xl text-foreground">{{ formatMs(overview.http.maxCostMs) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">平均耗时</span><strong class="mt-1 block text-xl text-foreground">{{ formatMs(overview.http.avgCostMs) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">活跃请求</span><strong class="mt-1 block text-xl" :class="(overview.http.activeRequests ?? 0) >= 20 ? 'text-destructive' : 'text-foreground'">{{ formatNumber(overview.http.activeRequests) }}</strong></div>
            </div>
          </Card>
        </div>
      </section>

      <section aria-labelledby="pool-title">
        <h2 id="pool-title" class="m-0 text-sm font-semibold text-foreground">数据库连接池（HikariCP）</h2>
        <div class="mt-3 grid gap-4 lg:grid-cols-2">
          <Card class="p-4"><h3 class="m-0 text-sm font-medium text-foreground">连接分布</h3><div class="mt-2 h-64"><div ref="poolChartRef" class="size-full" role="img" aria-label="数据库连接池分布柱状图" /></div></Card>
          <Card class="p-4">
            <h3 class="m-0 text-sm font-medium text-foreground">池容量</h3>
            <div class="mt-3 grid grid-cols-2 gap-2">
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">空闲连接</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.hikariPool.idleConnections) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">活跃连接</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.hikariPool.activeConnections) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">等待队列</span><strong class="mt-1 block text-xl" :class="(overview.hikariPool.pendingConnections ?? 0) > 0 ? 'text-destructive' : 'text-foreground'">{{ formatNumber(overview.hikariPool.pendingConnections) }}</strong></div>
              <div class="rounded-md bg-muted p-3"><span class="block text-xs text-muted-foreground">池上限</span><strong class="mt-1 block text-xl text-foreground">{{ formatNumber(overview.hikariPool.maximumPoolSize) }}</strong></div>
            </div>
            <p v-if="(overview.hikariPool.pendingConnections ?? 0) > 0" class="mb-0 mt-3 rounded-md border border-solid border-destructive/30 bg-destructive/10 px-3 py-2 text-sm text-destructive">等待队列大于 0：连接池可能打满，请求在排队，请关注！</p>
          </Card>
        </div>
      </section>
    </template>
  </main>
</template>
