<script setup lang="ts">
import { cn } from '@/lib/utils'

const props = withDefaults(
  defineProps<{
    title: string
    description?: string
    eyebrow?: string
    class?: string
  }>(),
  { description: '', eyebrow: '' },
)
</script>

<template>
  <header :class="cn('border-b border-solid border-border pb-5', props.class)">
    <p v-if="props.eyebrow" class="m-0 text-xs font-medium text-primary/70">{{ props.eyebrow }}</p>
    <h1 :class="cn('m-0 text-2xl font-semibold tracking-[-0.035em] text-foreground', props.eyebrow && 'mt-2')">
      {{ props.title }}
    </h1>
    <p v-if="props.description" class="mb-0 mt-2 max-w-2xl text-sm leading-7 text-muted-foreground">
      {{ props.description }}
    </p>
  </header>
</template>
