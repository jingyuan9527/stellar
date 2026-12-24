<script setup lang="ts">
import Empty from '@/components/ui/empty/Empty.vue'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'

interface RankItem {
  id: number
  playerName: string
  score: number
  totalTime: number
  accuracy: number
  createTime: string
}

defineProps<{ items: RankItem[]; emptyText: string }>()
</script>

<template>
  <section class="overflow-hidden rounded-lg border border-solid border-border bg-card text-card-foreground" aria-labelledby="leaderboard-title">
    <div class="flex items-center gap-2 border-b border-solid border-border px-4 py-3">
      <component :is="iconMap.trophy" class="size-4 text-warning" />
      <h2 id="leaderboard-title" class="m-0 text-sm font-semibold">排行榜（前 100）</h2>
    </div>
    <Empty v-if="!items.length" :title="emptyText" class="py-8" />
    <div v-else class="overflow-x-auto">
      <table class="w-full min-w-[620px] border-collapse text-left text-sm">
        <thead class="text-xs text-muted-foreground">
          <tr class="border-b border-solid border-border">
            <th class="w-12 px-4 py-2 font-medium">名次</th>
            <th class="px-3 py-2 font-medium">玩家</th>
            <th class="px-3 py-2 text-right font-medium">得分</th>
            <th class="px-3 py-2 text-right font-medium">用时</th>
            <th class="px-3 py-2 text-right font-medium">正确率</th>
            <th class="px-4 py-2 text-right font-medium">时间</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(item, idx) in items" :key="item.id" class="border-b border-solid border-border last:border-0">
            <td class="px-4 py-2.5 tabular-nums" :class="idx < 3 ? 'font-semibold text-warning' : 'text-muted-foreground'">{{ idx + 1 }}</td>
            <td class="max-w-56 truncate px-3 py-2.5 font-medium">{{ item.playerName }}</td>
            <td class="px-3 py-2.5 text-right font-semibold tabular-nums">{{ item.score }} 分</td>
            <td class="px-3 py-2.5 text-right tabular-nums text-muted-foreground">{{ item.totalTime }}s</td>
            <td class="px-3 py-2.5 text-right tabular-nums text-muted-foreground">{{ item.accuracy.toFixed(1) }}%</td>
            <td class="whitespace-nowrap px-4 py-2.5 text-right text-xs text-muted-foreground">{{ formatTime(item.createTime) }}</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>
