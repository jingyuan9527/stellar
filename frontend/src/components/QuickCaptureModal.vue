<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { NModal, NInput, NButton, NIcon, useMessage } from 'naive-ui'
import { captureInbox } from '@/api/inbox'
import { iconMap } from '@/utils/icons'
import { useAuthStore } from '@/store/auth'

/**
 * 全局快速丢入弹窗：任意页面 Alt+I 唤起，随时记录灵感。
 * 仅管理员可用（收集箱整模块 @AdminOnly）。
 */
const authStore = useAuthStore()
const message = useMessage()

const show = ref(false)
const content = ref('')
const submitting = ref(false)
const inputRef = ref<InstanceType<typeof NInput> | null>(null)

watch(show, async (v) => {
  if (v) {
    await nextTick()
    inputRef.value?.focus()
  }
})

function toggle() {
  if (!authStore.isAdmin) return
  show.value = !show.value
}

function onGlobalKeydown(e: KeyboardEvent) {
  // 仅响应纯 Alt+I（Ctrl+Shift+I 是浏览器 DevTools，带其他修饰键不拦截）
  if (e.altKey && !e.ctrlKey && !e.metaKey && !e.shiftKey && (e.key === 'i' || e.key === 'I')) {
    e.preventDefault()
    toggle()
  }
}

onMounted(() => window.addEventListener('keydown', onGlobalKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onGlobalKeydown))

function onInputKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) {
    e.preventDefault()
    handleSubmit()
  }
}

async function handleSubmit() {
  const text = content.value.trim()
  if (!text) {
    message.warning('请输入要丢入的内容')
    return
  }
  submitting.value = true
  try {
    await captureInbox({ content: text })
    message.success('已丢入收集箱，AI 整理中')
    content.value = ''
    show.value = false
    // 收集箱页监听此事件即时刷新列表
    window.dispatchEvent(new CustomEvent('inbox:captured'))
  } catch {
    // 拦截器已提示，弹窗保持打开便于重试
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="快速丢入收集箱"
    :bordered="false"
    style="width: min(92vw, 560px)"
  >
    <div class="quick-capture">
      <NInput
        ref="inputRef"
        v-model:value="content"
        type="textarea"
        :autosize="{ minRows: 3, maxRows: 10 }"
        placeholder="随手丢点什么：GitHub 地址 / 网址 / 一段灵感…（Ctrl + Enter 快速丢入，Alt + I 关闭）"
        @keydown="onInputKeydown"
      />
      <div class="actions">
        <span class="tip">AI 自动解析意图并整理，稍后在收集箱「待审核」确认推送 Memos</span>
        <NButton type="primary" :loading="submitting" @click="handleSubmit">
          <template #icon><NIcon><component :is="iconMap.add" /></NIcon></template>
          丢入
        </NButton>
      </div>
    </div>
  </NModal>
</template>

<style scoped>
.quick-capture {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}
.actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-2);
}
.tip {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}
</style>
