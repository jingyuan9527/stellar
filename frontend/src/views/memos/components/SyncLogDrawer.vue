<script setup lang="ts">
// 同步状态记录抽屉：明细独立展示，不挤占笔记列表。打开时自拉数据，分页自持。
import { h, ref, watch } from 'vue'
import { NAlert, NDataTable, NDrawer, NDrawerContent, NTag } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { getMemosSyncLogPage } from '@/api/memos'
import type { MemosSyncLog } from '@/types/api'
import { formatTime } from '@/utils/format'
import StateError from '@/components/StateError.vue'
import { usePagedTable } from '@/composables/usePagedTable'
import { formatDuration, syncStatusMeta, syncTriggerLabel } from '../memosSyncFormat'

const show = defineModel<boolean>('show', { default: false })

const props = defineProps<{ width?: number | string }>()

const logs = ref<MemosSyncLog[]>([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)
const query = { pageNum: 1, pageSize: 10 }
const pagination = usePagedTable(loadLogs, { query, showSizePicker: false })

const columns: DataTableColumns<MemosSyncLog> = [
  { title: '时间', key: 'createTime', width: 160, render: (row) => formatTime(row.createTime) },
  {
    title: '触发', key: 'triggerType', width: 70,
    render: (row) => syncTriggerLabel[row.triggerType] ?? row.triggerType,
  },
  {
    title: '状态', key: 'status', width: 100,
    render: (row) => {
      const meta = syncStatusMeta[row.status] ?? { type: 'default' as const, label: row.status }
      return h(NTag, { size: 'small', type: meta.type }, { default: () => meta.label })
    },
  },
  { title: '新增', key: 'created', width: 55 },
  { title: '更新', key: 'updated', width: 55 },
  { title: '标记删除', key: 'markedDeleted', width: 70 },
  { title: '失败', key: 'errors', width: 55 },
  { title: '耗时', key: 'durationMs', width: 80, render: (row) => formatDuration(row.durationMs) },
  {
    title: '详情', key: 'errorMessage', minWidth: 140, ellipsis: { tooltip: true },
    render: (row) => row.errorMessage || '-',
  },
]

async function loadLogs() {
  loading.value = true
  try {
    const r = await getMemosSyncLogPage(query)
    logs.value = r.records
    total.value = r.total
    pagination.itemCount = r.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

watch(show, (v) => {
  if (v) loadLogs()
})
</script>

<template>
  <NDrawer :show="show" :width="props.width ?? 660" @update:show="(v: boolean) => (show = v)">
    <NDrawerContent title="同步状态记录（最近 3 天）" :native-scrollbar="false" closable>
      <NAlert type="info" :bordered="false" class="sync-log-hint">
        定时任务每 4 小时整点触发；手动「立即同步」同样记录。共 <b>{{ total }}</b> 条（3 天前自动清理）。
      </NAlert>
      <StateError v-if="loadError" @retry="loadLogs" />
      <NDataTable v-else :columns="columns" :data="logs" :loading="loading" :pagination="pagination"
        size="small" :scroll-x="760" striped />
    </NDrawerContent>
  </NDrawer>
</template>

<style scoped>
.sync-log-hint {
  margin-bottom: 12px;
}
</style>
