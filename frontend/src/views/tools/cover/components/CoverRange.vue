<script setup lang="ts">
const model = defineModel<number>({ required: true })
const props = withDefaults(defineProps<{
  label: string
  min: number
  max: number
  step?: number
  valueText?: string
}>(), { step: 1 })
</script>

<template>
  <label class="flex flex-col gap-2 text-sm">
    <span class="flex items-baseline justify-between gap-3 font-medium text-foreground">
      <span>{{ props.label }}</span>
      <span class="text-xs tabular-nums text-muted-foreground">{{ props.valueText ?? model }}</span>
    </span>
    <input
      v-model.number="model"
      type="range"
      class="h-5 w-full cursor-pointer accent-primary disabled:cursor-not-allowed disabled:opacity-50"
      :min="props.min"
      :max="props.max"
      :step="props.step"
    />
  </label>
</template>
