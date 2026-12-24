<script setup lang="ts">
import { iconMap } from '@/utils/icons'
import Button from '@/components/ui/button/Button.vue'

withDefaults(defineProps<{
  title?: string
  description?: string
  size?: 'small' | 'medium' | 'large'
  showAction?: boolean
  actionText?: string
}>(), {
  title: '这里还什么都没有',
  description: '试着创建第一条内容吧',
  size: 'medium',
  showAction: false,
  actionText: '去创建',
})

const emit = defineEmits<{ action: [] }>()
</script>

<template>
  <div
    class="flex flex-col items-center justify-center gap-3 rounded-lg border border-dashed border-border text-center"
    :class="size === 'small' ? 'px-4 py-6' : 'px-6 py-10'"
  >
    <span
      class="flex items-center justify-center rounded-lg bg-secondary text-muted-foreground"
      :class="size === 'small' ? 'size-9' : 'size-12'"
      aria-hidden="true"
    >
      <component :is="iconMap.grid" :class="size === 'small' ? 'size-4' : 'size-5'" />
    </span>
    <div class="flex flex-col gap-1">
      <p class="m-0 font-medium text-foreground">{{ title }}</p>
      <p class="m-0 text-sm text-muted-foreground">{{ description }}</p>
    </div>
    <Button v-if="showAction" size="sm" @click="emit('action')">
      {{ actionText }}
    </Button>
  </div>
</template>
