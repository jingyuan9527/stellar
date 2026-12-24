<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import { secretBookmarkAuth, secretBookmarkInfo, secretBookmarkItems, secretBookmarkLock } from '@/api/bookmarks'
import type { Bookmark } from '@/types/api'
import { linkHealth } from '@/utils/bookmarkHealth'
import { hostnameOf, useBookmarkFavicon } from '@/utils/bookmarkFavicon'
import { iconMap } from '@/utils/icons'

const route = useRoute()
const token = String(route.params.token || '')
const DAY_MS = 24 * 60 * 60 * 1000
const SESSION_KEY = `secret_sid:${token || '__fixed__'}`
const ALL = '__all__'
const UNCATEGORIZED = '未归类'
const SORT_OPTIONS = [
  { label: '置顶优先', value: 'pinned' },
  { label: '最新添加', value: 'newest' },
  { label: '最早添加', value: 'oldest' },
  { label: '标题排序', value: 'title' },
]

type PageState = 'loading' | 'locked' | 'unlocked' | 'notfound' | 'expired'
type SortKey = 'pinned' | 'newest' | 'oldest' | 'title'
interface SecretSession { sid: string; expireAt: number; needPassword?: boolean }

const state = ref<PageState>('loading')
const password = ref('')
const authing = ref(false)
const authError = ref('')
const list = ref<Bookmark[]>([])
const loadingList = ref(false)
const session = ref<SecretSession | null>(null)
const needPassword = ref(false)
const keyword = ref('')
const activeKeyword = ref('')
const activeCategory = ref(ALL)
const sortKey = ref<SortKey>('pinned')
const searchBoxRef = ref<HTMLElement | null>(null)
let debounceTimer: ReturnType<typeof setTimeout> | undefined

function readSession(): SecretSession | null {
  try {
    const raw = sessionStorage.getItem(SESSION_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as SecretSession
    if (!parsed?.sid || !parsed?.expireAt || parsed.expireAt <= Date.now()) {
      sessionStorage.removeItem(SESSION_KEY)
      return null
    }
    return parsed
  } catch {
    return null
  }
}

function saveSession(sid: string, needPwd: boolean, expireAt: number): SecretSession {
  const next: SecretSession = { sid, expireAt, needPassword: needPwd }
  try {
    sessionStorage.setItem(SESSION_KEY, JSON.stringify(next))
  } catch {
    // 存储不可用时退化为内存会话，刷新需重新解锁。
  }
  return next
}

function clearSession() {
  session.value = null
  try {
    sessionStorage.removeItem(SESSION_KEY)
  } catch {
    // 忽略清理失败。
  }
}

const remainDays = computed(() =>
  session.value ? Math.max(0, Math.ceil((session.value.expireAt - Date.now()) / DAY_MS)) : 0,
)

const categories = computed(() => {
  const order: string[] = []
  const count = new Map<string, number>()
  for (const b of list.value) {
    const name = b.categoryName || UNCATEGORIZED
    if (!count.has(name)) { count.set(name, 0); order.push(name) }
    count.set(name, count.get(name)! + 1)
  }
  const sorted = order.filter((name) => name !== UNCATEGORIZED)
  if (count.has(UNCATEGORIZED)) sorted.push(UNCATEGORIZED)
  return sorted.map((name) => ({ name, count: count.get(name)! }))
})

const filtered = computed(() => {
  const k = activeKeyword.value.toLowerCase()
  return list.value.filter((b) => {
    if (activeCategory.value !== ALL && (b.categoryName || UNCATEGORIZED) !== activeCategory.value) return false
    if (!k) return true
    return [b.title, b.url, b.summary, b.categoryName].filter(Boolean).join(' ').toLowerCase().includes(k)
  })
})

const collator = new Intl.Collator('zh-CN')
function tsOf(b: Bookmark) {
  const time = b.createTime ? Date.parse(b.createTime) : NaN
  return Number.isNaN(time) ? 0 : time
}
function sortItems(items: Bookmark[]): Bookmark[] {
  if (sortKey.value === 'pinned') return items
  const arr = [...items]
  if (sortKey.value === 'newest') return arr.sort((a, b) => tsOf(b) - tsOf(a))
  if (sortKey.value === 'oldest') return arr.sort((a, b) => tsOf(a) - tsOf(b))
  return arr.sort((a, b) => collator.compare(nameOf(a), nameOf(b)))
}
const groups = computed(() => {
  const bucket = new Map<string, Bookmark[]>()
  for (const b of filtered.value) {
    const name = b.categoryName || UNCATEGORIZED
    if (!bucket.has(name)) bucket.set(name, [])
    bucket.get(name)!.push(b)
  }
  return categories.value
    .map((c) => ({ name: c.name, items: sortItems(bucket.get(c.name) || []) }))
    .filter((g) => g.items.length > 0)
})

watch(keyword, (value) => {
  clearTimeout(debounceTimer)
  debounceTimer = setTimeout(() => { activeKeyword.value = value.trim() }, 140)
})

function resetFilter() {
  clearTimeout(debounceTimer)
  keyword.value = ''
  activeKeyword.value = ''
  activeCategory.value = ALL
}

const { faviconUrl, onFaviconError } = useBookmarkFavicon()
function hostOf(url: string) {
  return hostnameOf(url).replace(/^www\./, '') || url
}
function nameOf(b: Bookmark) {
  return b.title || hostOf(b.url)
}
function initialOf(b: Bookmark) {
  return nameOf(b).trim().slice(0, 1).toUpperCase() || '?'
}
function timeLabel(time?: string | null) {
  if (!time) return ''
  const date = new Date(time)
  const value = date.getTime()
  if (Number.isNaN(value)) return ''
  const diff = Date.now() - value
  if (diff < DAY_MS) return '今天'
  if (diff < 2 * DAY_MS) return '昨天'
  if (diff < 30 * DAY_MS) return `${Math.floor(diff / DAY_MS)} 天前`
  if (diff < 365 * DAY_MS) return `${Math.floor(diff / (30 * DAY_MS))} 个月前`
  const p = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}`
}

async function copyUrl(url: string) {
  try {
    await navigator.clipboard.writeText(url)
    window.$message?.success('链接已复制')
  } catch {
    window.$message?.error('复制失败，请手动复制链接')
  }
}

async function loadItems(sid: string, hadSession: boolean) {
  loadingList.value = true
  try {
    list.value = await secretBookmarkItems(token, sid)
    state.value = 'unlocked'
  } catch {
    clearSession()
    state.value = hadSession ? 'expired' : 'notfound'
  } finally {
    loadingList.value = false
  }
}

async function init() {
  state.value = 'loading'
  const cached = readSession()
  if (cached) {
    session.value = cached
    needPassword.value = !!cached.needPassword
    await loadItems(cached.sid, true)
    return
  }
  try {
    const info = await secretBookmarkInfo(token)
    needPassword.value = info.needPassword
    if (info.needPassword) { state.value = 'locked'; return }
    const res = await secretBookmarkAuth(token, '')
    session.value = saveSession(res.sid, false, res.expireAt)
    await loadItems(res.sid, false)
  } catch {
    state.value = 'notfound'
  }
}

async function submitAuth() {
  if (!password.value) { authError.value = '请输入访问口令'; return }
  authing.value = true
  authError.value = ''
  try {
    const res = await secretBookmarkAuth(token, password.value)
    session.value = saveSession(res.sid, true, res.expireAt)
    await loadItems(res.sid, false)
  } catch {
    authError.value = '口令错误'
  } finally {
    authing.value = false
  }
}

async function refresh() {
  try {
    const res = await secretBookmarkAuth(token, '')
    session.value = saveSession(res.sid, false, res.expireAt)
    await loadItems(res.sid, false)
  } catch {
    state.value = 'notfound'
  }
}

async function lock() {
  try {
    const sid = session.value?.sid
    if (sid) await secretBookmarkLock(token, sid)
  } catch {
    // 网络失败时降级为仅清本地会话。
  }
  clearSession()
  password.value = ''
  authError.value = ''
  list.value = []
  resetFilter()
  state.value = 'locked'
}

function onKeydown(e: KeyboardEvent) {
  const el = document.activeElement
  const typing = el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement
  if (e.key === '/' && !typing) {
    e.preventDefault()
    searchBoxRef.value?.querySelector<HTMLInputElement>('input')?.focus()
  } else if (e.key === 'Escape' && el === searchBoxRef.value?.querySelector('input')) {
    keyword.value = ''
    ;(el as HTMLInputElement).blur()
  }
}

onMounted(() => {
  init()
  document.addEventListener('keydown', onKeydown)
})
onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKeydown)
  clearTimeout(debounceTimer)
})
</script>

<template>
  <main class="min-h-screen bg-background text-foreground">
    <div v-if="state === 'loading'" class="flex min-h-[60vh] items-center justify-center">
      <span class="size-7 animate-spin rounded-full border-2 border-solid border-border border-t-primary motion-reduce:animate-none" aria-label="正在加载" />
    </div>

    <div v-else-if="state === 'locked' || state === 'expired'" class="flex min-h-[70vh] items-center justify-center px-4">
      <form class="w-full max-w-sm rounded-lg border border-solid border-border bg-card p-6 shadow-ui" @submit.prevent="submitAuth">
        <div class="mb-4 flex size-10 items-center justify-center rounded-full bg-primary/10 text-primary">
          <component :is="iconMap.lock" class="size-5" aria-hidden="true" />
        </div>
        <h1 class="m-0 text-2xl font-semibold">密藏</h1>
        <p class="mb-5 mt-2 text-sm text-muted-foreground">{{ state === 'expired' ? '借阅期已过，请重新输入口令' : '此页需要访问口令' }}</p>
        <label class="sr-only" for="vault-password">访问口令</label>
        <Input id="vault-password" v-model="password" type="password" autocomplete="current-password" placeholder="访问口令" />
        <p class="mb-0 mt-2 min-h-5 text-xs text-destructive" role="alert">{{ authError }}</p>
        <Button type="submit" class="mt-3 w-full" :disabled="authing">{{ authing ? '验证中…' : '进入' }}</Button>
      </form>
    </div>

    <div v-else-if="state === 'notfound'" class="flex min-h-[70vh] flex-col items-center justify-center px-4 text-center">
      <component :is="iconMap.lock" class="size-8 text-muted-foreground" aria-hidden="true" />
      <p class="mb-1 mt-3 font-medium">页面不存在</p>
      <p class="m-0 text-sm text-muted-foreground">链接可能已被重置</p>
    </div>

    <div v-else class="mx-auto w-full max-w-6xl px-4 pb-14 sm:px-6">
      <header class="relative border-b border-solid border-border pb-6 pt-12">
        <Button variant="outline" size="sm" class="absolute right-0 top-4" @click="needPassword ? lock() : refresh()">
          <component :is="needPassword ? iconMap.lock : iconMap.refresh" class="size-3.5" aria-hidden="true" />
          {{ needPassword ? '上锁' : '刷新' }}
        </Button>
        <p class="m-0 text-xs font-medium uppercase tracking-[0.16em] text-primary/70">Private collection</p>
        <h1 class="m-0 mt-2 text-4xl font-semibold tracking-[-0.045em] text-foreground">密藏</h1>
        <p class="mb-0 mt-2 text-sm leading-7 text-muted-foreground">只对你开放的收藏</p>

        <div ref="searchBoxRef" class="relative mt-5 max-w-xl">
          <component :is="iconMap.search" class="pointer-events-none absolute left-3 top-3 size-4 text-muted-foreground" aria-hidden="true" />
          <Input v-model="keyword" type="search" autocomplete="off" class="pl-9 pr-8" placeholder="搜索标题、网址、简介…" />
          <kbd v-if="!keyword" class="pointer-events-none absolute right-3 top-2 rounded-sm border border-solid border-border px-1.5 text-xs text-muted-foreground">/</kbd>
        </div>

        <div v-if="categories.length" class="mt-4 flex flex-wrap items-center gap-3">
          <nav class="flex flex-1 flex-wrap gap-2" aria-label="密藏分类">
            <button class="ui-focus rounded-full border border-solid px-3 py-1 text-xs" :class="activeCategory === ALL ? 'border-primary/40 bg-primary/10 text-primary' : 'border-border text-muted-foreground'" @click="activeCategory = ALL">全部 {{ list.length }}</button>
            <button v-for="c in categories" :key="c.name" class="ui-focus rounded-full border border-solid px-3 py-1 text-xs" :class="activeCategory === c.name ? 'border-primary/40 bg-primary/10 text-primary' : 'border-border text-muted-foreground'" @click="activeCategory = c.name">{{ c.name }} {{ c.count }}</button>
          </nav>
          <Select v-model="sortKey" :options="SORT_OPTIONS" class="w-32" />
        </div>
      </header>

      <div v-if="loadingList" class="mt-6 grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3" aria-label="正在加载书签">
        <div v-for="i in 6" :key="i" class="h-44 animate-pulse rounded-lg border border-solid border-border bg-muted motion-reduce:animate-none" />
      </div>

      <template v-else-if="groups.length">
        <section v-for="g in groups" :key="g.name" class="mt-7">
          <div class="mb-3 flex items-baseline justify-between border-b border-solid border-border pb-2">
            <h2 class="m-0 text-sm font-semibold">{{ g.name }}</h2>
            <span class="text-xs text-muted-foreground">{{ g.items.length }} 条</span>
          </div>
          <div class="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-3">
            <article
              v-for="b in g.items"
              :key="b.id"
              class="relative flex flex-col overflow-hidden rounded-lg border border-solid border-border bg-card"
              :class="{ 'opacity-55': b.isValid === 0 }"
            >
              <a class="flex flex-1 flex-col text-inherit no-underline" :href="b.url" target="_blank" rel="noopener noreferrer">
                <div class="relative flex aspect-[16/9] items-center justify-center border-b border-solid border-border bg-secondary">
                  <img v-if="faviconUrl(b.url)" class="size-10 rounded-md border border-solid border-background/60 bg-card p-1.5" :src="faviconUrl(b.url)" alt="" loading="lazy" @error="onFaviconError(b.url)" />
                  <span v-else class="text-2xl font-semibold text-foreground/70">{{ initialOf(b) }}</span>
                  <span v-if="b.isPinned === 1" class="absolute right-3 top-3 rounded-full bg-card/80 p-1 text-primary" title="置顶"><component :is="iconMap.pin" class="size-3" aria-hidden="true" /></span>
                </div>
                <div class="flex min-w-0 flex-1 flex-col gap-1 px-4 py-3">
                  <h3 class="m-0 truncate text-sm font-semibold">{{ nameOf(b) }}</h3>
                  <p v-if="b.summary" class="m-0 line-clamp-2 text-xs leading-5 text-muted-foreground">{{ b.summary }}</p>
                  <div class="mt-auto flex flex-wrap items-center gap-2 pt-1 text-xs text-muted-foreground">
                    <span class="min-w-0 flex-1 truncate">{{ hostOf(b.url) }}</span>
                    <span class="inline-flex items-center gap-1" :title="linkHealth(b).tip">
                      <span class="size-1.5 rounded-full" :class="linkHealth(b).level === 'ok' ? 'bg-success' : linkHealth(b).level === 'bad' ? 'bg-destructive' : 'bg-warning'" />
                      {{ linkHealth(b).label }}
                    </span>
                    <span v-if="timeLabel(b.createTime)">{{ timeLabel(b.createTime) }}</span>
                  </div>
                </div>
              </a>
              <button class="ui-focus absolute bottom-2 right-2 rounded-sm p-1 text-muted-foreground hover:bg-muted hover:text-foreground" title="复制链接" aria-label="复制链接" @click="copyUrl(b.url)">
                <component :is="iconMap.copy" class="size-3.5" aria-hidden="true" />
              </button>
            </article>
          </div>
        </section>
      </template>
      <div v-else class="flex flex-col items-center gap-3 py-16 text-sm text-muted-foreground">
        <p>{{ list.length ? '没有匹配的条目' : '这里还没有密藏书签' }}</p>
        <Button v-if="list.length" size="sm" variant="outline" @click="resetFilter">清空筛选</Button>
      </div>

      <p class="mt-8 text-center text-xs text-muted-foreground">共 {{ list.length }} 条<template v-if="remainDays"> · 借阅期剩 {{ remainDays }} 天</template></p>
    </div>
  </main>
</template>
