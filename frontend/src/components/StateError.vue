<script setup lang="ts">
import ErrorState from '@/components/ui/error-state/ErrorState.vue'

withDefaults(defineProps<{ title?: string; description?: string }>(), {
  title: '加载失败',
  description: '数据暂时未能取回，请稍后重试。',
})

const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <div role="alert">
    <ErrorState :title="title" :description="description" @retry="emit('retry')" />
  </div>
</template>
