<script setup lang="ts">
defineProps<{
  id: string
  label: string
  error?: string
  optional?: boolean
}>()
</script>

<template>
  <div class="flex flex-col gap-1.5">
    <label :for="id" class="flex items-baseline justify-between text-sm font-medium text-foreground">
      {{ label }}
      <span v-if="optional" class="text-xs font-normal text-muted-foreground">选填</span>
    </label>
    <slot />
    <p v-if="error" :id="`${id}-error`" class="m-0 text-xs text-destructive" role="alert">
      {{ error }}
    </p>
  </div>
</template>
