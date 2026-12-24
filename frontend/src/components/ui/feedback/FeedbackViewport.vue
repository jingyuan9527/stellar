<script setup lang="ts">
import { CircleCheck, CircleX, Info, TriangleAlert, X } from '@lucide/vue'
import { feedback, feedbackItems, type FeedbackKind } from '@/utils/feedback'

const icons = {
  success: CircleCheck,
  error: CircleX,
  warning: TriangleAlert,
  info: Info,
}

const toneClass: Record<FeedbackKind, string> = {
  success: 'text-success',
  error: 'text-destructive',
  warning: 'text-warning',
  info: 'text-primary',
}
</script>

<template>
  <div
    class="pointer-events-none fixed inset-x-0 top-4 z-[120] flex flex-col items-center gap-2 px-4"
    aria-live="polite"
    aria-atomic="false"
  >
    <TransitionGroup name="ui-feedback">
      <div
        v-for="item in feedbackItems"
        :key="item.id"
        class="pointer-events-auto flex max-w-md items-start gap-2.5 rounded-lg border border-solid border-border/90 bg-popover px-3 py-2.5 text-sm text-popover-foreground shadow-ui"
        :role="item.kind === 'error' ? 'alert' : 'status'"
      >
        <component :is="icons[item.kind]" :class="['mt-0.5 size-4 shrink-0', toneClass[item.kind]]" aria-hidden="true" />
        <span class="min-w-0 flex-1 break-words leading-5">
          {{ item.message }}<span v-if="item.count > 1" class="ml-1 text-xs opacity-70">×{{ item.count }}</span>
        </span>
        <button
          type="button"
          class="ui-focus -mr-1 rounded-sm p-0.5 text-muted-foreground transition-colors duration-ui hover:text-foreground"
          aria-label="关闭提示"
          @click="feedback.remove(item.id)"
        >
          <X class="size-3.5" aria-hidden="true" />
        </button>
      </div>
    </TransitionGroup>
  </div>
</template>

<style scoped>
.ui-feedback-enter-active,
.ui-feedback-leave-active {
  transition: opacity var(--ui-motion) ease, transform var(--ui-motion) ease;
}

.ui-feedback-enter-from,
.ui-feedback-leave-to {
  opacity: 0;
  transform: translateY(-6px);
}

@media (prefers-reduced-motion: reduce) {
  .ui-feedback-enter-active,
  .ui-feedback-leave-active {
    transition: none;
  }
}
</style>
