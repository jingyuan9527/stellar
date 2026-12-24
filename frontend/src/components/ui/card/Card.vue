<script setup lang="ts">
import { cn } from '@/lib/utils'

const props = defineProps<{ class?: string }>()
</script>

<template>
  <div :class="cn('rounded-lg border border-solid border-border/90 bg-card text-card-foreground shadow-ui', props.class)">
    <slot />
  </div>
</template>
