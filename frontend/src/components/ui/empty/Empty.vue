<script setup lang="ts">
import { cn } from '@/lib/utils'

const props = defineProps<{ title?: string; description?: string; class?: string }>()
</script>

<template>
  <div :class="cn('flex flex-col items-center justify-center gap-2 rounded-lg border border-dashed border-border bg-card/40 px-6 py-10 text-center', props.class)">
    <slot>
      <p class="font-medium text-foreground">{{ props.title || '暂无内容' }}</p>
      <p v-if="props.description" class="text-sm text-muted-foreground">{{ props.description }}</p>
    </slot>
  </div>
</template>
