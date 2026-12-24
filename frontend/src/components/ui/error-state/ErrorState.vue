<script setup lang="ts">
import { RotateCw } from '@lucide/vue'
import Button from '../button/Button.vue'

withDefaults(defineProps<{ title?: string; description?: string }>(), {
  title: '加载失败',
  description: '内容暂时无法显示，请稍后重试。',
})

const emit = defineEmits<{ retry: [] }>()
</script>

<template>
  <div class="flex flex-col items-center justify-center gap-3 rounded-lg border border-solid border-border bg-card/50 px-6 py-10 text-center">
    <div>
      <p class="font-medium text-foreground">{{ title }}</p>
      <p class="mt-1 text-sm text-muted-foreground">{{ description }}</p>
    </div>
    <Button variant="outline" @click="emit('retry')">
      <RotateCw class="size-4" />
      重试
    </Button>
  </div>
</template>
