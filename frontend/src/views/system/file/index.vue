<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { iconMap } from '@/utils/icons'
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
import { deleteFile, deleteFileBatch, getFilePage } from '@/api/file'
import { useIsMobile } from '@/composables/useBreakpoint'
import { usePagedTable } from '@/composables/usePagedTable'
import type { SysFile, SysFileDeleteResult, SysFileQuery } from '@/types/api'
import { formatTime } from '@/utils/format'

const isMobile = useIsMobile()
const SOURCE_LABELS: Record<string, string> = {
  'profile-avatar': '主页头像',
  'conch-audio': '海螺音频',
  'shop-content': '商品内容',
  'ai-chat': 'AI 对话',
  'ai-image': 'AI 绘图',
  'ai-video': 'AI 视频',
}
function sourceLabel(source?: string | null) {
  return source ? SOURCE_LABELS[source] || source : ''
}
function isImage(ext?: string | null) {
  return !!ext && new Set(['jpg', 'jpeg', 'png', 'gif', 'webp', 'bmp', 'svg', 'ico']).has(ext.toLowerCase())
}
function isAudio(ext?: string | null) {
  return !!ext && new Set(['mp3', 'wav', 'm4a', 'aac', 'ogg']).has(ext.toLowerCase())
}
function formatSize(bytes?: number | null): string {
  if (!bytes) return '-'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / 1024 / 1024).toFixed(2)} MB`
}
function fileUrl(id: number) {
  return `/file/${id}`
}

const query = reactive<SysFileQuery>({
  originalName: '', fileType: null, userId: null, startTime: null, endTime: null, pageNum: 1, pageSize: 10,
})
const startInput = ref('')
const endInput = ref('')
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<SysFile[]>([])
const total = ref(0)
const checkedKeys = ref<number[]>([])
const detailShow = ref(false)
const detail = ref<SysFile | null>(null)
const deleting = ref(false)
const forceDialog = ref<{ ids: number[]; message: string; run: () => Promise<SysFileDeleteResult> } | null>(null)
const pendingDelete = ref<{ ids: number[]; message: string; run: () => Promise<void> } | null>(null)
const typeOptions = [
  { label: '全部类型', value: 'all' },
  { label: '图片', value: 'image' },
  { label: '音频', value: 'audio' },
]
const fileTypeValue = computed({
  get: () => query.fileType || 'all',
  set: (value: string | undefined) => {
    query.fileType = value && value !== 'all' ? value : null
  },
})

const pagination = usePagedTable(loadData, { query })
function syncTimeRange() {
  if (!startInput.value || !endInput.value) {
    query.startTime = null
    query.endTime = null
    return null
  }
  const start = new Date(startInput.value)
  const end = new Date(endInput.value)
  if (Number.isNaN(start.getTime()) || Number.isNaN(end.getTime())) {
    window.$message?.warning('请选择有效的开始和结束时间')
    return null
  }
  if (start.getTime() >= end.getTime()) {
    window.$message?.warning('结束时间需晚于开始时间')
    return null
  }
  query.startTime = start.toISOString()
  query.endTime = end.toISOString()
  return [start.getTime(), end.getTime()]
}

async function loadData() {
  loading.value = true
  try {
    const range = syncTimeRange()
    if (startInput.value && endInput.value && !range) {
      loading.value = false
      return
    }
    const res = await getFilePage(query)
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
  const range = syncTimeRange()
  if (startInput.value && endInput.value && !range) return
  pagination.page = 1
  query.pageNum = 1
  checkedKeys.value = []
  loadData()
}

function handleReset() {
  query.originalName = ''
  query.fileType = null
  startInput.value = ''
  endInput.value = ''
  query.startTime = null
  query.endTime = null
  handleSearch()
}

function toggleAll(checked: boolean) {
  checkedKeys.value = checked ? tableData.value.map((row) => row.id) : []
}
function toggleOne(id: number, checked: boolean) {
  checkedKeys.value = checked ? [...new Set([...checkedKeys.value, id])] : checkedKeys.value.filter((key) => key !== id)
}

function askDelete(ids: number[], message: string, run: () => Promise<void>) {
  pendingDelete.value = { ids, message, run }
}

async function handleDelete(id: number) {
  try {
    const res = await deleteFile(id)
    if (!res.deleted) {
      forceDialog.value = {
        ids: [id],
        message: `文件仍被以下内容引用：${res.references.join('、')}`,
        run: () => deleteFile(id, true),
      }
      return
    }
    window.$message?.success('删除成功')
    if (detail.value?.id === id) detailShow.value = false
    checkedKeys.value = checkedKeys.value.filter((key) => key !== id)
    loadData()
  } catch {
    // 请求拦截器负责即时错误提示。
  }
}

async function handleBatchDelete() {
  if (!checkedKeys.value.length) return
  const ids = [...checkedKeys.value]
  try {
    const res = await deleteFileBatch(ids)
    if (!res.deleted) {
      forceDialog.value = {
        ids,
        message: `所选文件仍被以下内容引用：${res.references.join('、')}`,
        run: () => deleteFileBatch(ids, true),
      }
      return
    }
    window.$message?.success(`已删除 ${ids.length} 个文件`)
    checkedKeys.value = []
    loadData()
  } catch {
    // 请求拦截器负责即时错误提示。
  }
}

async function confirmForceDelete() {
  if (!forceDialog.value) return
  deleting.value = true
  const { ids, run } = forceDialog.value
  try {
    await run()
    window.$message?.success('已强制删除')
    if (detail.value && ids.includes(detail.value.id)) detailShow.value = false
    checkedKeys.value = checkedKeys.value.filter((key) => !ids.includes(key))
    forceDialog.value = null
    pendingDelete.value = null
    loadData()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    deleting.value = false
  }
}

async function confirmDelete() {
  if (!pendingDelete.value) return
  const action = pendingDelete.value
  pendingDelete.value = null
  deleting.value = true
  try {
    await action.run()
  } finally {
    deleting.value = false
  }
}

function viewDetail(row: SysFile) {
  detail.value = row
  detailShow.value = true
}

onMounted(loadData)
</script>

<template>
  <main class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-col gap-1">
      <h1 class="m-0 text-2xl font-semibold text-foreground">文件管理</h1>
      <p class="m-0 text-sm text-muted-foreground">检索上传文件、查看来源并处理仍被内容引用的文件。</p>
    </header>

    <Card class="p-4">
      <form class="grid gap-3 md:grid-cols-2 xl:grid-cols-[minmax(160px,1fr)_minmax(120px,.6fr)_minmax(220px,1fr)_auto]" role="search" @submit.prevent="handleSearch">
        <label class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
          文件名
          <Input v-model="query.originalName" placeholder="原始文件名" />
        </label>
        <label class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
          类型
          <Select v-model="fileTypeValue" :options="typeOptions" aria-label="文件类型" />
        </label>
        <div class="grid min-w-0 grid-cols-2 gap-2">
          <label class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            开始时间
            <Input v-model="startInput" type="datetime-local" aria-label="开始时间" />
          </label>
          <label class="flex min-w-0 flex-col gap-1.5 text-xs font-medium text-muted-foreground">
            结束时间
            <Input v-model="endInput" type="datetime-local" aria-label="结束时间" />
          </label>
        </div>
        <div class="flex flex-wrap items-end gap-2">
          <Button type="submit"><component :is="iconMap.search" class="size-4" aria-hidden="true" />搜索</Button>
          <Button variant="ghost" @click="handleReset">重置</Button>
        </div>
      </form>
    </Card>

    <Card class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-border px-4 py-3">
        <div class="flex items-center gap-3 text-sm text-muted-foreground">
          <span>共 <b class="text-base text-foreground">{{ total }}</b> 条</span>
          <label v-if="!isMobile && tableData.length" class="flex items-center gap-1.5 text-xs">
            <input type="checkbox" :checked="checkedKeys.length > 0 && checkedKeys.length === tableData.length" @change="toggleAll(($event.target as HTMLInputElement).checked)" />
            选择本页
          </label>
        </div>
        <Button variant="destructive" size="sm" :disabled="!checkedKeys.length" @click="askDelete([...checkedKeys], `确认删除选中的 ${checkedKeys.length} 个文件？`, () => handleBatchDelete())">
          <component :is="iconMap.trash" class="size-4" aria-hidden="true" />批量删除<template v-if="checkedKeys.length">（{{ checkedKeys.length }}）</template>
        </Button>
      </div>

      <ErrorState v-if="loadError" class="m-4" @retry="loadData" />
      <div v-else-if="loading" class="space-y-3 p-4" aria-busy="true" aria-label="正在加载文件">
        <Skeleton v-for="row in 5" :key="row" class="h-12 w-full" />
      </div>
      <Empty v-else-if="!tableData.length" class="m-4" title="暂无文件" description="上传文件后将在此管理" />
      <ul v-else-if="isMobile" class="m-0 list-none divide-y divide-border p-0" aria-label="文件列表">
        <li v-for="row in tableData" :key="row.id" class="flex gap-3 p-4">
          <input class="mt-1" type="checkbox" :checked="checkedKeys.includes(row.id)" :aria-label="`选择文件 ${row.originalName || row.id}`" @change="toggleOne(row.id, ($event.target as HTMLInputElement).checked)" />
          <div class="flex size-12 shrink-0 items-center justify-center overflow-hidden rounded-md bg-muted">
            <img v-if="isImage(row.ext)" :src="fileUrl(row.id)" class="size-full object-cover" alt="" />
            <span v-else-if="isAudio(row.ext)" class="text-xs text-muted-foreground">音频</span>
            <span v-else class="text-xs text-muted-foreground">文件</span>
          </div>
          <div class="min-w-0 flex-1">
            <p class="m-0 break-all text-sm font-medium text-foreground">{{ row.originalName || `文件 ${row.id}` }}</p>
            <div class="mt-2 flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted-foreground">
              <Badge :variant="isImage(row.ext) ? 'success' : 'secondary'">{{ (row.ext || '-').toUpperCase() }}</Badge>
              <span>{{ formatSize(row.size) }}</span>
              <span v-if="sourceLabel(row.source)">{{ sourceLabel(row.source) }}</span>
              <span>{{ formatTime(row.createTime) }}</span>
            </div>
            <div class="mt-3 flex flex-wrap gap-1">
              <Button variant="ghost" size="sm" @click="viewDetail(row)"><component :is="iconMap.eye" class="size-4" aria-hidden="true" />查看</Button>
              <Button variant="ghost" size="sm" class="text-destructive" @click="askDelete([row.id], `确认删除「${row.originalName || row.id}」？`, () => handleDelete(row.id))">删除</Button>
            </div>
          </div>
        </li>
      </ul>
      <Table v-else aria-label="文件列表">
        <thead class="bg-secondary/60 text-xs text-muted-foreground">
          <tr>
            <th class="w-10 px-3 py-2.5"><span class="sr-only">选择</span></th>
            <th class="px-3 py-2.5 font-medium">预览</th>
            <th class="px-3 py-2.5 font-medium">文件名</th>
            <th class="px-3 py-2.5 font-medium">类型</th>
            <th class="px-3 py-2.5 font-medium">大小</th>
            <th class="px-3 py-2.5 font-medium">来源</th>
            <th class="px-3 py-2.5 font-medium">上传时间</th>
            <th class="px-3 py-2.5 text-right font-medium">操作</th>
          </tr>
        </thead>
        <tbody class="divide-y divide-border">
          <tr v-for="row in tableData" :key="row.id" class="hover:bg-muted/45">
            <td class="px-3 py-2.5"><input type="checkbox" :checked="checkedKeys.includes(row.id)" :aria-label="`选择文件 ${row.originalName || row.id}`" @change="toggleOne(row.id, ($event.target as HTMLInputElement).checked)" /></td>
            <td class="px-3 py-2.5">
              <img v-if="isImage(row.ext)" :src="fileUrl(row.id)" class="size-10 rounded-sm object-cover" alt="" />
              <span v-else-if="isAudio(row.ext)" class="text-xs text-muted-foreground">音频</span>
              <span v-else class="text-muted-foreground">-</span>
            </td>
            <td class="max-w-56 px-3 py-2.5"><span class="block truncate text-foreground" :title="row.originalName || ''">{{ row.originalName || '-' }}</span></td>
            <td class="px-3 py-2.5"><Badge :variant="isImage(row.ext) ? 'success' : 'secondary'">{{ (row.ext || '-').toUpperCase() }}</Badge></td>
            <td class="whitespace-nowrap px-3 py-2.5 text-muted-foreground">{{ formatSize(row.size) }}</td>
            <td class="whitespace-nowrap px-3 py-2.5 text-muted-foreground">{{ sourceLabel(row.source) || '-' }}</td>
            <td class="whitespace-nowrap px-3 py-2.5 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td>
            <td class="whitespace-nowrap px-3 py-2.5 text-right">
              <Button variant="ghost" size="sm" @click="viewDetail(row)"><component :is="iconMap.eye" class="size-4" aria-hidden="true" />查看</Button>
              <Button variant="ghost" size="sm" class="text-destructive" @click="askDelete([row.id], `确认删除「${row.originalName || row.id}」？`, () => handleDelete(row.id))">删除</Button>
            </td>
          </tr>
        </tbody>
      </Table>
      <TablePagination v-if="!loadError && !loading && tableData.length" :page="pagination.page" :page-size="pagination.pageSize" :total="total" :page-sizes="pagination.pageSizes" @page-change="pagination.onChange" @size-change="pagination.onUpdatePageSize" />
    </Card>

    <Drawer v-model:open="detailShow" title="文件详情" :class="isMobile ? 'w-full border-l-0' : 'sm:w-[560px]'">
      <template v-if="detail">
        <div class="flex min-h-40 items-center justify-center rounded-md bg-muted p-3">
          <img v-if="isImage(detail.ext)" :src="fileUrl(detail.id)" :alt="detail.originalName || ''" class="max-h-[420px] max-w-full rounded-md object-contain" />
          <audio v-else-if="isAudio(detail.ext)" :src="fileUrl(detail.id)" controls class="w-full" />
          <span v-else class="text-sm text-muted-foreground">该文件类型不支持预览</span>
        </div>
        <a class="ui-focus mt-3 inline-flex h-8 items-center gap-2 rounded-sm border border-solid border-border bg-card px-3 text-sm text-foreground hover:bg-muted" :href="fileUrl(detail.id)" :download="detail.originalName || undefined">
          <component :is="iconMap.download" class="size-4" aria-hidden="true" />下载文件
        </a>
        <dl class="mt-4 divide-y divide-border text-sm">
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">ID</dt><dd class="m-0 break-all text-foreground">{{ detail.id }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">文件名</dt><dd class="m-0 break-all text-foreground">{{ detail.originalName || '-' }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">扩展名</dt><dd class="m-0 text-foreground">{{ (detail.ext || '-').toUpperCase() }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">MIME</dt><dd class="m-0 break-all text-foreground">{{ detail.contentType || '-' }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">大小</dt><dd class="m-0 text-foreground">{{ formatSize(detail.size) }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">来源</dt><dd class="m-0 text-foreground">{{ sourceLabel(detail.source) || '-' }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">上传者</dt><dd class="m-0 text-foreground">{{ detail.uploaderName || '-' }}</dd></div>
          <div class="grid grid-cols-[88px_minmax(0,1fr)] gap-3 py-2.5"><dt class="text-muted-foreground">上传时间</dt><dd class="m-0 text-foreground">{{ formatTime(detail.createTime) }}</dd></div>
        </dl>
      </template>
    </Drawer>

    <div v-if="pendingDelete" class="fixed inset-0 z-50 grid place-items-center bg-black/50 p-4" role="dialog" aria-modal="true" aria-labelledby="file-delete-title">
      <div class="w-full max-w-sm rounded-lg border border-solid border-border bg-card p-5 text-card-foreground shadow-ui">
        <h2 id="file-delete-title" class="m-0 text-base font-semibold">删除文件</h2>
        <p class="mb-0 mt-2 text-sm text-muted-foreground">{{ pendingDelete.message }}</p>
        <div class="mt-5 flex justify-end gap-2"><Button variant="ghost" @click="pendingDelete = null">取消</Button><Button variant="destructive" :disabled="deleting" @click="confirmDelete">删除</Button></div>
      </div>
    </div>

    <div v-if="forceDialog" class="fixed inset-0 z-50 grid place-items-center bg-black/50 p-4" role="alertdialog" aria-modal="true" aria-labelledby="file-force-title">
      <div class="w-full max-w-md rounded-lg border border-solid border-border bg-card p-5 text-card-foreground shadow-ui">
        <h2 id="file-force-title" class="m-0 text-base font-semibold">文件被引用</h2>
        <p class="mb-0 mt-2 text-sm text-muted-foreground">{{ forceDialog.message }}。强制删除将使这些位置裂图/失效，确定强删？</p>
        <div class="mt-5 flex justify-end gap-2"><Button variant="ghost" @click="forceDialog = null">取消</Button><Button variant="destructive" :disabled="deleting" @click="confirmForceDelete">强制删除</Button></div>
      </div>
    </div>
  </main>
</template>
