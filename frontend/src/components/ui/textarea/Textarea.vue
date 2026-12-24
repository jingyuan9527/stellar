<script setup lang="ts">
import { ref } from 'vue'
import { cn } from '@/lib/utils'

defineOptions({ inheritAttrs: false })

const model = defineModel<string | undefined>()
const props = defineProps<{ class?: string }>()
const textareaRef = ref<HTMLTextAreaElement | null>(null)

defineExpose({
  focus: (options?: FocusOptions) => textareaRef.value?.focus(options),
  blur: () => textareaRef.value?.blur(),
  select: () => textareaRef.value?.select(),
})
</script>

<template>
  <textarea
    ref="textareaRef"
    v-bind="$attrs"
    v-model="model"
    :class="cn('ui-focus flex min-h-20 w-full rounded-md border border-solid border-input bg-card px-3 py-2 text-sm text-foreground shadow-sm placeholder:text-muted-foreground/80 hover:border-primary/35 disabled:cursor-not-allowed disabled:opacity-50', props.class)"
  />
</template>
