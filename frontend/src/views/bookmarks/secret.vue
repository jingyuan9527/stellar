<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NIcon, NInput, NSelect, NSpin } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { secretBookmarkAuth, secretBookmarkInfo, secretBookmarkItems, secretBookmarkLock } from '@/api/bookmarks'
import type { Bookmark } from '@/types/api'
import { linkHealth } from '@/utils/bookmarkHealth'
import { iconMap } from '@/utils/icons'

/**
 * 密藏书签页：token 链接可达的只读陈列页。
 * <p>与后台书签管理页解耦——本页只有展示能力，增删改统一走后台（token 仅授予读权限）。
 * <p>会话：解锁后 sid 存 sessionStorage（关标签即失效，不长期落盘），刷新无需重输口令。
 * <p>借阅期（SID_TTL）由后端下发 expireAt，前端不再硬编码；设口令时可「上锁」主动作废 sid。
 * <p>排序为纯前端行为：后端只下发固定顺序（置顶 + 创建时间倒序），其余序在此重排。
 */

const route = useRoute()
const token = String(route.params.token || '')

const DAY_MS = 24 * 60 * 60 * 1000
const SESSION_KEY = `secret_sid:${token}`
const ALL = '__all__'
const UNCATEGORIZED = '未归类'
/** 逐卡入场动画的延迟上限，防止长列表尾部等待过久 */
const MAX_STAGGER = 8
/** 骨架屏占位卡数，与首屏常见列数接近即可 */
const SKELETON_COUNT = 8

/** favicon 逐级降级：主源 yandex（国内可达性更好），失败再试 Google s2 高清源，都失败才降级为字母块 */
const FAVICON_SOURCES: ((host: string) => string)[] = [
  (host) => `https://favicon.yandex.net/favicon/v2/${host}`,
  (host) => `https://www.google.com/s2/favicons?domain=${host}&sz=128`,
]

type PageState = 'loading' | 'locked' | 'unlocked' | 'notfound' | 'expired'

/** pinned 沿用后端序（置顶 + 创建时间倒序），其余三档为纯排序、不再特殊照顾置顶 */
type SortKey = 'pinned' | 'newest' | 'oldest' | 'title'

const SORT_OPTIONS: SelectOption[] = [
  { label: '置顶优先', value: 'pinned' },
  { label: '最新添加', value: 'newest' },
  { label: '最早添加', value: 'oldest' },
  { label: '标题排序', value: 'title' },
]

interface SecretSession {
  sid: string
  expireAt: number
  /** 会话建立时是否设了口令；决定页脚按钮是「上锁」还是「刷新」 */
  needPassword?: boolean
}

const state = ref<PageState>('loading')
const password = ref('')
const authing = ref(false)
const authError = ref('')
const list = ref<Bookmark[]>([])
const loadingList = ref(false)
const session = ref<SecretSession | null>(null)
/** 是否设了口令：未设时「上锁」无意义（后端 auth() 会跳过密码校验直接发 sid） */
const needPassword = ref(false)

const keyword = ref('')
const activeKeyword = ref('')
const activeCategory = ref<string>(ALL)
const sortKey = ref<SortKey>('pinned')
const searchBoxRef = ref<HTMLElement | null>(null)
let debounceTimer: ReturnType<typeof setTimeout> | undefined

// ===== 会话存取（sessionStorage 在隐私模式下可能抛异常，全部兜底） =====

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
    // 存储不可用时退化为内存会话：刷新需重新解锁，不影响主流程
  }
  return next
}

function clearSession() {
  session.value = null
  try {
    sessionStorage.removeItem(SESSION_KEY)
  } catch {
    /* 忽略 */
  }
}

const remainDays = computed(() =>
  session.value ? Math.max(0, Math.ceil((session.value.expireAt - Date.now()) / DAY_MS)) : 0,
)

// ===== 展示：分类聚合 / 搜索过滤 / 排序 / 分组 =====

/** 分类从列表结果聚合——getBookmarkCategories() 需登录态，游客页不可调用 */
const categories = computed(() => {
  const order: string[] = []
  const count = new Map<string, number>()
  for (const b of list.value) {
    const name = b.categoryName || UNCATEGORIZED
    if (!count.has(name)) {
      count.set(name, 0)
      order.push(name)
    }
    count.set(name, count.get(name)! + 1)
  }
  // 未归类恒定排最后
  const sorted = order.filter((n) => n !== UNCATEGORIZED)
  if (count.has(UNCATEGORIZED)) sorted.push(UNCATEGORIZED)
  return sorted.map((name) => ({ name, count: count.get(name)! }))
})

const filtered = computed(() => {
  const k = activeKeyword.value.toLowerCase()
  const cat = activeCategory.value
  return list.value.filter((b) => {
    if (cat !== ALL && (b.categoryName || UNCATEGORIZED) !== cat) return false
    if (!k) return true
    return [b.title, b.url, b.summary, b.categoryName]
      .filter(Boolean)
      .join(' ')
      .toLowerCase()
      .includes(k)
  })
})

const nameOf = (b: Bookmark) => b.title || hostOf(b.url)

const collator = new Intl.Collator('zh-CN')

function tsOf(b: Bookmark) {
  const t = b.createTime ? Date.parse(b.createTime) : NaN
  return Number.isNaN(t) ? 0 : t
}

function sortItems(items: Bookmark[]): Bookmark[] {
  if (sortKey.value === 'pinned') return items
  const arr = [...items]
  if (sortKey.value === 'newest') return arr.sort((a, b) => tsOf(b) - tsOf(a))
  if (sortKey.value === 'oldest') return arr.sort((a, b) => tsOf(a) - tsOf(b))
  return arr.sort((a, b) => collator.compare(nameOf(a), nameOf(b)))
}

/** 无命中的分组整组隐藏，不留空标题；组内顺序默认沿用后端（置顶 + 创建时间倒序） */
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

watch(keyword, (v) => {
  clearTimeout(debounceTimer)
  debounceTimer = setTimeout(() => {
    activeKeyword.value = v.trim()
  }, 140)
})

function resetFilter() {
  clearTimeout(debounceTimer)
  keyword.value = ''
  activeKeyword.value = ''
  activeCategory.value = ALL
}

// ===== 展示：favicon / 域名 / 色相 / 时间 =====

/** url -> 已失败的候选源级数，逐级降级直到耗尽候选用字母块 */
const faviconLevel = ref<Record<string, number>>({})

function hostnameOf(url: string) {
  try {
    return new URL(url).hostname
  } catch {
    return ''
  }
}

function hostOf(url: string) {
  // 非法 URL 直接原样显示，不打断渲染
  return hostnameOf(url).replace(/^www\./, '') || url
}

function faviconUrl(url: string) {
  const host = hostnameOf(url)
  if (!host) return ''
  const level = faviconLevel.value[url] ?? 0
  return level < FAVICON_SOURCES.length ? FAVICON_SOURCES[level](host) : ''
}

function onFaviconError(url: string) {
  faviconLevel.value[url] = (faviconLevel.value[url] ?? 0) + 1
}

const hueCache: Record<string, number> = {}
/** favicon 缺失时降级为色块，色相按域名哈希，保证同一站点封面配色一致 */
function hueOf(key: string) {
  if (hueCache[key] == null) {
    let h = 0
    for (let i = 0; i < key.length; i++) h = (h * 31 + key.charCodeAt(i)) % 360
    hueCache[key] = h
  }
  return hueCache[key]
}

function initialOf(item: Bookmark) {
  return nameOf(item).trim().slice(0, 1).toUpperCase() || '?'
}

function timeLabel(time?: string | null) {
  if (!time) return ''
  const date = new Date(time)
  const t = date.getTime()
  if (Number.isNaN(t)) return ''
  const diff = Date.now() - t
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
    // 非 HTTPS 环境下 clipboard 不可用
    window.$message?.error('复制失败，请手动复制链接')
  }
}

// ===== 数据加载 =====

/**
 * @param hadSession 本地曾持有 sid —— 用于区分「借阅期已过」与「链接无效」。
 *   后端对 token 无效与 sid 过期一律返回 404，前端只能靠本地状态推断。
 */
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
  if (!token) {
    state.value = 'notfound'
    return
  }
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
    if (info.needPassword) {
      state.value = 'locked'
      return
    }
    // 未设口令：token 即凭据，直接换 sid
    const res = await secretBookmarkAuth(token, '')
    session.value = saveSession(res.sid, false, res.expireAt)
    await loadItems(res.sid, false)
  } catch {
    state.value = 'notfound'
  }
}

async function submitAuth() {
  if (!password.value) {
    authError.value = '请输入访问口令'
    return
  }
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

/** 刷新（未设口令）：重新 auth 换新 sid，让旧 sid 失效（后端 TTL 到期或上锁后亦然） */
async function refresh() {
  try {
    const res = await secretBookmarkAuth(token, '')
    session.value = saveSession(res.sid, false, res.expireAt)
    await loadItems(res.sid, false)
  } catch {
    state.value = 'notfound'
  }
}

/** 上锁：服务端销当前 sid（Redis key 立即失效），再清本地回到口令页 */
async function lock() {
  try {
    const sid = session.value?.sid
    if (sid) await secretBookmarkLock(token, sid)
  } catch {
    // 服务端上锁失败（网络等）：降级仅清本地，不影响主流程
  }
  clearSession()
  password.value = ''
  authError.value = ''
  list.value = []
  resetFilter()
  state.value = 'locked'
}

// ===== 键盘：/ 聚焦搜索、Esc 清空 =====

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
  <div class="vault">
    <!-- 校验中 -->
    <div v-if="state === 'loading'" class="vault-center">
      <n-spin size="large" />
    </div>

    <!-- 口令页（含借阅期过期后的重新解锁） -->
    <div v-else-if="state === 'locked' || state === 'expired'" class="vault-center">
      <form class="vault-gate" @submit.prevent="submitAuth">
        <div class="vault-gate-badge">
          <n-icon size="20"><component :is="iconMap.lock" /></n-icon>
        </div>
        <h1 class="vault-gate-title">密 藏</h1>
        <p class="vault-gate-sub">
          {{ state === 'expired' ? '借阅期已过，请重新输入口令' : '此页需要访问口令' }}
        </p>
        <n-input
          v-model:value="password"
          type="password"
          show-password-on="click"
          placeholder="访问口令"
          class="vault-gate-input"
        />
        <p class="vault-gate-msg">{{ authError }}</p>
        <n-button type="primary" attr-type="submit" :loading="authing" block class="vault-gate-btn">
          进 入
        </n-button>
      </form>
    </div>

    <!-- 链接无效 -->
    <div v-else-if="state === 'notfound'" class="vault-center">
      <div class="vault-blank">
        <n-icon size="34" class="vault-blank-icon"><component :is="iconMap.lock" /></n-icon>
        <p class="vault-blank-title">页面不存在</p>
        <p class="vault-blank-sub">链接可能已被重置</p>
      </div>
    </div>

    <!-- 已解锁 -->
    <div v-else class="vault-main">
      <div class="vault-wrap">
        <header class="vault-hero">
          <button
            class="vault-lock"
            :title="needPassword ? '上锁' : '刷新'"
            @click="needPassword ? lock() : refresh()"
          >
            <n-icon size="14"><component :is="needPassword ? iconMap.lock : iconMap.refresh" /></n-icon>
            <span class="vault-lock-text">{{ needPassword ? '上锁' : '刷新' }}</span>
          </button>

          <h1>密 藏</h1>
          <p>只对你开放的收藏</p>

          <div ref="searchBoxRef" class="vault-search">
            <n-icon size="16" class="vault-search-icon"><component :is="iconMap.search" /></n-icon>
            <n-input
              v-model:value="keyword"
              placeholder="搜索标题、网址、简介…"
              clearable
              class="vault-search-input"
              :input-props="{ type: 'search', autocomplete: 'off' }"
            />
            <kbd v-if="!keyword" class="vault-kbd">/</kbd>
          </div>

          <div v-if="categories.length" class="vault-tools">
            <nav class="vault-chips">
              <button class="vault-chip" :class="{ on: activeCategory === ALL }" @click="activeCategory = ALL">
                全部 {{ list.length }}
              </button>
              <button
                v-for="c in categories"
                :key="c.name"
                class="vault-chip"
                :class="{ on: activeCategory === c.name }"
                @click="activeCategory = c.name"
              >
                {{ c.name }} {{ c.count }}
              </button>
            </nav>
            <n-select v-model:value="sortKey" :options="SORT_OPTIONS" size="small" class="vault-sort" />
          </div>
        </header>

        <!-- 骨架屏：占位卡结构与真实卡一致，避免加载完成时布局跳动 -->
        <div v-if="loadingList" class="vault-groups">
          <div class="vault-grid">
            <div v-for="i in SKELETON_COUNT" :key="i" class="vault-card vault-card-ghost">
              <div class="skeleton-line vault-cover-ghost" />
              <div class="vault-body">
                <div class="skeleton-line vault-line-title" />
                <div class="skeleton-line vault-line-sum" />
                <div class="skeleton-line vault-line-meta" />
              </div>
            </div>
          </div>
        </div>

        <section v-else-if="groups.length" class="vault-groups">
          <section v-for="g in groups" :key="g.name" class="vault-group">
            <div class="vault-group-head">
              <h2>{{ g.name }}</h2>
              <span>{{ g.items.length }} 条</span>
            </div>
            <div class="vault-grid">
              <article
                v-for="(b, i) in g.items"
                :key="b.id"
                class="vault-card"
                :class="{ bad: b.isValid === 0 }"
                :style="{ animationDelay: `${Math.min(i, MAX_STAGGER) * 24}ms` }"
              >
                <a class="vault-card-link" :href="b.url" target="_blank" rel="noopener noreferrer">
                  <div class="vault-cover" :style="{ '--h': String(hueOf(hostOf(b.url))) }">
                    <img
                      v-if="faviconUrl(b.url)"
                      class="vault-cover-icon"
                      :src="faviconUrl(b.url)"
                      alt=""
                      loading="lazy"
                      @error="onFaviconError(b.url)"
                    />
                    <span v-else class="vault-cover-char">{{ initialOf(b) }}</span>
                    <span v-if="b.isPinned === 1" class="vault-cover-pin" title="置顶">
                      <n-icon size="12"><component :is="iconMap.pin" /></n-icon>
                    </span>
                  </div>
                  <div class="vault-body">
                    <h3 class="vault-card-title">{{ nameOf(b) }}</h3>
                    <p v-if="b.summary" class="vault-card-sum">{{ b.summary }}</p>
                    <p class="vault-card-meta">
                      <span class="vault-card-host">{{ hostOf(b.url) }}</span>
                      <span
                        class="health-text"
                        :class="`is-${linkHealth(b).level}`"
                        :title="linkHealth(b).tip"
                      >
                        <span class="health-dot" :class="`is-${linkHealth(b).level}`" />
                        {{ linkHealth(b).label }}
                      </span>
                      <span v-if="timeLabel(b.createTime)" class="vault-card-time">{{ timeLabel(b.createTime) }}</span>
                    </p>
                  </div>
                </a>
                <div class="vault-acts">
                  <button class="vault-act" title="复制链接" @click="copyUrl(b.url)">
                    <n-icon size="13"><component :is="iconMap.copy" /></n-icon>
                  </button>
                </div>
              </article>
            </div>
          </section>
        </section>

        <div v-else-if="list.length" class="vault-empty">
          <p>没有匹配的条目</p>
          <button class="vault-empty-btn" @click="resetFilter">清空筛选</button>
        </div>

        <div v-else class="vault-empty">
          <p>这里还没有密藏书签</p>
        </div>

        <footer class="vault-foot">
          共 {{ list.length }} 条<template v-if="remainDays"> · 借阅期剩 {{ remainDays }} 天</template>
        </footer>
      </div>
    </div>
  </div>
</template>

<style scoped>
/* 本页为 token 直达的独立全屏页（不挂 BasicLayout），配色一律取 tokens.css：
   页面底 --c-bg / 卡片底 --c-fill / 品牌色 --c-brand 随主题抽屉联动，暗色由 :root 覆盖自动生效 */
.vault {
  min-height: 100vh;
  min-height: 100dvh;
  background:
    radial-gradient(900px 420px at 50% -180px, color-mix(in srgb, var(--c-brand) 12%, transparent), transparent 70%),
    var(--c-bg);
  color: var(--c-text-1);
}

.vault-center {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 60vh;
  padding: var(--sp-6) var(--sp-5);
}

/* ===== 口令页 ===== */
.vault-gate {
  width: 100%;
  max-width: 340px;
  padding: var(--sp-6) var(--sp-5);
  text-align: center;
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  border-radius: var(--r-lg);
  box-shadow: var(--sh-card);
}
.vault-gate-badge {
  width: 46px;
  height: 46px;
  margin: 0 auto var(--sp-4);
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: var(--c-brand-bg);
  color: var(--c-brand);
}
.vault-gate-title {
  font-size: var(--fs-2xl);
  font-weight: 600;
  letter-spacing: 0.18em;
  margin: 0 0 var(--sp-2);
}
.vault-gate-sub {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  margin: 0 0 var(--sp-5);
}
.vault-gate-msg {
  font-size: var(--fs-xs);
  color: var(--c-error);
  margin: var(--sp-2) 0 0;
  min-height: 18px;
}
.vault-gate-btn {
  height: 40px;
}

/* ===== 404 ===== */
.vault-blank {
  text-align: center;
}
.vault-blank-icon {
  color: var(--c-text-3);
}
.vault-blank-title {
  font-size: var(--fs-lg);
  font-weight: 600;
  margin: var(--sp-3) 0 var(--sp-1);
}
.vault-blank-sub {
  font-size: var(--fs-sm);
  color: var(--c-text-3);
  margin: 0;
}

/* ===== 主内容 ===== */
.vault-wrap {
  max-width: 1120px;
  margin: 0 auto;
  padding: 0 var(--sp-5);
}

.vault-hero {
  position: relative;
  padding-top: 72px;
  text-align: center;
}
.vault-hero h1 {
  font-size: var(--fs-3xl);
  font-weight: 600;
  letter-spacing: 0.24em;
  margin: 0 0 var(--sp-2);
}
.vault-hero p {
  font-size: var(--fs-sm);
  color: var(--c-text-3);
  margin: 0;
}

.vault-lock {
  position: absolute;
  top: 0;
  right: 0;
  display: flex;
  align-items: center;
  gap: var(--sp-1);
  height: 30px;
  padding: 0 var(--sp-3);
  font-family: inherit;
  font-size: var(--fs-sm);
  color: var(--c-text-3);
  background: transparent;
  border: 1px solid var(--c-border);
  border-radius: 999px;
  transition: color 0.16s ease, border-color 0.16s ease;
}
.vault-lock:hover {
  color: var(--c-brand);
  border-color: color-mix(in srgb, var(--c-brand) 40%, transparent);
}

/* ===== 搜索 ===== */
.vault-search {
  position: relative;
  max-width: 480px;
  margin: var(--sp-6) auto 0;
}
.vault-search-icon {
  position: absolute;
  left: var(--sp-4);
  top: 13px;
  color: var(--c-text-3);
  z-index: 1;
}
.vault-search :deep(.n-input) {
  border-radius: 999px;
  background: var(--c-fill);
}
.vault-search :deep(.n-input__input-el) {
  padding-left: 32px;
  height: 42px;
}
.vault-search :deep(.n-input__state-border) {
  border-color: var(--c-border);
}
.vault-search :deep(.n-input.n-input--focus) {
  box-shadow: 0 0 0 4px var(--c-brand-bg);
}
.vault-search :deep(.n-input.n-input--focus .n-input__state-border) {
  border-color: var(--c-brand);
}
.vault-kbd {
  position: absolute;
  right: var(--sp-4);
  top: 12px;
  font-family: var(--mono-font);
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  border: 1px solid var(--c-border);
  border-radius: var(--r-xs);
  padding: 1px 5px;
  pointer-events: none;
}

/* ===== 分类 chips + 排序 ===== */
.vault-tools {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  margin-top: var(--sp-4);
}
.vault-chips {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: var(--sp-2);
  flex: 1;
  min-width: 0;
}
.vault-chip {
  height: 28px;
  padding: 0 var(--sp-3);
  font-size: var(--fs-sm);
  font-family: inherit;
  color: var(--c-text-2);
  border: 1px solid var(--c-border);
  border-radius: 999px;
  background: transparent;
  transition: color 0.16s ease, border-color 0.16s ease, background 0.16s ease;
}
.vault-chip:hover {
  border-color: color-mix(in srgb, var(--c-brand) 40%, transparent);
  color: var(--c-text-1);
}
.vault-chip.on {
  background: var(--c-brand-bg);
  border-color: color-mix(in srgb, var(--c-brand) 45%, transparent);
  color: var(--c-brand);
  font-weight: 600;
}
.vault-sort {
  flex-shrink: 0;
  width: 108px;
}

/* ===== 分组 ===== */
.vault-groups {
  margin-top: var(--sp-6);
}
.vault-group {
  margin-bottom: var(--sp-6);
}
.vault-group-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--sp-3);
  padding-bottom: var(--sp-2);
  border-bottom: 1px solid var(--c-border);
  margin-bottom: var(--sp-4);
}
.vault-group-head h2 {
  font-size: var(--fs-sm);
  font-weight: 600;
  margin: 0;
  color: var(--c-text-1);
}
.vault-group-head span {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}

.vault-grid {
  display: grid;
  grid-template-columns: repeat(1, minmax(0, 1fr));
  gap: var(--sp-4);
}

@media (min-width: 768px) {
  .vault-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 1025px) {
  .vault-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

/* ===== 卡片（Raindrop 式大卡：封面区 + 正文 + 元信息行） ===== */
.vault-card {
  position: relative;
  display: flex;
  flex-direction: column;
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  border-radius: var(--r-xl);
  box-shadow: var(--sh-card);
  overflow: hidden;
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
  animation: vault-rise 0.32s ease both;
}
.vault-card:hover {
  transform: translateY(-4px) scale(1.01);
  box-shadow: var(--sh-hover);
}
@keyframes vault-rise {
  from {
    opacity: 0;
    transform: translateY(6px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
/* stretched link：整卡可点，同时让卡片右上角的操作按钮可独立点击 */
.vault-card-link::after {
  content: '';
  position: absolute;
  inset: 0;
}
.vault-card-link {
  display: flex;
  flex-direction: column;
  flex: 1;
}

/* 封面区：色相来自域名哈希，同一站点配色稳定；亮度由主题决定，见下方暗色覆盖 */
.vault-cover {
  --v-cover-s1: 72%;
  --v-cover-l1: 95%;
  --v-cover-s2: 55%;
  --v-cover-l2: 87%;
  --v-char-l: 34%;
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  aspect-ratio: 16 / 9;
  background: linear-gradient(
    135deg,
    hsl(var(--h) var(--v-cover-s1) var(--v-cover-l1)),
    hsl(var(--h) var(--v-cover-s2) var(--v-cover-l2))
  );
}
[data-theme='dark'] .vault-cover {
  --v-cover-s1: 28%;
  --v-cover-l1: 22%;
  --v-cover-s2: 24%;
  --v-cover-l2: 15%;
  --v-char-l: 80%;
}
.vault-cover-icon {
  width: 40px;
  height: 40px;
  border-radius: var(--r-md);
  background: var(--c-fill);
  box-shadow: var(--sh-card);
  padding: 5px;
}
.vault-cover-char {
  font-size: var(--fs-5xl);
  font-weight: 700;
  line-height: 1;
  color: hsl(var(--h) 45% var(--v-char-l));
  user-select: none;
}
.vault-cover-pin {
  position: absolute;
  top: var(--sp-2);
  left: var(--sp-2);
  display: flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  background: color-mix(in srgb, var(--c-fill) 85%, transparent);
  color: var(--c-text-2);
}

.vault-body {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  flex: 1;
  padding: var(--sp-3) var(--sp-4) var(--sp-4);
}
.vault-card-title {
  font-size: var(--card-title-size);
  font-weight: var(--card-title-weight);
  color: var(--c-text-1);
  margin: 0;
  line-height: var(--lh-tight);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.vault-card-sum {
  font-size: var(--fs-sm);
  line-height: var(--lh-snug);
  color: var(--c-text-2);
  margin: 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.vault-card-meta {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  margin: auto 0 0;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}
.vault-card-host {
  flex: 1;
  min-width: 0;
  font-family: var(--mono-font);
  font-size: var(--fs-xs);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.vault-card-time {
  flex-shrink: 0;
}

/* ===== 卡片操作 ===== */
.vault-acts {
  position: absolute;
  top: var(--sp-2);
  right: var(--sp-2);
  display: flex;
  gap: var(--sp-1);
  z-index: 1;
  opacity: 0;
  transition: opacity 0.16s ease;
}
.vault-card:hover .vault-acts,
.vault-card:focus-within .vault-acts {
  opacity: 1;
}
.vault-act {
  width: 24px;
  height: 24px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--c-border);
  border-radius: var(--r-sm);
  background: color-mix(in srgb, var(--c-fill) 88%, transparent);
  color: var(--c-text-2);
}
.vault-act:hover {
  color: var(--c-brand);
  border-color: color-mix(in srgb, var(--c-brand) 45%, transparent);
}
/* 触摸设备无 hover，操作常驻 */
@media (hover: none) {
  .vault-acts {
    opacity: 1;
  }
}

/* ===== 骨架屏 ===== */
.vault-card-ghost {
  animation: none;
}
.vault-cover-ghost {
  aspect-ratio: 16 / 9;
  border-radius: 0;
}
.vault-line-title {
  height: var(--card-title-size);
  width: 72%;
}
.vault-line-sum {
  height: var(--fs-sm);
  width: 100%;
}
.vault-line-meta {
  height: var(--fs-xs);
  width: 44%;
  margin-top: auto;
}

/* ===== 空态 / 页脚 ===== */
.vault-empty {
  text-align: center;
  padding: var(--sp-6) 0;
  color: var(--c-text-2);
  font-size: var(--fs-sm);
}
.vault-empty p {
  margin: 0;
}
.vault-empty-btn {
  margin-top: var(--sp-3);
  font-size: var(--fs-sm);
  font-family: inherit;
  color: var(--c-brand);
  background: none;
  border: none;
  padding: 0;
}

.vault-foot {
  padding: var(--sp-4) 0 var(--sp-6);
  text-align: center;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
}

/* ===== 响应式 ===== */
@media (max-width: 768px) {
  .vault-wrap {
    padding: 0 var(--sp-4);
  }
  .vault-hero {
    padding-top: var(--sp-6);
  }
  .vault-grid {
    grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  }
}
@media (max-width: 600px) {
  .vault-grid {
    grid-template-columns: 1fr;
  }
  .vault-lock-text {
    display: none;
  }
  .vault-lock {
    padding: 0 var(--sp-2);
  }
  .vault-foot {
    padding-bottom: calc(var(--sp-6) + env(safe-area-inset-bottom));
  }
}

@media (prefers-reduced-motion: reduce) {
  .vault-card {
    animation: none;
  }
  .vault-card:hover {
    transform: none;
  }
}
</style>
