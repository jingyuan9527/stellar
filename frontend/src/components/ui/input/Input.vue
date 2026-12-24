<script setup lang="ts">
import { ref } from 'vue'
import { cn } from '@/lib/utils'

defineOptions({ inheritAttrs: false })

const model = defineModel<string | number | undefined>()
const props = defineProps<{ class?: string }>()
const inputRef = ref<HTMLInputElement | null>(null)

defineExpose({
  focus: (options?: FocusOptions) => inputRef.value?.focus(options),
  blur: () => inputRef.value?.blur(),
  select: () => inputRef.value?.select(),
})
</script>

<template>
  <input
    ref="inputRef"
    v-bind="$attrs"
    v-model="model"
    :class="cn('ui-focus flex h-9 w-full rounded-md border border-solid border-input bg-card px-3 py-1 text-sm text-foreground shadow-sm placeholder:text-muted-foreground/80 hover:border-primary/35 disabled:cursor-not-allowed disabled:opacity-50', props.class)"
  />
</template>
