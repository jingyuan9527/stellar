<script setup lang="ts">
import { cn } from '@/lib/utils'

const props = defineProps<{ class?: string }>()

defineOptions({ inheritAttrs: false })
</script>

<template>
  <div class="w-full overflow-x-auto ui-scrollbar">
    <table v-bind="$attrs" :class="cn('w-full border-collapse text-left text-sm', props.class)">
      <slot />
    </table>
  </div>
</template>
