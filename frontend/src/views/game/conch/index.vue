<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { NCard, NSpace, NButton, NInput, NIcon, NAlert, NTag, NGrid, NGridItem, useMessage } from 'naive-ui'
import BrandEmpty from '@/components/BrandEmpty.vue'
import { iconMap } from '@/utils/icons'
import { askConch, favoriteConch, createConchShare, getMyFavorites, unfavoriteConch } from '@/api/conch'
import type { ConchAskResult } from '@/types/api'
import type { ConchFavorite } from '@/api/conch'
import { useAuthStore } from '@/store/auth'

const message = useMessage()
const authStore = useAuthStore()

const question = ref('')
const asking = ref(false)
const result = ref<ConchAskResult | null>(null)
const audioUrl = ref<string | null>(null)
const audioRef = ref<HTMLAudioElement | null>(null)

const myFavorites = ref<ConchFavorite[]>([])

// 使用说明（登录/游客两个分支共用一份文案，避免双份维护）
const conchTips = [
  '神奇海螺是海绵宝宝里的占卜道具，像神奇八号球：问问题，拉绳，随机得到一句预设回答。',
  '本站海螺由 AI 理解你的问题语义，从预设回答里挑出最贴切的几条，再随机选一条回答你。',
  '回答的语音由管理员预先上传，提问后自动播放，同时展示文字。',
  '对游客开放，按 IP 单日限 10 次。管理员可在"游戏 → 海螺管理"维护回答库。',
]

const canAsk = computed(() => question.value.trim().length > 0 && !asking.value)

function revokeAudioUrl() {
  audioUrl.value = null
}

async function handleAsk() {
  if (!canAsk.value) return
  revokeAudioUrl()
  result.value = null
  asking.value = true
  try {
    const res = await askConch(question.value.trim())
    result.value = res
    // 直接用 src 请求音频（浏览器原生 + 走缓存），省 axios blob 开销
    audioUrl.value = `${import.meta.env.VITE_API_BASE_URL}${res.audioUrl}`
    await nextTick()
    audioRef.value?.play().catch(() => {})
  } catch {
    // 错误已由拦截器提示
  } finally {
    asking.value = false
  }
}

function handleClear() {
  question.value = ''
  result.value = null
  revokeAudioUrl()
}

async function onFavorite() {
  if (!result.value) return
  try {
    await favoriteConch(result.value.answerId)
    message.success('已收藏')
    // 收藏成功即刷新「我的收藏」，避免列表停留旧数据
    await loadMyFavorites()
  } catch {
    // 错误已由拦截器提示
  }
}

async function onShare() {
  if (!result.value) return
  try {
    const token = await createConchShare(result.value.answerId)
    const link = `${location.origin}/game/conch/share/${token}`
    await navigator.clipboard.writeText(link)
    message.success('分享链接已复制到剪贴板')
  } catch {
    // 错误已由拦截器提示
  }
}

async function removeFav(f: ConchFavorite) {
  try {
    await unfavoriteConch(f.answerId)
    myFavorites.value = myFavorites.value.filter((x) => x.id !== f.id)
    message.success('已取消收藏')
  } catch {
    // 错误已由拦截器提示
  }
}

function playFav(f: ConchFavorite) {
  if (f.audioUrl) {
    new Audio(`${import.meta.env.VITE_API_BASE_URL}${f.audioUrl}`).play().catch(() => {})
  }
}

async function loadMyFavorites() {
  if (!authStore.isLogin) return
  try {
    const res = await getMyFavorites(1, 50)
    myFavorites.value = res.records
  } catch {
    // 错误已由拦截器提示
  }
}

onMounted(loadMyFavorites)
onBeforeUnmount(() => {
  revokeAudioUrl()
})
</script>

<template>
  <div class="conch-page">
    <NCard title="神奇海螺" :bordered="false">
      <template #header-extra>
        <NTag size="small" type="warning" round :bordered="false">🐚 占卜</NTag>
      </template>
      <NSpace vertical :size="20">
        <NAlert type="info" :bordered="false">
          神奇海螺会倾听你的问题，从预设回答中选出最贴切的一条回答你。拉动绳子，等待海螺的启示。
        </NAlert>

        <div class="conch-stage">
          <div class="conch-shell" :class="{ shaking: asking }">🐚</div>
          <Transition name="answer-fade">
            <div v-if="result && !asking" class="conch-answer">
              <div class="answer-label">海螺说：</div>
              <div class="answer-text">{{ result.answerText }}</div>
              <div v-if="authStore.isLogin" class="result-actions">
                <NButton size="small" @click="onFavorite">收藏</NButton>
                <NButton size="small" @click="onShare">分享</NButton>
              </div>
            </div>
          </Transition>
          <BrandEmpty
            v-if="!result && !asking"
            size="small"
            description="先向海螺提个问题吧"
          />
          <div v-if="asking" class="asking-hint">
            <NIcon size="20" class="loading-icon">
              <component :is="iconMap.refresh" />
            </NIcon>
            海螺正在思考...
          </div>
        </div>

        <div class="form-row">
          <NInput
            v-model:value="question"
            type="textarea"
            placeholder="向神奇海螺提出你的问题..."
            :autosize="{ minRows: 3, maxRows: 6 }"
            maxlength="500"
            show-count
            @keyup.enter="handleAsk"
          />
        </div>

        <NSpace>
          <NButton
            type="primary"
            size="large"
            :loading="asking"
            :disabled="!canAsk"
            @click="handleAsk"
          >
            <template #icon><NIcon><component :is="iconMap.conch" /></NIcon></template>
            {{ asking ? '拉绳中...' : '拉绳' }}
          </NButton>
          <NButton size="large" @click="handleClear">
            <template #icon><NIcon><component :is="iconMap.trash" /></NIcon></template>
            清空
          </NButton>
        </NSpace>

        <audio v-if="audioUrl" ref="audioRef" :src="audioUrl" controls style="width: 100%" />
      </NSpace>
    </NCard>

    <!-- 收藏 + 说明：桌面端并列 -->
    <NGrid v-if="authStore.isLogin" :x-gap="16" :y-gap="16" :cols="4" responsive="screen" item-responsive>
      <NGridItem span="4 m:2 l:1">
        <NCard title="我的收藏" :bordered="false" class="conch-side-card">
          <div v-if="myFavorites.length === 0" class="hint">还没有收藏，去占卜后点击「收藏」沉淀喜欢的回答吧。</div>
          <NSpace v-else vertical :size="12">
            <div v-for="f in myFavorites" :key="f.id" class="fav-item">
              <div class="fav-text">{{ f.answerText }}</div>
              <NSpace size="small">
                <NButton v-if="f.audioUrl" size="small" @click="playFav(f)">播放</NButton>
                <NButton size="small" type="error" @click="removeFav(f)">取消收藏</NButton>
              </NSpace>
            </div>
          </NSpace>
        </NCard>
      </NGridItem>
      <NGridItem span="4 m:2 l:1">
        <NCard title="使用说明" :bordered="false" class="conch-side-card">
          <ul class="tips">
            <li v-for="tip in conchTips" :key="tip">{{ tip }}</li>
          </ul>
        </NCard>
      </NGridItem>
    </NGrid>

    <NCard v-else title="使用说明" :bordered="false">
      <ul class="tips">
        <li v-for="tip in conchTips" :key="tip">{{ tip }}</li>
      </ul>
    </NCard>
  </div>
</template>

<style scoped>
.conch-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.conch-side-card {
  height: 100%;
  border-radius: var(--r-xl);
}

.form-row {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.conch-stage {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  min-height: 240px;
  padding: 24px;
  border-radius: var(--r-xl);
  background: var(--n-color, transparent);
  border: 1px solid var(--c-border);
}

.conch-shell {
  font-size: var(--fs-8xl);
  line-height: 1;
  filter: drop-shadow(0 4px 12px rgba(0, 0, 0, 0.15));
  transition: transform 0.2s;
}

.conch-shell.shaking {
  animation: shake 0.4s ease-in-out infinite;
}

@keyframes shake {
  0%, 100% { transform: rotate(0deg) scale(1); }
  25% { transform: rotate(-12deg) scale(1.05); }
  75% { transform: rotate(12deg) scale(1.05); }
}

.conch-answer {
  text-align: center;
}

.answer-label {
  font-size: var(--fs-sm);
  color: var(--c-text-3);
  margin-bottom: 8px;
}

.answer-text {
  font-size: var(--fs-5xl);
  font-weight: 700;
  color: var(--c-brand);
  line-height: 1.4;
}

.asking-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-md);
  color: var(--c-text-3);
}

.loading-icon {
  animation: spin 1s linear infinite;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

.answer-fade-enter-active {
  transition: all 0.4s ease;
}

.answer-fade-enter-from {
  opacity: 0;
  transform: translateY(12px);
}

.tips {
  margin: 0;
  padding-left: 20px;
  line-height: 1.9;
  color: var(--n-text-color-3, var(--c-text-3));
}

@media (max-width: 768px) {
  .conch-shell {
    font-size: var(--fs-7xl);
  }
  .answer-text {
    font-size: var(--fs-4xl);
  }
  .conch-stage {
    min-height: 200px;
    padding: 16px;
  }
}
</style>
