<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { captureInbox } from '@/api/inbox'
import { iconMap } from '@/utils/icons'
import { useAuthStore } from '@/store/auth'

const authStore = useAuthStore()
const show = ref(false)
const content = ref('')
const submitting = ref(false)
const textareaHost = ref<HTMLElement | null>(null)

watch(show, async (visible) => {
  if (!visible) return
  await nextTick()
  textareaHost.value?.querySelector('textarea')?.focus()
})

function toggle() {
  if (!authStore.isAdmin) return
  show.value = !show.value
}

function onGlobalKeydown(event: KeyboardEvent) {
  if (
    event.altKey &&
    !event.ctrlKey &&
    !event.metaKey &&
    !event.shiftKey &&
    (event.key === 'i' || event.key === 'I')
  ) {
    event.preventDefault()
    toggle()
  }
}

onMounted(() => window.addEventListener('keydown', onGlobalKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onGlobalKeydown))

function onInputKeydown(event: KeyboardEvent) {
  if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) {
    event.preventDefault()
    handleSubmit()
  }
}

async function handleSubmit() {
  const text = content.value.trim()
  if (!text) {
    window.$message?.warning('请输入要丢入的内容')
    return
  }
  submitting.value = true
  try {
    await captureInbox({ content: text })
    window.$message?.success('已丢入收集箱，AI 整理中')
    content.value = ''
    show.value = false
    window.dispatchEvent(new CustomEvent('inbox:captured'))
  } catch {
    // 请求拦截器负责展示错误，弹窗保持打开便于重试。
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <Dialog v-model:open="show" title="快速丢入收集箱" description="随手记录后，由 AI 整理进收集箱。">
    <div class="flex flex-col gap-4">
      <div ref="textareaHost">
        <Textarea
          v-model="content"
          class="min-h-32 resize-y"
          placeholder="随手丢点什么：GitHub 地址 / 网址 / 一段灵感…"
          aria-label="要丢入收集箱的内容"
          @keydown="onInputKeydown"
        />
      </div>
      <p class="m-0 rounded-md bg-secondary/70 px-3 py-2 text-xs leading-5 text-muted-foreground">
        AI 自动解析意图并整理，稍后在收集箱「待审核」确认推送 Memos。
      </p>
      <div class="flex justify-end gap-2">
        <Button variant="ghost" @click="show = false">取消</Button>
        <Button :disabled="submitting" @click="handleSubmit">
          <component :is="iconMap.add" class="size-4" />
          {{ submitting ? '提交中...' : '丢入' }}
        </Button>
      </div>
    </div>
  </Dialog>
</template>
