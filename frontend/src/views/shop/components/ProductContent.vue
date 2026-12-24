<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'

const props = defineProps<{
  text?: string | null
  image?: string | null
}>()

const copied = ref(false)
const hasText = computed(() => !!props.text?.trim())
const isLink = computed(() => /^https?:\/\//i.test((props.text || '').trim()))
let copiedTimer: number | null = null

async function copyText() {
  try {
    await navigator.clipboard.writeText(props.text || '')
    copied.value = true
    if (copiedTimer !== null) window.clearTimeout(copiedTimer)
    copiedTimer = window.setTimeout(() => {
      copied.value = false
      copiedTimer = null
    }, 1500)
  } catch {
    copied.value = false
  }
}

onBeforeUnmount(() => {
  if (copiedTimer !== null) window.clearTimeout(copiedTimer)
})
</script>

<template>
  <div v-if="hasText || image" class="flex min-w-0 flex-col gap-2">
    <div v-if="hasText" class="flex min-w-0 items-start gap-2">
      <a
        v-if="isLink"
        :href="(text || '').trim()"
        target="_blank"
        rel="noopener noreferrer"
        class="ui-focus min-w-0 break-all text-sm text-primary underline-offset-4 hover:underline"
      >
        {{ text }}
      </a>
      <span v-else class="min-w-0 break-words text-sm text-foreground">{{ text }}</span>
      <Button
        variant="ghost"
        size="sm"
        class="shrink-0 px-2"
        :aria-label="copied ? '已复制' : '复制内容'"
        @click="copyText"
      >
        {{ copied ? '已复制' : '复制' }}
      </Button>
    </div>
    <img
      v-if="image"
      :src="image"
      alt="商品内容"
      class="h-auto max-h-48 w-full max-w-64 rounded-md border border-solid border-border object-contain"
    />
  </div>
</template>
