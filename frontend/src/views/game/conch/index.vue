<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import { iconMap } from '@/utils/icons'
import { askConch, favoriteConch, createConchShare, getMyFavorites, unfavoriteConch } from '@/api/conch'
import type { ConchAskResult } from '@/types/api'
import type { ConchFavorite } from '@/api/conch'
import { useAuthStore } from '@/store/auth'

const authStore = useAuthStore()
const notice = ref('')
let noticeTimer: number | null = null

function showNotice(text: string) {
  notice.value = text
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = ''
    noticeTimer = null
  }, 2400)
}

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
    showNotice('已收藏')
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
    showNotice('分享链接已复制到剪贴板')
  } catch {
    // 错误已由拦截器提示
  }
}

async function removeFav(f: ConchFavorite) {
  try {
    await unfavoriteConch(f.answerId)
    myFavorites.value = myFavorites.value.filter((x) => x.id !== f.id)
    showNotice('已取消收藏')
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
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})
</script>

<template>
  <div class="mx-auto flex w-full max-w-5xl flex-col gap-6 pb-8">
    <p v-if="notice" class="fixed inset-x-0 bottom-6 z-50 mx-auto w-fit rounded-md bg-foreground px-4 py-2 text-sm text-background shadow-ui" role="status">{{ notice }}</p>
    <header><h1 class="m-0 text-2xl font-semibold text-foreground">神奇海螺</h1><p class="m-0 mt-1 text-sm text-muted-foreground">写下问题，听听海螺怎么回答。</p></header>

    <section class="rounded-lg border border-solid border-warning/30 bg-card p-5 text-card-foreground sm:p-7">
      <form @submit.prevent="handleAsk">
        <label for="conch-question" class="text-sm font-medium text-foreground">你的问题</label>
        <Textarea id="conch-question" v-model="question" class="mt-2 min-h-24" placeholder="向神奇海螺提出你的问题…" maxlength="500" rows="3" />
        <div class="mt-2 flex justify-end text-xs tabular-nums text-muted-foreground">{{ question.length }} / 500</div>
        <div class="mt-4 flex flex-wrap gap-2">
          <Button type="submit" size="lg" :disabled="!canAsk" :aria-busy="asking"><component :is="iconMap.conch" class="size-4" />{{ asking ? '海螺思考中…' : '拉绳' }}</Button>
          <Button type="button" variant="ghost" size="lg" @click="handleClear"><component :is="iconMap.trash" class="size-4" />清空</Button>
        </div>
      </form>
      <div class="mt-7 flex min-h-60 flex-col items-center justify-center gap-4 rounded-lg border border-solid border-warning/20 bg-warning/10 px-4 py-8 text-center" aria-live="polite">
        <div class="text-7xl leading-none motion-safe:transition-transform motion-reduce:animate-none" :class="{ 'animate-bounce': asking }" aria-hidden="true">🐚</div>
        <Transition enter-active-class="fade-up-enter-active motion-reduce:transition-none" enter-from-class="fade-up-enter-from" enter-to-class="fade-up-enter-to">
          <div v-if="result && !asking" class="max-w-2xl">
            <p class="m-0 text-xs font-medium text-warning">海螺说</p>
            <p class="mb-0 mt-2 text-2xl font-semibold leading-relaxed text-foreground sm:text-3xl">{{ result.answerText }}</p>
            <div v-if="authStore.isLogin" class="mt-5 flex flex-wrap justify-center gap-2"><Button size="sm" variant="outline" @click="onFavorite">收藏</Button><Button size="sm" variant="outline" @click="onShare">分享</Button></div>
          </div>
        </Transition>
        <p v-if="asking" class="m-0 text-sm text-muted-foreground">海螺正在挑选回答…</p>
        <Empty v-else-if="!result" title="先向海螺提个问题吧" class="py-4" />
      </div>
      <audio v-if="audioUrl" ref="audioRef" :src="audioUrl" controls class="mt-4 w-full" />
    </section>

    <div class="grid gap-5 lg:grid-cols-2">
      <section v-if="authStore.isLogin" class="rounded-lg border border-solid border-border bg-card p-5 text-card-foreground">
        <h2 class="m-0 text-base font-semibold">我的收藏</h2>
        <p v-if="!myFavorites.length" class="mb-0 mt-3 text-sm leading-6 text-muted-foreground">还没有收藏。占卜后可以收藏喜欢的回答。</p>
        <ul v-else class="m-0 mt-3 list-none divide-y divide-solid divide-border p-0">
          <li v-for="f in myFavorites" :key="f.id" class="flex items-start justify-between gap-4 py-3 first:pt-0 last:pb-0">
            <p class="m-0 min-w-0 flex-1 text-sm leading-6">{{ f.answerText }}</p>
            <div class="flex shrink-0 flex-wrap justify-end gap-1.5"><Button v-if="f.audioUrl" size="sm" variant="outline" @click="playFav(f)">播放</Button><Button size="sm" variant="ghost" @click="removeFav(f)">取消收藏</Button></div>
          </li>
        </ul>
      </section>
      <section class="rounded-lg border border-solid border-border bg-card p-5 text-card-foreground">
        <h2 class="m-0 text-base font-semibold">使用说明</h2>
        <ul class="m-0 mt-3 list-disc space-y-2 pl-5 text-sm leading-6 text-muted-foreground"><li v-for="tip in conchTips" :key="tip">{{ tip }}</li></ul>
      </section>
    </div>
  </div>
</template>

<style scoped>
.fade-up-enter-active {
  transition: opacity 0.3s ease-out, transform 0.3s ease-out;
}

.fade-up-enter-from {
  opacity: 0;
  transform: translateY(8px);
}
</style>
