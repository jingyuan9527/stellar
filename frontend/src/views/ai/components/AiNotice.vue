<script setup lang="ts">
import Button from '@/components/ui/button/Button.vue'
import { iconMap } from '@/utils/icons'
import type { NoticeTone } from './aiNotice'

withDefaults(defineProps<{
  message?: string
  tone?: NoticeTone
}>(), {
  message: '',
  tone: 'neutral',
})

const emit = defineEmits<{ dismiss: [] }>()

const tones: Record<NoticeTone, string> = {
  neutral: 'border-border/90 bg-secondary/50 text-muted-foreground',
  success: 'border-success/30 bg-success/10 text-success',
  warning: 'border-warning/30 bg-warning/10 text-warning',
  error: 'border-destructive/30 bg-destructive/10 text-destructive',
}
</script>

<template>
  <div
    v-if="message"
    class="flex items-start justify-between gap-3 rounded-md border border-solid px-3.5 py-2.5 text-sm leading-6"
    :class="tones[tone]"
    role="status"
  >
    <span class="min-w-0 break-words">{{ message }}</span>
    <Button
      variant="ghost"
      size="icon"
      class="size-6 flex-shrink-0 border-0 text-current hover:bg-current/10"
      aria-label="关闭提示"
      @click="emit('dismiss')"
    >
      <component :is="iconMap.close" class="size-3.5" />
    </Button>
  </div>
</template>
