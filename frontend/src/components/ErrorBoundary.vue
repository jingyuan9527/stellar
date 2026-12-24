<script setup lang="ts">
import { onErrorCaptured, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { reportClientError } from '@/utils/clientError'
import Button from '@/components/ui/button/Button.vue'

const hasError = ref(false)
const errorMessage = ref('')
const route = useRoute()

watch(() => route.fullPath, () => {
  hasError.value = false
  errorMessage.value = ''
})

onErrorCaptured((err: unknown, _instance: unknown, info: string) => {
  hasError.value = true
  errorMessage.value = err instanceof Error ? err.message : String(err)
  reportClientError({
    message: `[组件边界] ${errorMessage.value}`,
    stack: `${err instanceof Error ? err.stack || '' : String(err)}\ninfo: ${info}`,
    source: 'boundary',
  })
  window.$message?.error('页面渲染出错，已恢复兜底视图')
  return false
})

function reload() {
  location.reload()
}
</script>

<template>
  <div v-if="hasError" class="flex min-h-[60vh] items-center justify-center p-6">
    <section class="max-w-md rounded-xl border border-solid border-border bg-card p-7 text-center shadow-ui" role="alert">
      <h3 class="m-0 text-base font-semibold text-foreground">页面出错了</h3>
      <p class="mb-6 mt-2 break-all text-sm text-muted-foreground">{{ errorMessage }}</p>
      <p class="mb-4 text-xs text-muted-foreground">错误已自动记录，刷新后重试。</p>
      <Button @click="reload">刷新页面</Button>
    </section>
  </div>
  <slot v-else />
</template>
