<script setup lang="ts">
import { cn } from '@/lib/utils'

const props = withDefaults(
  defineProps<{
    variant?: 'default' | 'secondary' | 'outline' | 'success' | 'warning' | 'destructive'
    class?: string
  }>(),
  { variant: 'default' },
)

const variants = {
  default: 'border-transparent bg-primary text-primary-foreground',
  secondary: 'border-transparent bg-secondary text-secondary-foreground',
  outline: 'border-border text-foreground',
  success: 'border-transparent bg-success/15 text-success',
  warning: 'border-transparent bg-warning/15 text-warning',
  destructive: 'border-transparent bg-destructive/15 text-destructive',
}
</script>

<template>
  <span :class="cn('inline-flex items-center rounded-md border border-solid px-2 py-0.5 text-xs font-medium', variants[props.variant], props.class)">
    <slot />
  </span>
</template>
