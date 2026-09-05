<script setup lang="ts">
// 数学游戏排行榜卡：idle / result 两相位共用（仅空态文案不同）
import { NCard, NEmpty, NIcon } from 'naive-ui'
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
  <NCard :bordered="false">
    <template #header>
      <div class="card-header">
        <NIcon><component :is="iconMap.trophy" /></NIcon>
        <span>排行榜（前 100）</span>
      </div>
    </template>
    <NEmpty v-if="!items.length" :description="emptyText" />
    <div v-else class="rank-list">
      <div v-for="(item, idx) in items" :key="item.id" class="rank-item" :style="{ animationDelay: `${idx * 30}ms` }">
        <span class="rank-no" :class="{ top: idx < 3 }">{{ idx + 1 }}</span>
        <span class="rank-name">{{ item.playerName }}</span>
        <span class="rank-score">{{ item.score }} 分</span>
        <span class="rank-time">{{ item.totalTime }}s</span>
        <span class="rank-acc">{{ item.accuracy.toFixed(1) }}%</span>
        <span class="rank-date">{{ formatTime(item.createTime) }}</span>
      </div>
    </div>
  </NCard>
</template>

<style scoped>
.card-header {
  display: flex;
  align-items: center;
  gap: 8px;
}

.rank-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.rank-item {
  display: grid;
  grid-template-columns: 40px minmax(0, 1fr) auto auto auto auto;
  gap: 12px;
  align-items: center;
  padding: 8px 12px;
  border-radius: var(--r-md);
  font-size: var(--fs-sm);
  background: var(--c-fill-2);
  animation: list-in 0.3s ease both;
}
.rank-item:hover { background: var(--c-fill-2); }
.rank-no {
  font-weight: 700;
  text-align: center;
  color: var(--c-text-3);
}
.rank-no.top { color: var(--c-warning-text); }
.rank-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rank-score { color: var(--c-brand); font-weight: 600; }
.rank-time { color: var(--c-text-3); }
.rank-acc { color: var(--c-text-3); }
.rank-date { color: var(--c-text-3); font-size: var(--fs-xs); }
</style>
