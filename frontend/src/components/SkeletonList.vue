<script setup lang="ts">
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'

withDefaults(defineProps<{ rows?: number; height?: string }>(), {
  rows: 4,
  height: '72px',
})
</script>

<template>
  <div class="flex flex-col gap-3 py-2" role="status" aria-label="加载中">
    <Skeleton v-for="i in rows" :key="i" :style="{ height }" />
  </div>
</template>
