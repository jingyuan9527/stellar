<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import { getConchShare } from '@/api/conch'

const route = useRoute()
const data = ref<{ answerText: string; audioUrl: string | null } | null>(null)
const loading = ref(true)
const audioUrl = ref<string | null>(null)

onMounted(async () => {
  const token = route.params.token as string
  try {
    const res = await getConchShare(token)
    data.value = res
    if (res.audioUrl) {
      audioUrl.value = `${import.meta.env.VITE_API_BASE_URL}${res.audioUrl}`
    }
  } catch {
    // 请求拦截器负责即时错误反馈，页面展示失效状态。
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <main class="mx-auto w-full max-w-2xl py-6">
    <article class="rounded-lg border border-solid border-warning/30 bg-card p-6 text-card-foreground sm:p-10">
      <p class="m-0 text-sm font-medium text-muted-foreground">神奇海螺 · 分享</p>
      <p v-if="!data && loading" class="mb-0 mt-8 text-sm text-muted-foreground" role="status">正在寻找回答…</p>
      <div v-else-if="!data" class="mt-8 rounded-md border border-solid border-destructive/30 bg-destructive/10 p-4 text-sm text-destructive" role="alert">
        分享不存在或已失效
      </div>
      <div v-else class="mt-8">
        <p class="m-0 text-sm font-medium text-warning">海螺说</p>
        <p class="mb-0 mt-3 text-3xl font-semibold leading-relaxed sm:text-4xl">{{ data.answerText }}</p>
        <audio v-if="audioUrl" :src="audioUrl" controls class="mt-6 w-full" />
        <Button class="mt-7" variant="outline" @click="$router.push('/game/conch')">去占卜一只</Button>
      </div>
    </article>
  </main>
</template>
