<script setup lang="ts">
import {
  DialogClose,
  DialogContent,
  DialogOverlay,
  DialogPortal,
  DialogRoot,
  DialogTitle,
  DialogDescription,
  DialogTrigger,
  VisuallyHidden,
} from 'reka-ui'
import { X } from '@lucide/vue'
import { cn } from '@/lib/utils'

const open = defineModel<boolean | undefined>('open')
const props = withDefaults(defineProps<{
  title?: string
  description?: string
  class?: string
  closable?: boolean
  persistent?: boolean
}>(), {
  title: '',
  description: '',
  closable: true,
  persistent: false,
})
</script>

<template>
  <DialogRoot v-model:open="open">
    <DialogTrigger v-if="$slots.trigger" as-child><slot name="trigger" /></DialogTrigger>
    <DialogPortal>
      <DialogOverlay class="fixed inset-0 z-50 bg-black/50 data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 motion-reduce:!animate-none" />
      <div class="pointer-events-none fixed inset-0 z-50 grid place-items-center p-4">
        <DialogContent
          :class="cn('pointer-events-auto relative grid max-h-[calc(100dvh-2rem)] w-full max-w-lg gap-4 overflow-y-auto rounded-lg border border-solid border-border/90 bg-card p-6 text-card-foreground shadow-ui focus:outline-none data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 motion-reduce:!animate-none', props.class)"
          @escape-key-down="props.persistent && $event.preventDefault()"
          @pointer-down-outside="props.persistent && $event.preventDefault()"
        >
          <VisuallyHidden v-if="!props.title">
            <DialogTitle>对话框</DialogTitle>
            <DialogDescription>对话框内容</DialogDescription>
          </VisuallyHidden>
          <div v-if="props.title" class="flex items-start justify-between gap-4">
            <div>
              <DialogTitle class="text-base font-semibold">{{ props.title }}</DialogTitle>
              <DialogDescription v-if="props.description" class="mt-1 text-sm text-muted-foreground">
                {{ props.description }}
              </DialogDescription>
            </div>
            <DialogClose v-if="props.closable" class="ui-focus rounded-sm p-1 text-muted-foreground transition-colors hover:bg-muted hover:text-foreground motion-reduce:transition-none" aria-label="关闭">
              <X class="size-4" />
            </DialogClose>
          </div>
          <slot />
          <footer v-if="$slots.footer" class="flex justify-end gap-2"><slot name="footer" /></footer>
        </DialogContent>
      </div>
    </DialogPortal>
  </DialogRoot>
</template>
