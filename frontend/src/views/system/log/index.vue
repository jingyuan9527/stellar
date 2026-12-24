<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Table from '@/components/ui/table/Table.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Tooltip from '@/components/ui/tooltip/Tooltip.vue'
import { getLogDetail, getLogPage, exportLogs } from '@/api/log'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import type { SysLog, SysLogQuery } from '@/types/api'
import { formatTime } from '@/utils/format'
import { iconMap } from '@/utils/icons'

const isMobile = useIsMobile()
const query = reactive<SysLogQuery>({
  module: '',
  operator: '',
  status: -1,
  startTime: null,
  endTime: null,
  pageNum: 1,
  pageSize: 10,
})

const timeRange = ref<[number, number] | null>(null)
const startInput = ref('')
const endInput = ref('')
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<SysLog[]>([])
const total = ref(0)
const exporting = ref(false)

const statusOptions = [
  { label: '全部状态', value: '-1' },
  { label: '成功', value: '1' },
  { label: '失败', value: '0' },
]

const statusValue = computed({
  get: () => String(query.status ?? -1),
  set: (value: string | undefined) => {
    query.status = value === undefined ? -1 : Number(value)
  },
})

const opTypeText: Record<string, string> = {
  LOGIN: '登录',
  LOGOUT: '登出',
  INSERT: '新增',
  UPDATE: '修改',
  DELETE: '删除',
  QUERY: '查询',
  EXPORT: '导出',
  OTHER: '其他',
}

const opTypeVariant: Record<string, 'default' | 'secondary' | 'outline' | 'success' | 'warning' | 'destructive'> = {
  LOGIN: 'success',
  LOGOUT: 'warning',
  INSERT: 'success',
  UPDATE: 'secondary',
  DELETE: 'destructive',
  QUERY: 'outline',
  EXPORT: 'secondary',
  OTHER: 'outline',
}

function syncTimeRangeToQuery() {
  if (timeRange.value) {
    query.startTime = new Date(timeRange.value[0]).toISOString()
    query.endTime = new Date(timeRange.value[1]).toISOString()
  } else {
    query.startTime = null
    query.endTime = null
  }
}

function onTimeChange() {
  const start = startInput.value ? new Date(startInput.value).getTime() : Number.NaN
  const end = endInput.value ? new Date(endInput.value).getTime() : Number.NaN
  timeRange.value = Number.isFinite(start) && Number.isFinite(end) ? [start, end] : null
  syncTimeRangeToQuery()
}

function buildQuery(): SysLogQuery {
  return { ...query, status: query.status === -1 ? null : query.status }
}

const pagination = usePagedTable(loadData, { query })

async function loadData() {
  loading.value = true
  try {
    syncTimeRangeToQuery()
    const res = await getLogPage(buildQuery())
    tableData.value = res.records
    total.value = res.total
    pagination.itemCount = res.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pagination.page = 1
  query.pageNum = 1
  loadData()
}

function handleReset() {
  query.module = ''
  query.operator = ''
  query.status = -1
  timeRange.value = null
  startInput.value = ''
  endInput.value = ''
  handleSearch()
}

const detailShow = ref(false)
const detailLoading = ref(false)
const detail = ref<SysLog | null>(null)

async function viewDetail(id: number) {
  detailShow.value = true
  detailLoading.value = true
  try {
    detail.value = await getLogDetail(id)
  } catch {
    detail.value = null
  } finally {
    detailLoading.value = false
  }
}

async function handleExport() {
  exporting.value = true
  try {
    syncTimeRangeToQuery()
    const blob = await exportLogs(buildQuery())
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `操作日志_${new Date().toISOString().slice(0, 10)}.xlsx`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
    window.$message?.success('导出成功')
  } catch {
    // 请求拦截器负责即时错误反馈。
  } finally {
    exporting.value = false
  }
}

onMounted(loadData)
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-col gap-1">
      <h1 class="m-0 text-2xl font-semibold text-foreground">操作日志</h1>
      <p class="m-0 text-sm text-muted-foreground">按操作人、模块和时间筛选系统审计记录。</p>
    </header>

    <Card class="p-4">
      <form class="grid gap-3 md:grid-cols-2 xl:grid-cols-[minmax(150px,1fr)_minmax(150px,1fr)_minmax(110px,0.7fr)_minmax(180px,1.2fr)_auto]" role="search" @submit.prevent="handleSearch">
        <label class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
          模块
          <Input v-model="query.module" placeholder="模块名称" aria-label="模块名称" />
        </label>
        <label class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
          操作人
          <Input v-model="query.operator" placeholder="用户名" aria-label="操作人" />
        </label>
        <div class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
          <span>状态</span>
          <Select v-model="statusValue" :options="statusOptions" placeholder="全部状态" />
        </div>
        <div class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
          <span>时间范围</span>
          <div class="grid min-w-0 grid-cols-1 gap-2 sm:grid-cols-2 xl:grid-cols-1 2xl:grid-cols-2">
            <label class="min-w-0">
              <span class="sr-only">开始时间</span>
              <Input v-model="startInput" type="datetime-local" aria-label="开始时间" class="text-xs" @change="onTimeChange" />
            </label>
            <label class="min-w-0">
              <span class="sr-only">结束时间</span>
              <Input v-model="endInput" type="datetime-local" aria-label="结束时间" class="text-xs" @change="onTimeChange" />
            </label>
          </div>
        </div>
        <div class="flex flex-wrap items-end gap-2 md:col-span-2 xl:col-span-1">
          <Button type="submit" :disabled="loading">
            <component :is="iconMap.search" class="size-4" aria-hidden="true" />
            搜索
          </Button>
          <Button variant="ghost" :disabled="loading" @click="handleReset">重置</Button>
          <Button variant="outline" :disabled="exporting" @click="handleExport">
            <component :is="iconMap.download" class="size-4" aria-hidden="true" />
            {{ exporting ? '导出中…' : '导出' }}
          </Button>
        </div>
      </form>
    </Card>

    <Card class="overflow-hidden">
      <div class="flex items-center justify-between gap-3 border-b border-border px-4 py-3">
        <div>
          <h2 class="m-0 text-sm font-semibold text-foreground">日志记录</h2>
          <p class="m-0 mt-0.5 text-xs text-muted-foreground">当前筛选结果</p>
        </div>
        <Badge variant="secondary">{{ total }} 条记录</Badge>
      </div>

      <ErrorState v-if="loadError" class="m-4" @retry="loadData" />
      <template v-else>
        <div v-if="loading" class="space-y-3 p-4" aria-busy="true" aria-label="正在加载日志">
          <Skeleton v-for="row in 5" :key="row" class="h-10 w-full" />
        </div>
        <Empty
          v-else-if="tableData.length === 0"
          class="m-4"
          title="暂无操作日志"
          description="系统操作产生日志后将在此展示"
        />
        <ul v-else-if="isMobile" class="m-0 list-none divide-y divide-border p-0" aria-label="操作日志列表">
          <li v-for="row in tableData" :key="row.id" class="p-4">
            <div class="flex items-start justify-between gap-3">
              <div class="min-w-0">
                <div class="flex flex-wrap items-center gap-2">
                  <span class="break-words font-medium text-foreground">{{ row.module }}</span>
                  <Badge :variant="opTypeVariant[row.operationType] ?? 'outline'">
                    {{ opTypeText[row.operationType] || row.operationType }}
                  </Badge>
                </div>
                <p class="mb-0 mt-1 text-xs text-muted-foreground">
                  {{ row.operator }} · {{ formatTime(row.createTime) }}
                </p>
              </div>
              <Badge class="shrink-0" :variant="row.status === 1 ? 'success' : 'destructive'">
                {{ row.status === 1 ? '成功' : '失败' }}
              </Badge>
            </div>
            <p class="mb-0 mt-2 break-all text-xs text-muted-foreground">
              <span class="mr-1.5 font-mono">{{ row.requestMethod }}</span>{{ row.requestUrl }}
            </p>
            <div class="mt-3 flex justify-end">
              <Button variant="ghost" size="sm" :aria-label="`查看日志 ${row.id} 详情`" @click="viewDetail(row.id)">
                <component :is="iconMap.eye" class="size-4" aria-hidden="true" />
                查看详情
              </Button>
            </div>
          </li>
        </ul>
        <Table v-else aria-label="操作日志列表">
          <thead class="bg-secondary/60 text-xs text-muted-foreground">
            <tr>
              <th class="px-3 py-2.5 font-medium">ID</th>
              <th class="px-3 py-2.5 font-medium">模块</th>
              <th class="px-3 py-2.5 font-medium">类型</th>
              <th class="px-3 py-2.5 font-medium">操作人</th>
              <th class="px-3 py-2.5 font-medium">请求方法</th>
              <th class="px-3 py-2.5 font-medium">请求地址</th>
              <th class="px-3 py-2.5 font-medium">状态</th>
              <th class="px-3 py-2.5 font-medium">IP</th>
              <th class="px-3 py-2.5 font-medium">耗时</th>
              <th class="px-3 py-2.5 font-medium">时间</th>
              <th class="px-3 py-2.5 text-right font-medium">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-border">
            <tr v-for="row in tableData" :key="row.id" class="align-middle hover:bg-muted/45">
              <td class="whitespace-nowrap px-3 py-2.5 text-xs tabular-nums text-muted-foreground">{{ row.id }}</td>
              <td class="max-w-36 px-3 py-2.5 font-medium text-foreground"><span class="block truncate" :title="row.module">{{ row.module }}</span></td>
              <td class="whitespace-nowrap px-3 py-2.5">
                <Badge :variant="opTypeVariant[row.operationType] ?? 'outline'">
                  {{ opTypeText[row.operationType] || row.operationType }}
                </Badge>
              </td>
              <td class="whitespace-nowrap px-3 py-2.5 text-muted-foreground">{{ row.operator }}</td>
              <td class="whitespace-nowrap px-3 py-2.5 text-xs text-muted-foreground">{{ row.requestMethod }}</td>
              <td class="max-w-64 px-3 py-2.5 text-xs text-muted-foreground">
                <span class="block truncate" :title="row.requestUrl">{{ row.requestUrl }}</span>
              </td>
              <td class="whitespace-nowrap px-3 py-2.5">
                <Badge :variant="row.status === 1 ? 'success' : 'destructive'">{{ row.status === 1 ? '成功' : '失败' }}</Badge>
              </td>
              <td class="whitespace-nowrap px-3 py-2.5 text-xs tabular-nums text-muted-foreground">{{ row.ip }}</td>
              <td class="whitespace-nowrap px-3 py-2.5 text-xs tabular-nums text-muted-foreground">{{ row.duration }} ms</td>
              <td class="whitespace-nowrap px-3 py-2.5 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
              <td class="whitespace-nowrap px-3 py-2.5 text-right">
                <Tooltip content="查看日志详情">
                  <Button variant="ghost" size="icon" class="size-8" :aria-label="`查看日志 ${row.id} 详情`" @click="viewDetail(row.id)">
                    <component :is="iconMap.eye" class="size-4" aria-hidden="true" />
                  </Button>
                </Tooltip>
              </td>
            </tr>
          </tbody>
        </Table>

        <TablePagination
          v-if="!loadError && !loading"
          :page="pagination.page"
          :page-size="pagination.pageSize"
          :total="total"
          :page-sizes="pagination.pageSizes"
          @page-change="pagination.onChange"
          @size-change="pagination.onUpdatePageSize"
        />
      </template>
    </Card>

    <Drawer v-model:open="detailShow" title="日志详情" :class="isMobile ? 'w-full border-l-0' : 'sm:w-[520px]'">
      <div v-if="detailLoading" class="space-y-4" aria-busy="true" aria-label="正在加载日志详情">
        <Skeleton v-for="row in 6" :key="row" class="h-5 w-full" />
      </div>
      <dl v-else-if="detail" class="m-0 divide-y divide-border text-sm">
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">ID</dt>
          <dd class="m-0 tabular-nums text-foreground">{{ detail.id }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">模块</dt>
          <dd class="m-0 break-words text-foreground">{{ detail.module }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">操作类型</dt>
          <dd class="m-0 text-foreground">{{ opTypeText[detail.operationType] || detail.operationType }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">操作人</dt>
          <dd class="m-0 break-words text-foreground">{{ detail.operator }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">请求方法</dt>
          <dd class="m-0 text-foreground">{{ detail.requestMethod }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">请求 URL</dt>
          <dd class="m-0 break-all text-foreground">{{ detail.requestUrl }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">Java 方法</dt>
          <dd class="m-0 break-all text-foreground">{{ detail.javaMethod }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">状态</dt>
          <dd class="m-0"><Badge :variant="detail.status === 1 ? 'success' : 'destructive'">{{ detail.status === 1 ? '成功' : '失败' }}</Badge></dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">IP</dt>
          <dd class="m-0 tabular-nums text-foreground">{{ detail.ip }}</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">耗时</dt>
          <dd class="m-0 tabular-nums text-foreground">{{ detail.duration }} ms</dd>
        </div>
        <div class="grid grid-cols-[92px_minmax(0,1fr)] gap-3 py-3">
          <dt class="text-muted-foreground">操作时间</dt>
          <dd class="m-0 tabular-nums text-foreground">{{ formatTime(detail.createTime) }}</dd>
        </div>
        <div class="py-3">
          <dt class="mb-2 text-muted-foreground">请求参数</dt>
          <dd class="m-0">
            <pre class="ui-scrollbar m-0 max-h-52 overflow-auto whitespace-pre-wrap break-all rounded-md bg-muted p-3 font-mono text-xs text-foreground">{{ detail.params }}</pre>
          </dd>
        </div>
        <div v-if="detail.errorMsg" class="py-3">
          <dt class="mb-2 text-muted-foreground">异常信息</dt>
          <dd class="m-0">
            <pre class="ui-scrollbar m-0 max-h-52 overflow-auto whitespace-pre-wrap break-all rounded-md bg-destructive/10 p-3 font-mono text-xs text-destructive">{{ detail.errorMsg }}</pre>
          </dd>
        </div>
      </dl>
      <Empty v-else title="详情暂不可用" description="请关闭后重试" />
    </Drawer>
  </div>
</template>
