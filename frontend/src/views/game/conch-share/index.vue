<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRoute } from 'vue-router'
import { NCard, NButton, NAlert, useMessage } from 'naive-ui'
import { getConchShare } from '@/api/conch'

const route = useRoute()
const message = useMessage()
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
    message.error('分享不存在或已失效')
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <div class="share-page">
    <NCard title="神奇海螺 · 分享" :bordered="false" class="share-card">
      <NAlert v-if="!data && !loading" type="error" :bordered="false">分享不存在或已失效</NAlert>
      <div v-else-if="data" class="share-body">
        <div class="answer-label">海螺说：</div>
        <div class="answer-text">{{ data.answerText }}</div>
        <audio v-if="audioUrl" :src="audioUrl" controls style="width: 100%; margin-top: 16px" />
        <div class="back">
          <NButton @click="() => $router.push('/game/conch')">去占卜一只</NButton>
        </div>
      </div>
    </NCard>
  </div>
</template>

<style scoped>
.share-page {
  max-width: 640px;
  margin: 0 auto;
}

/* Bento 渐变主卡：分享结果承接核心信息 */
.share-card {
  border-radius: var(--r-2xl);
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
}

.share-card :deep(.n-card-header__title) {
  color: rgba(255, 255, 255, 0.85);
}

.share-body {
  text-align: center;
}
.answer-label {
  font-size: var(--fs-sm);
  color: rgba(255, 255, 255, 0.75);
  margin-bottom: 8px;
}
.answer-text {
  font-size: var(--fs-5xl);
  font-weight: 700;
  color: #fff;
  line-height: 1.4;
}
.back {
  margin-top: 20px;
}
</style>
