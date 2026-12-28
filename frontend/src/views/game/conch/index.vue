<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter, type RouteRecordRaw } from 'vue-router'
import '@fontsource/noto-serif-sc/chinese-simplified-400.css'
import '@fontsource/noto-serif-sc/chinese-simplified-700.css'
import '@fontsource/noto-serif-sc/latin-400.css'
import '@fontsource/noto-serif-sc/latin-700.css'
import '@fontsource/zcool-kuaile/chinese-simplified-400.css'
import '@fontsource/zcool-kuaile/latin-400.css'
import Button from '@/components/ui/button/Button.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import Tooltip from '@/components/ui/tooltip/Tooltip.vue'
import { askConch, createConchShare, favoriteConch, getMyFavorites, unfavoriteConch } from '@/api/conch'
import type { ConchFavorite } from '@/api/conch'
import type { ConchAskResult } from '@/types/api'
import { useAuthStore } from '@/store/auth'
import { useMenuStore } from '@/store/menu'
import { iconMap } from '@/utils/icons'
import { routes } from '@/router'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()
const menuStore = useMenuStore()
const mobileNavOpen = ref(false)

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
const askError = ref('')
const result = ref<ConchAskResult | null>(null)
const audioUrl = ref<string | null>(null)
const audioRef = ref<HTMLAudioElement | null>(null)
const isPlaying = ref(false)
const audioCurrent = ref(0)
const audioDuration = ref(0)

const favorites = ref<ConchFavorite[]>([])
const favoriteLoading = ref(false)
const favoriteError = ref('')
const favoriteDrawerOpen = ref(false)
const tipsDrawerOpen = ref(false)

const conchTips = [
  '神奇海螺是海绵宝宝里的占卜道具，像神奇八号球：问问题，拉绳，随机得到一句预设回答。',
  '本站海螺由 AI 理解你的问题语义，从预设回答里挑出最贴切的几条，再随机选一条回答你。',
  '回答的语音由管理员预先上传，提问后自动播放，同时展示文字。',
  '对游客开放，按 IP 单日限 10 次。管理员可在“游戏 → 海螺管理”维护回答库。',
]

const canAsk = computed(() => question.value.trim().length > 0 && !asking.value)
const isCurrentFavorite = computed(() => (
  result.value !== null && favorites.value.some((item) => item.answerId === result.value?.answerId)
))
const playIcon = computed(() => (isPlaying.value ? iconMap.pause : iconMap.play))
const audioTime = computed(() => {
  const current = Number.isFinite(audioCurrent.value) ? audioCurrent.value : 0
  const duration = Number.isFinite(audioDuration.value) && audioDuration.value > 0 ? audioDuration.value : 0
  if (!duration) return isPlaying.value ? '正在播放' : '播放语音'
  return `${formatTime(current)} / ${formatTime(duration)}`
})
const showResult = computed(() => result.value !== null && !asking.value && !askError.value)

const mobileNavItems = computed(() => {
  const items: { label: string; to: string }[] = []
  const seen = new Set<string>()
  const publicKeys = new Set(menuStore.publicKeys)
  const joinPath = (parent: string, child: string) => {
    if (child.startsWith('/')) return child
    const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
    return `${base}/${child}`
  }
  const collectLeaves = (records: RouteRecordRaw[], parentPath: string): RouteRecordRaw[] =>
    records.flatMap((record) => {
      if (record.meta?.hidden) return []
      const fullPath = joinPath(parentPath, record.path)
      const children = (record.children ?? []).filter((child) => !child.meta?.hidden)
      if (children.length) return collectLeaves(children, fullPath)
      return record.meta?.requiresAuth === false || publicKeys.has(fullPath) ? [record] : []
    })
  const topLevel = (routes.find((item) => item.name === 'Root')?.children ?? [])
    .filter((item) => !item.meta?.hidden)
    .sort((a, b) => ((a.meta?.order as number) ?? 999) - ((b.meta?.order as number) ?? 999))
  for (const section of topLevel) {
    const sectionPath = joinPath('', section.path)
    const children = (section.children ?? []).filter((child) => !child.meta?.hidden)
    if (children.length) {
      const leaves = collectLeaves(children, sectionPath).sort(
        (a, b) => ((a.meta?.order as number) ?? 999) - ((b.meta?.order as number) ?? 999),
      )
      if (leaves.length) {
        const to = joinPath(sectionPath, leaves[0].path)
        if (!seen.has(to)) {
          seen.add(to)
          items.push({ label: section.meta?.title as string, to })
        }
      }
    } else if (section.meta?.requiresAuth === false && !seen.has(sectionPath)) {
      seen.add(sectionPath)
      items.push({ label: section.meta?.title as string, to: sectionPath })
    }
  }
  return items
})

function isNavActive(to: string) {
  if (route.path === to) return true
  const hits = mobileNavItems.value.filter((item) => item.to !== '/' && route.path.startsWith(`${item.to}/`))
  if (!hits.length) return false
  return hits.reduce((a, b) => (b.to.length > a.to.length ? b : a)).to === to
}

function goMobileNav(to: string) {
  mobileNavOpen.value = false
  router.push(to)
}

function formatTime(value: number) {
  const seconds = Math.max(0, Math.floor(value))
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`
}

function setAudioUrl(url: string | null) {
  isPlaying.value = false
  audioCurrent.value = 0
  audioDuration.value = 0
  audioUrl.value = url
}

async function handleAsk() {
  if (!canAsk.value) return
  setAudioUrl(null)
  result.value = null
  askError.value = ''
  asking.value = true
  try {
    const res = await askConch(question.value.trim())
    result.value = res
    // 音频直接走浏览器原生播放，减少一次 axios blob 转换。
    setAudioUrl(`${import.meta.env.VITE_API_BASE_URL}${res.audioUrl}`)
    await nextTick()
    try {
      await audioRef.value?.play()
    } catch {
      // 浏览器可能拦截自动播放，保留自定义播放按钮供用户主动触发。
    }
  } catch {
    askError.value = '海螺这次没有接住问题。检查网络后再转一次。'
  } finally {
    asking.value = false
  }
}

function handleClear() {
  question.value = ''
  result.value = null
  askError.value = ''
  setAudioUrl(null)
}

async function toggleAudio() {
  const audio = audioRef.value
  if (!audio || !audioUrl.value) return
  if (!audio.paused) {
    audio.pause()
    return
  }
  try {
    await audio.play()
  } catch {
    showNotice('音频暂时无法播放')
  }
}

function handleTimeUpdate() {
  if (!audioRef.value) return
  audioCurrent.value = audioRef.value.currentTime
}

function handleDuration() {
  if (!audioRef.value) return
  audioDuration.value = audioRef.value.duration
}

async function loadFavorites() {
  if (!authStore.isLogin) {
    favorites.value = []
    favoriteError.value = ''
    return
  }
  favoriteLoading.value = true
  favoriteError.value = ''
  try {
    const res = await getMyFavorites(1, 50)
    favorites.value = res.records
  } catch {
    favoriteError.value = '收藏暂时没有加载出来。'
  } finally {
    favoriteLoading.value = false
  }
}

async function toggleFavorite() {
  if (!result.value) return
  if (!authStore.isLogin) {
    showNotice('登录后才能收藏')
    return
  }
  const answerId = result.value.answerId
  try {
    if (isCurrentFavorite.value) {
      await unfavoriteConch(answerId)
      favorites.value = favorites.value.filter((item) => item.answerId !== answerId)
      showNotice('已取消收藏')
    } else {
      await favoriteConch(answerId)
      showNotice('已收藏')
      await loadFavorites()
    }
  } catch {
    // 请求错误已由拦截器提示。
  }
}

async function onShare() {
  if (!result.value) return
  if (!authStore.isLogin) {
    showNotice('登录后才能生成分享链接')
    return
  }
  try {
    const token = await createConchShare(result.value.answerId)
    const link = `${location.origin}/game/conch/share/${token}`
    await navigator.clipboard.writeText(link)
    showNotice('分享链接已复制到剪贴板')
  } catch {
    // 请求错误已由拦截器提示。
  }
}

async function removeFavorite(item: ConchFavorite) {
  try {
    await unfavoriteConch(item.answerId)
    favorites.value = favorites.value.filter((favorite) => favorite.id !== item.id)
    showNotice('已取消收藏')
  } catch {
    // 请求错误已由拦截器提示。
  }
}

function playFavorite(item: ConchFavorite) {
  if (!item.audioUrl) return
  new Audio(`${import.meta.env.VITE_API_BASE_URL}${item.audioUrl}`).play().catch(() => {
    showNotice('音频暂时无法播放')
  })
}

onMounted(() => {
  void loadFavorites()
  void menuStore.loadPublicConfig()
})
onBeforeUnmount(() => {
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  audioRef.value?.pause()
})
</script>

<template>
  <div class="conch-page">
    <p v-if="notice" class="conch-toast" role="status">{{ notice }}</p>

    <header class="conch-mobile-header">
      <RouterLink to="/home" class="mobile-brand" aria-label="Stellar 首页">
        <span class="mobile-brand-mark" aria-hidden="true"><component :is="iconMap.grid" /></span>
        <span>Stellar</span>
      </RouterLink>
      <div class="mobile-header-actions">
        <Button variant="ghost" size="icon" aria-label="切换账号" @click="router.push(authStore.isLogin ? '/dashboard' : '/login')">
          <component :is="iconMap.person" />
        </Button>
        <Button variant="ghost" size="icon" aria-label="打开导航菜单" @click="mobileNavOpen = true">
          <component :is="iconMap.menu" />
        </Button>
      </div>
    </header>

    <main class="machine-stage">
      <section class="poster" aria-labelledby="conch-title">
        <p class="poster-kicker">海风占卜机 · NO. 001</p>
        <h1 id="conch-title">神奇<br>海螺</h1>
        <p class="poster-copy">投一个问题进去，海螺转一圈，把藏在壳里的回答吐出来。别问太多，先听这一句。</p>
        <div class="poster-facts">
          <span>海绵宝宝同款占卜道具</span>
          <span>AI 语义挑选回答</span>
          <span>游客每日 10 次</span>
        </div>
      </section>

      <section class="cabinet" aria-label="神奇海螺占卜机">
        <div class="cabinet-top">
          <strong>海螺说</strong>
          <span class="cabinet-light"><i aria-hidden="true"></i>{{ asking ? '正在接收问题' : '正在营业' }}</span>
        </div>

        <form class="query" @submit.prevent="handleAsk">
          <div class="query-heading">
            <label for="conch-question">把问题投进去</label>
            <span class="counter">{{ question.length }} / 500</span>
          </div>
          <Textarea
            id="conch-question"
            v-model="question"
            class="conch-question"
            rows="2"
            maxlength="500"
            placeholder="写一个此刻最想知道答案的问题…"
          />
          <div class="query-footer">
            <Button
              type="button"
              variant="ghost"
              class="clear-button"
              :disabled="!question && !result && !askError"
              @click="handleClear"
            >
              <component :is="iconMap.trash" class="size-3.5" />清空
            </Button>
            <Button type="submit" class="ask" :disabled="!canAsk" :aria-busy="asking">
              <component
                :is="iconMap.refresh"
                class="ask-icon"
                :class="{ 'is-spinning': asking }"
              />
              {{ asking ? '海螺转圈中…' : '转一下海螺' }}
            </Button>
          </div>
        </form>

        <div class="reader" aria-live="polite">
          <span class="reader-mark" aria-hidden="true">
            <svg viewBox="0 0 160 128">
              <path d="M119 30c-26-19-66-8-76 23-10 31 17 63 51 64 29 1 52-20 51-46 0-21-16-38-37-40-17-2-33 8-39 23-7 17 3 36 21 42 13 4 28-1 34-13 5-9 3-22-6-28-7-5-19-4-24 4-4 6-3 15 4 18 5 3 12 1 14-4 2-3 1-8-3-10"/>
              <path d="M125 34c-4-15-16-26-31-29M47 119c8 4 18 5 28 3M27 88C9 72 8 42 25 20M38 52C51 33 75 26 97 32"/>
              <path d="M63 39c-9 5-17 14-20 25M92 102c10-8 20-18 26-18"/>
            </svg>
          </span>

          <div class="reader-top">
            <span class="reader-label">今天的回声</span>
            <div v-if="showResult" class="reader-tools">
              <Tooltip :content="isCurrentFavorite ? '取消收藏' : '收藏'">
                <Button
                  variant="ghost"
                  class="reader-icon"
                  :class="isCurrentFavorite ? 'is-active' : ''"
                  :aria-label="isCurrentFavorite ? '取消收藏' : '收藏'"
                  :aria-pressed="isCurrentFavorite"
                  @click="toggleFavorite"
                >
                  <component :is="iconMap.star" />
                </Button>
              </Tooltip>
              <Tooltip content="复制分享链接">
                <Button class="reader-icon" variant="ghost" aria-label="分享这条回答" @click="onShare">
                  <component :is="iconMap.link" />
                </Button>
              </Tooltip>
            </div>
          </div>

          <Transition name="conch-answer" mode="out-in">
            <div v-if="asking" key="asking" class="reader-state">
              <strong>海螺正在转圈</strong>
              <p>从答案库里挑选最接近你问题的那一句…</p>
            </div>
            <div v-else-if="askError" key="error" class="reader-state">
              <strong>这次没有听清</strong>
              <p>{{ askError }}</p>
              <Button class="retry-button" @click="handleAsk">
                <component :is="iconMap.refresh" class="size-3.5" />再转一次
              </Button>
            </div>
            <div v-else-if="result" key="answer" class="answer">
              <blockquote>{{ result.answerText }}</blockquote>
              <button
                v-if="audioUrl"
                type="button"
                class="audio-bar"
                :class="{ 'is-playing': isPlaying }"
                :aria-label="isPlaying ? '暂停回答音频' : '播放回答音频'"
                @click="toggleAudio"
              >
                <span class="audio-play"><component :is="playIcon" /></span>
                <span class="wave" aria-hidden="true">
                  <i v-for="index in 24" :key="index" :style="{ '--wave-height': `${5 + ((index * 7) % 12)}px`, '--wave-index': index }"></i>
                </span>
                <span class="audio-time">{{ audioTime }}</span>
              </button>
            </div>
            <div v-else key="empty" class="reader-state reader-empty">
              <strong>把问题投进去</strong>
              <p>海螺会从答案库里挑一句最接近的回答，文字和语音一起出现。</p>
            </div>
          </Transition>
        </div>

        <footer class="cabinet-foot">
          <span>声音与文字一起出现</span>
          <span class="foot-links">
            <button type="button" @click="tipsDrawerOpen = true">使用说明</button>
            <i aria-hidden="true">·</i>
            <button type="button" @click="favoriteDrawerOpen = true">我的收藏</button>
          </span>
        </footer>
      </section>
    </main>

    <audio
      v-if="audioUrl"
      ref="audioRef"
      :src="audioUrl"
      preload="metadata"
      class="sr-only"
      @play="isPlaying = true"
      @pause="isPlaying = false"
      @ended="isPlaying = false"
      @loadedmetadata="handleDuration"
      @durationchange="handleDuration"
      @timeupdate="handleTimeUpdate"
    ></audio>

    <Drawer v-model:open="favoriteDrawerOpen" title="我的收藏" class="conch-drawer">
      <div class="drawer-intro">
        <p>每一句被留下的回答，都会在这里等你回来。</p>
        <span>{{ favorites.length }} 条收藏</span>
      </div>

      <div v-if="!authStore.isLogin" class="drawer-state">
        <component :is="iconMap.lock" class="size-5" />
        <strong>登录后才能收藏</strong>
        <p>登录后可以把喜欢的回答留在这里，也可以生成分享链接。</p>
        <Button @click="router.push('/login')">去登录</Button>
      </div>
      <div v-else-if="favoriteLoading" class="drawer-state">
        <component :is="iconMap.refresh" class="size-5 animate-spin motion-reduce:animate-none" />
        <strong>正在翻找收藏</strong>
      </div>
      <div v-else-if="favoriteError" class="drawer-state">
        <component :is="iconMap.warning" class="size-5" />
        <strong>{{ favoriteError }}</strong>
        <Button @click="loadFavorites">重试</Button>
      </div>
      <div v-else-if="!favorites.length" class="drawer-state">
        <component :is="iconMap.star" class="size-5" />
        <strong>还没有收藏</strong>
        <p>占卜之后，点一下回答旁的小星星就能把这一句留下。</p>
      </div>
      <ul v-else class="favorite-list">
        <li v-for="item in favorites" :key="item.id" class="favorite-item">
          <p>{{ item.answerText }}</p>
          <small>{{ item.createTime }}</small>
          <div class="favorite-actions">
            <Button v-if="item.audioUrl" size="sm" variant="outline" @click="playFavorite(item)">
              <component :is="iconMap.volume" class="size-3.5" />播放
            </Button>
            <Button size="sm" variant="ghost" @click="removeFavorite(item)">
              <component :is="iconMap.trash" class="size-3.5" />取消收藏
            </Button>
          </div>
        </li>
      </ul>
    </Drawer>

    <Drawer v-model:open="tipsDrawerOpen" title="使用说明" class="conch-drawer">
      <div class="guide-lead">
        <span class="guide-mark" aria-hidden="true">
          <svg viewBox="0 0 160 128">
            <path d="M119 30c-26-19-66-8-76 23-10 31 17 63 51 64 29 1 52-20 51-46 0-21-16-38-37-40-17-2-33 8-39 23-7 17 3 36 21 42 13 4 28-1 34-13 5-9 3-22-6-28-7-5-19-4-24 4-4 6-3 15 4 18 5 3 12 1 14-4 2-3 1-8-3-10"/>
            <path d="M125 34c-4-15-16-26-31-29M47 119c8 4 18 5 28 3M27 88C9 72 8 42 25 20M38 52C51 33 75 26 97 32"/>
          </svg>
        </span>
        <div>
          <strong>海风占卜机 No. 001</strong>
          <p>一只只回答、不追问的海螺。</p>
        </div>
      </div>
      <ol class="guide-list">
        <li v-for="(tip, index) in conchTips" :key="tip">
          <span>{{ String(index + 1).padStart(2, '0') }}</span>
          <p>{{ tip }}</p>
        </li>
      </ol>
    </Drawer>

    <Drawer v-model:open="mobileNavOpen" title="导航" side="left">
      <nav class="mobile-nav-list" aria-label="移动端主导航">
        <button
          v-for="item in mobileNavItems"
          :key="item.to"
          type="button"
          class="mobile-nav-item"
          :class="{ 'is-active': isNavActive(item.to) }"
          @click="goMobileNav(item.to)"
        >
          {{ item.label }}
        </button>
      </nav>
    </Drawer>
  </div>
</template>

<style scoped>
.conch-page {
  --machine-blue: #1e4e62;
  --machine-deep: #113442;
  --machine-yellow: #f2cc5d;
  --machine-red: #cf5649;
  --machine-cream: #fff5dc;
  --machine-line: #173d4a;
  width: 100%;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  color: var(--machine-cream);
  background: var(--machine-blue);
  font-family: "Noto Serif SC", "Songti SC", serif;
}

:global(html[data-theme="dark"]) .conch-page {
  --machine-blue: #153d4b;
  --machine-deep: #0a2731;
  --machine-yellow: #e7bd4e;
  --machine-red: #c4483d;
  --machine-cream: #f7e8c8;
  --machine-line: #09242d;
}

.conch-toast {
  position: fixed;
  left: 50%;
  bottom: 24px;
  z-index: 60;
  margin: 0;
  padding: 10px 16px;
  border: 2px solid var(--machine-line);
  border-radius: 6px;
  color: var(--machine-cream);
  background: var(--machine-deep);
  box-shadow: 0 4px 0 var(--machine-line);
  font-size: 13px;
  font-weight: 700;
  transform: translateX(-50%);
}

.conch-mobile-header {
  display: none;
}

.machine-stage {
  height: 100%;
  min-height: 0;
  padding: clamp(14px, 3vh, 30px) clamp(18px, 4vw, 64px);
  display: grid;
  grid-template-columns: minmax(300px, .85fr) minmax(460px, 1.15fr);
  gap: clamp(18px, 3vw, 48px);
  align-items: center;
  position: relative;
  overflow: hidden;
}

.machine-stage::before {
  content: "";
  position: absolute;
  inset: 0;
  opacity: .14;
  background: repeating-linear-gradient(90deg, transparent 0 39px, var(--machine-cream) 39px 40px);
  pointer-events: none;
}

.poster {
  position: relative;
  z-index: 1;
}

.poster-kicker {
  margin: 0 0 15px;
  color: var(--machine-yellow);
  font-size: 12px;
  font-weight: 700;
}

h1 {
  margin: 0;
  color: var(--machine-yellow);
  font-family: "ZCOOL KuaiLe", "Noto Serif SC", serif;
  font-size: clamp(64px, 7.6vw, 118px);
  font-weight: 400;
  line-height: .88;
  text-shadow: 5px 5px 0 var(--machine-red);
}

.poster-copy {
  max-width: 25em;
  margin: clamp(23px, 4vh, 38px) 0 0;
  color: rgb(255 245 220 / .78);
  font-size: clamp(13px, 1.08vw, 16px);
  line-height: 1.8;
}

.poster-facts {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 20px;
  margin-top: clamp(20px, 4vh, 34px);
  color: rgb(255 245 220 / .6);
  font-family: var(--font-sans, sans-serif);
  font-size: 11px;
}

.poster-facts span {
  display: inline-flex;
  align-items: center;
  gap: 7px;
}

.poster-facts span::before {
  content: "";
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: var(--machine-yellow);
}

.cabinet {
  position: relative;
  z-index: 1;
  padding: clamp(14px, 1.7vw, 22px);
  border: 2px solid var(--machine-line);
  border-radius: 16px;
  color: var(--machine-deep);
  background: var(--machine-yellow);
  box-shadow: 0 9px 0 #0d2b36, 0 27px 50px rgb(0 0 0 / .25);
}

.cabinet::before {
  content: "";
  position: absolute;
  inset: 7px;
  border: 1px solid rgb(23 61 74 / .25);
  border-radius: 10px;
  pointer-events: none;
}

.cabinet-top {
  min-height: 34px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 0 11px 10px;
  position: relative;
  z-index: 1;
}

.cabinet-top strong {
  font-family: "ZCOOL KuaiLe", sans-serif;
  font-size: 18px;
  font-weight: 400;
}

.cabinet-light {
  display: flex;
  align-items: center;
  gap: 7px;
  font-family: var(--font-sans, sans-serif);
  font-size: 10px;
  font-weight: 700;
}

.cabinet-light i {
  width: 8px;
  height: 8px;
  border: 1px solid var(--machine-line);
  border-radius: 50%;
  background: #a6d56b;
  box-shadow: 0 0 0 2px rgb(166 213 107 / .24);
}

.query {
  padding: clamp(14px, 1.5vw, 21px);
  position: relative;
  z-index: 1;
  border: 2px solid var(--machine-line);
  border-radius: 9px;
  background: var(--machine-cream);
}

.query-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.query-heading label {
  font-family: var(--font-sans, sans-serif);
  font-size: 11px;
  font-weight: 700;
}

.counter {
  color: rgb(17 52 66 / .46);
  font-family: var(--font-sans, sans-serif);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}

.conch-question {
  min-height: 70px !important;
  height: 70px;
  padding: 0 !important;
  resize: none;
  border: 0 !important;
  border-radius: 0;
  color: var(--machine-deep);
  background: transparent !important;
  box-shadow: none !important;
  font-family: "Noto Serif SC", serif !important;
  font-size: clamp(18px, 1.55vw, 23px) !important;
  line-height: 1.5 !important;
}

.conch-question::placeholder {
  color: rgb(17 52 66 / .35);
}

.conch-question:focus-visible {
  outline: none !important;
}

.query-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  margin-top: 11px;
  padding-top: 11px;
  border-top: 1px dashed rgb(23 61 74 / .28);
}

.clear-button {
  min-height: 34px;
  padding: 0 8px !important;
  color: rgb(17 52 66 / .64) !important;
  font-family: var(--font-sans, sans-serif);
  font-size: 11px;
}

.clear-button:hover {
  color: var(--machine-deep) !important;
  background: rgb(17 52 66 / .08) !important;
}

.ask {
  min-height: 42px;
  padding: 0 17px !important;
  border: 2px solid var(--machine-line) !important;
  border-radius: 6px !important;
  color: var(--machine-cream) !important;
  background: var(--machine-red) !important;
  box-shadow: 0 3px 0 var(--machine-line);
  font-family: var(--font-sans, sans-serif);
  font-size: 13px !important;
  font-weight: 800 !important;
}

.ask:hover:not(:disabled) {
  filter: brightness(1.06);
}

.ask:active:not(:disabled) {
  transform: translateY(2px);
  box-shadow: 0 1px 0 var(--machine-line);
}

.ask:disabled {
  cursor: not-allowed;
  opacity: .52;
}

.ask-icon {
  width: 16px;
  height: 16px;
}

.ask-icon.is-spinning {
  animation: conch-spin 900ms linear infinite;
}

.reader {
  height: clamp(208px, 30vh, 272px);
  margin-top: 13px;
  padding: clamp(15px, 2.1vw, 27px);
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 2px solid var(--machine-line);
  border-radius: 9px;
  color: var(--machine-cream);
  background: var(--machine-deep);
  box-shadow: inset 0 0 0 3px var(--machine-blue);
}

.reader-mark {
  width: clamp(142px, 14vw, 205px);
  max-height: 72%;
  position: absolute;
  left: 50%;
  top: 53%;
  color: var(--machine-yellow);
  opacity: .12;
  transform: translate(-50%, -50%);
  pointer-events: none;
}

.reader-mark svg {
  display: block;
  width: 100%;
  height: auto;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.16;
}

.reader::before,
.reader::after {
  content: "";
  position: absolute;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: var(--machine-yellow);
  box-shadow: inset 0 0 0 1px var(--machine-line);
}

.reader::before {
  left: 10px;
  top: 10px;
}

.reader::after {
  right: 10px;
  bottom: 10px;
}

.reader-top {
  min-height: 33px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  padding-bottom: 12px;
  position: relative;
  z-index: 1;
  border-bottom: 1px solid rgb(255 245 220 / .18);
}

.reader-label {
  color: var(--machine-yellow);
  font-family: "ZCOOL KuaiLe", sans-serif;
  font-size: 17px;
}

.reader-tools {
  display: flex;
  gap: 7px;
}

.reader-icon {
  width: 31px;
  height: 31px;
  padding: 0 !important;
  border: 1px solid rgb(255 245 220 / .22) !important;
  border-radius: 999px !important;
  color: var(--machine-cream) !important;
  background: transparent !important;
}

.reader-icon svg {
  width: 15px;
  height: 15px;
}

.reader-icon:hover:not(:disabled) {
  background: rgb(255 245 220 / .09) !important;
}

.reader-icon.is-active {
  color: var(--machine-deep) !important;
  background: var(--machine-yellow) !important;
}

.reader-state,
.answer {
  min-height: 118px;
  min-height: 0;
  position: relative;
  z-index: 1;
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.reader-state {
  text-align: center;
}

.reader-state strong {
  color: var(--machine-yellow);
  font-size: clamp(20px, 2vw, 28px);
  font-weight: 400;
}

.reader-state p {
  max-width: 25em;
  margin: 10px 0 0;
  color: rgb(255 245 220 / .62);
  font-family: var(--font-sans, sans-serif);
  font-size: 12px;
  line-height: 1.65;
}

.retry-button {
  margin-top: 14px;
}

blockquote {
  width: 100%;
  margin: 0 auto;
  padding: clamp(8px, 1.4vh, 14px) 0;
  max-width: 20em;
  max-height: 100%;
  overflow-y: auto;
  overscroll-behavior: contain;
  text-align: center;
  font-size: clamp(20px, 1.95vw, 28px);
  line-height: 1.55;
  scrollbar-width: thin;
}

.audio-bar {
  width: min(300px, 100%);
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 0 auto;
  padding: 7px 11px 7px 7px;
  border: 1px solid rgb(255 245 220 / .22);
  border-radius: 999px;
  color: var(--machine-cream);
  background: transparent;
  font-family: var(--font-sans, sans-serif);
  text-align: left;
}

.audio-bar:hover {
  background: rgb(255 245 220 / .06);
}

.audio-play {
  width: 28px;
  height: 28px;
  flex: 0 0 auto;
  display: grid;
  place-items: center;
  border-radius: 50%;
  color: var(--machine-deep);
  background: var(--machine-cream);
}

.audio-play svg {
  width: 13px;
  height: 13px;
}

.wave {
  height: 18px;
  min-width: 0;
  display: flex;
  flex: 1;
  align-items: center;
  gap: 2px;
  overflow: hidden;
}

.wave i {
  width: 2px;
  height: var(--wave-height);
  flex: 0 0 auto;
  display: block;
  border-radius: 2px;
  background: currentColor;
  opacity: .48;
}

.audio-bar.is-playing .wave i {
  animation: conch-wave 700ms ease-in-out infinite alternate;
  animation-delay: calc(var(--wave-index) * -80ms);
  opacity: .9;
}

.audio-time {
  flex: 0 0 auto;
  font-size: 10px;
  font-variant-numeric: tabular-nums;
  opacity: .65;
}

.cabinet-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 10px 0;
  position: relative;
  z-index: 1;
  font-family: var(--font-sans, sans-serif);
  font-size: 10px;
  font-weight: 700;
}

.foot-links {
  display: inline-flex;
  align-items: center;
  gap: 7px;
}

.foot-links button {
  color: inherit;
  font-size: inherit;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.foot-links i {
  font-style: normal;
}

.conch-answer-enter-active,
.conch-answer-leave-active {
  transition: opacity 160ms ease, transform 160ms ease;
}

.conch-answer-enter-from,
.conch-answer-leave-to {
  opacity: 0;
  transform: translateY(5px);
}

:global(.conch-drawer) {
  font-family: "Noto Serif SC", serif;
}

:global(.conch-drawer .drawer-intro ){
  display: flex;
  align-items: end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
  padding-bottom: 14px;
  border-bottom: 1px solid rgb(var(--ui-border));
}

:global(.conch-drawer .drawer-intro p ){
  max-width: 18em;
  margin: 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 13px;
  line-height: 1.65;
}

:global(.conch-drawer .drawer-intro span ){
  flex: 0 0 auto;
  color: rgb(var(--ui-muted-foreground));
  font-family: var(--font-sans, sans-serif);
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

:global(.conch-drawer .drawer-state ){
  min-height: 250px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
}

:global(.conch-drawer .drawer-state strong ){
  margin-top: 12px;
  font-size: 19px;
  font-weight: 400;
}

:global(.conch-drawer .drawer-state p ){
  max-width: 22em;
  margin: 8px 0 16px;
  color: rgb(var(--ui-muted-foreground));
  font-size: 13px;
  line-height: 1.7;
}

:global(.conch-drawer .favorite-list ){
  margin: 0;
  padding: 0;
  list-style: none;
}

:global(.conch-drawer .favorite-item ){
  padding: 17px 0;
  border-bottom: 1px solid rgb(var(--ui-border));
}

:global(.conch-drawer .favorite-item:first-child ){
  padding-top: 0;
}

:global(.conch-drawer .favorite-item:last-child ){
  border-bottom: 0;
}

:global(.conch-drawer .favorite-item p ){
  margin: 0;
  font-size: 15px;
  line-height: 1.65;
}

:global(.conch-drawer .favorite-item small ){
  display: block;
  margin-top: 7px;
  color: rgb(var(--ui-muted-foreground));
  font-family: var(--font-sans, sans-serif);
  font-size: 10px;
}

:global(.conch-drawer .favorite-actions ){
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  margin-top: 10px;
}

:global(.conch-drawer .guide-lead ){
  display: flex;
  align-items: center;
  gap: 15px;
  margin-bottom: 18px;
  padding: 18px;
  border: 1px solid rgb(var(--ui-border));
  border-radius: 8px;
  background: rgb(var(--ui-muted) / .6);
}

:global(.conch-drawer .guide-mark ){
  width: 66px;
  height: 54px;
  flex: 0 0 auto;
  color: rgb(var(--ui-primary));
}

:global(.conch-drawer .guide-mark svg ){
  width: 100%;
  height: 100%;
  fill: none;
  stroke: currentColor;
  stroke-linecap: round;
  stroke-linejoin: round;
  stroke-width: 1.5;
}

:global(.conch-drawer .guide-lead strong ){
  font-weight: 700;
}

:global(.conch-drawer .guide-lead p ){
  margin: 5px 0 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 12px;
}

:global(.conch-drawer .guide-list ){
  margin: 0;
  padding: 0;
  list-style: none;
}

:global(.conch-drawer .guide-list li ){
  display: grid;
  grid-template-columns: 24px minmax(0, 1fr);
  gap: 12px;
  padding: 15px 0;
  border-bottom: 1px solid rgb(var(--ui-border));
}

:global(.conch-drawer .guide-list li:last-child ){
  border-bottom: 0;
}

:global(.conch-drawer .guide-list span ){
  color: rgb(var(--ui-muted-foreground));
  font-family: var(--font-sans, sans-serif);
  font-size: 10px;
  font-variant-numeric: tabular-nums;
}

:global(.conch-drawer .guide-list p ){
  margin: 0;
  color: rgb(var(--ui-muted-foreground));
  font-size: 13px;
  line-height: 1.75;
}

@keyframes conch-spin {
  to { transform: rotate(360deg); }
}

@keyframes conch-wave {
  to { height: 16px; }
}

@media (max-width: 1000px) {
  .conch-page {
    height: 100%;
    overflow-x: hidden;
    overflow-y: auto;
    overscroll-behavior: contain;
  }

  .conch-mobile-header {
    height: 52px;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 16px;
    padding: 0 14px;
    position: sticky;
    top: 0;
    z-index: 20;
    border-bottom: 1px solid var(--machine-line);
    background: var(--machine-deep);
  }

  .mobile-brand {
    display: inline-flex;
    align-items: center;
    gap: 9px;
    color: var(--machine-cream);
    font-family: var(--font-sans, sans-serif);
    font-size: 14px;
    font-weight: 800;
  }

  .mobile-brand-mark {
    width: 30px;
    height: 30px;
    display: grid;
    place-items: center;
    border-radius: 50%;
    color: var(--machine-deep);
    background: var(--machine-yellow);
  }

  .mobile-brand-mark svg {
    width: 15px;
    height: 15px;
  }

  .mobile-header-actions {
    display: flex;
    gap: 2px;
  }

  .mobile-header-actions button {
    color: var(--machine-cream);
  }

  .mobile-header-actions svg {
    width: 18px;
    height: 18px;
  }

  .machine-stage {
    height: auto;
    min-height: calc(100% - 52px);
    padding-top: 34px;
    padding-bottom: 42px;
    grid-template-columns: 1fr;
    align-items: start;
    overflow: visible;
  }

  .poster {
    width: 100%;
    max-width: 650px;
  }

  .cabinet {
    width: 100%;
    max-width: 690px;
  }

  .mobile-nav-list {
    display: flex;
    flex-direction: column;
    gap: 4px;
  }

  .mobile-nav-item {
    padding: 10px 12px;
    border-radius: 6px;
    color: rgb(var(--ui-muted-foreground));
    font-size: 14px;
  }

  .mobile-nav-item:hover,
  .mobile-nav-item.is-active {
    color: rgb(var(--ui-accent-foreground));
    background: rgb(var(--ui-accent));
  }
}

@media (max-width: 768px) {
  .machine-stage {
    padding: 24px 16px 34px;
    gap: 26px;
  }

  h1 {
    font-size: 63px;
  }

  .poster-copy {
    margin-top: 20px;
  }

  .poster-facts {
    margin-top: 18px;
  }

  .cabinet {
    padding: 12px;
  }

  .query {
    padding: 14px;
  }

  .query-footer {
    align-items: flex-end;
  }

  .ask {
    padding: 0 12px !important;
  }

  .reader {
    height: 220px;
  }

  blockquote {
    font-size: 22px;
  }

  .cabinet-foot {
    align-items: flex-start;
  }
}

@media (min-width: 1001px) and (max-height: 670px) {
  .machine-stage {
    padding-top: 10px;
    padding-bottom: 12px;
  }

  .poster-kicker {
    margin-bottom: 9px;
  }

  h1 {
    font-size: clamp(52px, 6.2vw, 88px);
  }

  .poster-copy {
    margin-top: 16px;
    font-size: 13px;
  }

  .poster-facts {
    margin-top: 14px;
  }

  .cabinet {
    padding: 12px;
  }

  .cabinet-top {
    min-height: 29px;
    padding-bottom: 7px;
  }

  .query {
    padding: 12px 16px;
  }

  .conch-question {
    height: 58px;
    min-height: 58px !important;
  }

  .query-footer {
    margin-top: 6px;
    padding-top: 7px;
  }

  .reader {
    height: 164px;
    margin-top: 8px;
    padding: 14px 20px;
  }

  .reader-top {
    padding-bottom: 8px;
  }

  blockquote {
    padding: 7px 0;
    font-size: clamp(18px, 1.7vw, 24px);
  }

  .cabinet-foot {
    padding-top: 8px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .ask-icon.is-spinning,
  .audio-bar.is-playing .wave i {
    animation: none;
  }
}
</style>
