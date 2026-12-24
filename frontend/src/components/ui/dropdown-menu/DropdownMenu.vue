<script setup lang="ts">
import { DropdownMenuContent, DropdownMenuItem, DropdownMenuLabel, DropdownMenuPortal, DropdownMenuRoot, DropdownMenuSeparator, DropdownMenuTrigger } from 'reka-ui'
import { cn } from '@/lib/utils'

export interface MenuItem {
  label: string
  value?: string
  disabled?: boolean
  danger?: boolean
  separator?: boolean
}

const props = defineProps<{ items: MenuItem[]; label?: string; align?: 'start' | 'center' | 'end'; class?: string }>()
const emit = defineEmits<{ select: [item: MenuItem] }>()
</script>

<template>
  <DropdownMenuRoot>
    <DropdownMenuTrigger as-child><slot name="trigger" /></DropdownMenuTrigger>
    <DropdownMenuPortal>
      <DropdownMenuContent
        :align="props.align || 'start'"
        :side-offset="6"
        :class="cn('z-50 min-w-40 rounded-lg border border-solid border-border/90 bg-popover p-1 text-popover-foreground shadow-ui data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 motion-reduce:!animate-none', props.class)"
      >
        <DropdownMenuLabel v-if="props.label" class="px-2 py-1.5 text-xs text-muted-foreground">{{ props.label }}</DropdownMenuLabel>
        <template v-for="(item, index) in props.items" :key="`${item.label}-${index}`">
          <DropdownMenuSeparator v-if="item.separator" class="-mx-1 my-1 h-px bg-border" />
          <DropdownMenuItem
            :disabled="item.disabled"
            :class="cn('flex cursor-default select-none items-center rounded-sm px-2 py-1.5 text-sm outline-none data-[highlighted]:bg-muted data-[disabled]:pointer-events-none data-[disabled]:opacity-50', item.danger && 'text-destructive')"
            @select="emit('select', item)"
          >
            {{ item.label }}
          </DropdownMenuItem>
        </template>
      </DropdownMenuContent>
    </DropdownMenuPortal>
  </DropdownMenuRoot>
</template>
