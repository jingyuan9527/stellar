<script setup lang="ts">
import { computed } from 'vue'
import { Check, ChevronDown, X } from '@lucide/vue'
import { SelectContent, SelectItem, SelectItemIndicator, SelectPortal, SelectRoot, SelectTrigger, SelectValue, SelectViewport } from 'reka-ui'
import { cn } from '@/lib/utils'

const CLEAR_VALUE = '__stellar_select_clear__'

export interface SelectOption {
  label: string
  value: string
  disabled?: boolean
}

const model = defineModel<string | undefined>()
const props = withDefaults(
  defineProps<{
    options: SelectOption[]
    placeholder?: string
    triggerLabel?: string
    class?: string
    clearable?: boolean
  }>(),
  { placeholder: '请选择', clearable: false },
)

const selection = computed<string | undefined>({
  get: () => model.value,
  set: (value) => {
    model.value = value === CLEAR_VALUE ? undefined : value
  },
})
const selectedLabel = computed(() => {
  if (model.value === undefined) return ''
  return props.options.find((option) => option.value === model.value)?.label || ''
})
</script>

<template>
  <SelectRoot v-model="selection">
    <SelectTrigger
      :class="cn('ui-focus flex h-9 w-full items-center justify-between gap-2 rounded-md border border-solid border-input bg-card px-3 text-sm text-foreground shadow-sm hover:border-primary/35 disabled:cursor-not-allowed disabled:opacity-50', props.class)"
      :aria-label="props.triggerLabel || props.placeholder"
    >
      <SelectValue :placeholder="props.placeholder">{{ selectedLabel }}</SelectValue>
      <ChevronDown class="size-4 shrink-0 text-muted-foreground" />
    </SelectTrigger>
    <SelectPortal>
      <SelectContent
        position="popper"
        :side-offset="6"
        class="z-50 max-h-80 min-w-[var(--reka-select-trigger-width)] overflow-hidden rounded-md border border-solid border-border bg-popover p-1 text-popover-foreground shadow-ui data-[state=open]:animate-in data-[state=closed]:animate-out data-[state=closed]:fade-out-0 data-[state=open]:fade-in-0 data-[state=closed]:zoom-out-95 data-[state=open]:zoom-in-95 motion-reduce:!animate-none"
      >
        <SelectViewport>
          <SelectItem
            v-if="props.clearable && model !== undefined"
            :value="CLEAR_VALUE"
            class="relative flex cursor-default select-none items-center gap-2 rounded-sm py-2 pl-3 text-sm text-muted-foreground outline-none data-[highlighted]:bg-muted data-[highlighted]:text-foreground"
          >
            <X class="size-3.5" aria-hidden="true" />
            清除选择
          </SelectItem>
          <div v-if="props.clearable && model !== undefined" class="my-1 h-px bg-border" role="presentation" />
          <SelectItem
            v-for="option in props.options"
            :key="option.value"
            :value="option.value"
            :disabled="option.disabled"
            class="relative flex cursor-default select-none items-center rounded-sm py-2 pl-3 pr-8 text-sm outline-none data-[highlighted]:bg-muted data-[disabled]:pointer-events-none data-[disabled]:opacity-50"
          >
            {{ option.label }}
            <SelectItemIndicator class="absolute right-2"><Check class="size-4" /></SelectItemIndicator>
          </SelectItem>
        </SelectViewport>
      </SelectContent>
    </SelectPortal>
  </SelectRoot>
</template>
