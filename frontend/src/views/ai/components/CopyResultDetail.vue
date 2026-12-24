<script setup lang="ts">
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import type { CopyResultData } from '@/types/api'

defineProps<{
  data: CopyResultData
  metaTime?: string
}>()

const emit = defineEmits<{
  copy: [text: string]
  sendCover: [title: string]
}>()

function formatTag(t: string) {
  return t.startsWith('#') ? t : `#${t}`
}
</script>

<template>
  <div class="flex flex-col gap-5">
    <p v-if="metaTime" class="m-0 text-xs text-muted-foreground">{{ metaTime }}</p>

    <section>
      <div class="mb-2 flex items-center justify-between">
        <h3 class="m-0 text-sm font-semibold text-foreground">标题</h3>
        <span class="text-xs text-muted-foreground">{{ data.titles.length }} 个方案</span>
      </div>
      <ul class="m-0 flex list-none flex-col gap-2 p-0">
        <li
          v-for="(title, index) in data.titles"
          :key="index"
          class="flex flex-col gap-3 rounded-lg border border-solid border-border/90 bg-card p-4 sm:flex-row sm:items-start"
        >
          <span class="min-w-0 flex-1 break-words text-sm leading-6 text-foreground">{{ title }}</span>
          <span class="flex flex-shrink-0 flex-wrap gap-2">
            <Button size="sm" variant="ghost" @click="emit('copy', title)">复制</Button>
            <Button size="sm" variant="outline" @click="emit('sendCover', title)">发送到封面</Button>
          </span>
        </li>
      </ul>
    </section>

    <section>
      <div class="mb-2 flex items-center justify-between gap-3">
        <h3 class="m-0 text-sm font-semibold text-foreground">简介</h3>
        <Button size="sm" variant="ghost" @click="emit('copy', data.description)">复制</Button>
      </div>
      <p class="m-0 whitespace-pre-wrap break-words text-sm leading-7 text-muted-foreground">{{ data.description }}</p>
    </section>

    <section>
      <div class="mb-2 flex items-center justify-between gap-3">
        <h3 class="m-0 text-sm font-semibold text-foreground">标签</h3>
        <Button size="sm" variant="ghost" @click="emit('copy', data.tags.map(formatTag).join(' '))">
          复制全部
        </Button>
      </div>
      <div class="flex flex-wrap gap-2">
        <Badge
          v-for="(tag, index) in data.tags"
          :key="index"
          variant="secondary"
          class="cursor-pointer"
          role="button"
          tabindex="0"
          @click="emit('copy', formatTag(tag))"
          @keydown.enter="emit('copy', formatTag(tag))"
        >
          {{ formatTag(tag) }}
        </Badge>
      </div>
    </section>
  </div>
</template>
