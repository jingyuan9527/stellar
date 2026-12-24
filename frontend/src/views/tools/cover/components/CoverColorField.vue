<script setup lang="ts">
import { computed } from 'vue'
import Input from '@/components/ui/input/Input.vue'

const model = defineModel<string>({ required: true })
defineProps<{ label: string }>()

const normalized = computed({
  get: () => model.value,
  set: (value: string | number | undefined) => {
    if (typeof value === 'string' && /^#[0-9a-f]{6}$/i.test(value)) model.value = value.toLowerCase()
  },
})
</script>

<template>
  <label class="flex flex-col gap-2 text-sm">
    <span class="font-medium text-foreground">{{ label }}</span>
    <span class="flex items-center gap-2">
      <input
        v-model="model"
        type="color"
        class="size-9 shrink-0 cursor-pointer rounded-md border border-solid border-input bg-card p-1"
        :aria-label="`${label}颜色选择器`"
      />
      <Input v-model="normalized" class="font-mono" maxlength="7" :aria-label="`${label}十六进制值`" />
    </span>
  </label>
</template>
