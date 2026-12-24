<script setup lang="ts">
const model = defineModel<boolean>({ required: true })
defineProps<{ label: string }>()
</script>

<template>
  <label class="flex cursor-pointer items-center justify-between gap-3 text-sm">
    <span class="font-medium text-foreground">{{ label }}</span>
    <input v-model="model" type="checkbox" role="switch" class="size-4 accent-primary" />
  </label>
</template>
