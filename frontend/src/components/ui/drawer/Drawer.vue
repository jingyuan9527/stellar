<script setup lang="ts">
import { DialogClose, DialogContent, DialogOverlay, DialogPortal, DialogRoot, DialogTitle, VisuallyHidden } from 'reka-ui'
import { X } from '@lucide/vue'
import { cn } from '@/lib/utils'

defineOptions({ inheritAttrs: false })

const open = defineModel<boolean | undefined>('open')
const props = withDefaults(
  defineProps<{
    title?: string
    side?: 'left' | 'right'
    class?: string
  }>(),
  { title: '', side: 'right' },
)

const sideClass = {
  left: 'left-0 border-r data-[state=closed]:slide-out-to-left data-[state=open]:slide-in-from-left',
  right: 'right-0 border-l data-[state=closed]:slide-out-to-right data-[state=open]:slide-in-from-right',
}
</script>

<template>
  <DialogRoot v-model:open="open">
    <DialogPortal>
      <DialogOverlay class="fixed inset-0 z-50 bg-black/50 data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 motion-reduce:!animate-none" />
      <DialogContent
        v-bind="$attrs"
        :class="cn('fixed inset-y-0 z-50 flex w-[min(22rem,calc(100%-3rem))] flex-col border-solid border-border/90 bg-card text-card-foreground shadow-ui duration-300 data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:duration-200 data-[state=open]:duration-300 motion-reduce:!animate-none', sideClass[props.side], props.class)"
      >
        <VisuallyHidden v-if="!props.title">
          <DialogTitle>侧边面板</DialogTitle>
        </VisuallyHidden>
        <div v-if="props.title" class="flex items-center justify-between border-b border-border px-5 py-4">
          <DialogTitle class="text-base font-semibold">{{ props.title }}</DialogTitle>
          <DialogClose class="ui-focus rounded-sm p-1 text-muted-foreground hover:bg-muted hover:text-foreground" aria-label="关闭">
            <X class="size-4" />
          </DialogClose>
        </div>
        <div v-if="!props.title" class="absolute right-3 top-3">
          <DialogClose class="ui-focus rounded-sm p-1 text-muted-foreground hover:bg-muted hover:text-foreground" aria-label="关闭">
            <X class="size-4" />
          </DialogClose>
        </div>
        <div class="min-h-0 flex-1 overflow-auto p-5 ui-scrollbar"><slot /></div>
      </DialogContent>
    </DialogPortal>
  </DialogRoot>
</template>
