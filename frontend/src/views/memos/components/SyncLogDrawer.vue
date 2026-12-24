<script setup lang="ts">
// 同步记录独立展示，打开时拉取，分页状态留在本抽屉内。
import { ref, watch } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Button from '@/components/ui/button/Button.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Table from '@/components/ui/table/Table.vue'
import { getMemosSyncLogPage } from '@/api/memos'
import type { MemosSyncLog } from '@/types/api'
import { formatTime } from '@/utils/format'
import { formatDuration, syncStatusMeta, syncTriggerLabel } from '../memosSyncFormat'

const show = defineModel<boolean>('show', { default: false })
const props = defineProps<{ width?: number | string }>()

const logs = ref<MemosSyncLog[]>([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)
const query = { pageNum: 1, pageSize: 10 }

async function loadLogs() {
  loading.value = true
  try {
    const result = await getMemosSyncLogPage(query)
    logs.value = result.records
    total.value = result.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function changePage(page: number) {
  query.pageNum = page
  loadLogs()
}

function badgeVariant(status: string): 'success' | 'warning' | 'destructive' | 'secondary' {
  const type = syncStatusMeta[status]?.type
  if (type === 'error') return 'destructive'
  if (type === 'default') return 'secondary'
  return type ?? 'secondary'
}

watch(show, (value) => {
  if (value) loadLogs()
})
</script>

<template>
  <Drawer
    v-model:open="show"
    title="同步状态记录（最近 3 天）"
    :class="props.width ? '' : 'w-[min(720px,100vw)] max-w-[100vw]'"
    :style="props.width ? { width: typeof props.width === 'number' ? `${props.width}px` : props.width } : undefined"
  >
    <div class="space-y-3">
      <p class="m-0 rounded-lg border border-solid border-border bg-accent/35 px-3 py-2 text-sm leading-6 text-muted-foreground">
        定时任务每 4 小时整点触发；手动「立即同步」同样记录。共
        <strong class="text-foreground">{{ total }}</strong> 条（3 天前自动清理）。
      </p>

      <ErrorState v-if="loadError" @retry="loadLogs" />
      <div v-else class="overflow-hidden rounded-xl border border-solid border-border bg-card">
        <div v-if="loading && !logs.length" class="space-y-2 p-4">
          <Skeleton v-for="item in 5" :key="item" class="h-8 w-full" />
        </div>
        <Empty
          v-else-if="!logs.length"
          title="暂无同步记录"
          description="完成一次同步后可在这里查看结果。"
        />
        <template v-else>
          <Table class="min-w-[720px]">
            <thead class="bg-muted/50 text-xs text-muted-foreground">
              <tr>
                <th class="px-3 py-2 font-medium">时间</th>
                <th class="px-3 py-2 font-medium">触发</th>
                <th class="px-3 py-2 font-medium">状态</th>
                <th class="px-3 py-2 text-right font-medium">新增</th>
                <th class="px-3 py-2 text-right font-medium">更新</th>
                <th class="px-3 py-2 text-right font-medium">标记删除</th>
                <th class="px-3 py-2 text-right font-medium">失败</th>
                <th class="px-3 py-2 text-right font-medium">耗时</th>
                <th class="px-3 py-2 font-medium">详情</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="row in logs"
                :key="row.id"
                class="border-t border-solid border-border text-foreground"
              >
                <td class="whitespace-nowrap px-3 py-2.5 text-xs text-muted-foreground">
                  {{ formatTime(row.createTime) }}
                </td>
                <td class="px-3 py-2.5">{{ syncTriggerLabel[row.triggerType] ?? row.triggerType }}</td>
                <td class="px-3 py-2.5">
                  <Badge :variant="badgeVariant(row.status)">
                    {{ syncStatusMeta[row.status]?.label ?? row.status }}
                  </Badge>
                </td>
                <td class="px-3 py-2.5 text-right tabular-nums">{{ row.created }}</td>
                <td class="px-3 py-2.5 text-right tabular-nums">{{ row.updated }}</td>
                <td class="px-3 py-2.5 text-right tabular-nums">{{ row.markedDeleted }}</td>
                <td
                  class="px-3 py-2.5 text-right tabular-nums"
                  :class="row.errors > 0 ? 'font-medium text-destructive' : ''"
                >
                  {{ row.errors }}
                </td>
                <td class="whitespace-nowrap px-3 py-2.5 text-right tabular-nums">
                  {{ formatDuration(row.durationMs) }}
                </td>
                <td class="max-w-60 px-3 py-2.5 text-muted-foreground">
                  <span class="block truncate" :title="row.errorMessage || undefined">
                    {{ row.errorMessage || '-' }}
                  </span>
                </td>
              </tr>
            </tbody>
          </Table>
          <footer class="flex items-center justify-between gap-3 border-t border-solid border-border px-4 py-3">
            <span class="text-xs text-muted-foreground">
              第 {{ query.pageNum }} / {{ Math.max(1, Math.ceil(total / query.pageSize)) }} 页
            </span>
            <div class="flex gap-1">
              <Button
                variant="ghost"
                size="sm"
                :disabled="query.pageNum <= 1"
                @click="changePage(query.pageNum - 1)"
              >
                上一页
              </Button>
              <Button
                variant="ghost"
                size="sm"
                :disabled="query.pageNum >= Math.ceil(total / query.pageSize)"
                @click="changePage(query.pageNum + 1)"
              >
                下一页
              </Button>
            </div>
          </footer>
        </template>
      </div>
    </div>
  </Drawer>
</template>
