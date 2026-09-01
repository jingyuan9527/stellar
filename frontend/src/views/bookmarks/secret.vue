<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NIcon, NInput, NSpin } from 'naive-ui'
import { secretBookmarkAuth, secretBookmarkInfo, secretBookmarkItems, secretBookmarkLock } from '@/api/bookmarks'
import type { Bookmark } from '@/types/api'
import { iconMap } from '@/utils/icons'

/**
 * 密藏书签页：token 链接可达的只读陈列页。
 * <p>与后台书签管理页解耦——本页只有展示能力，增删改统一走后台（token 仅授予读权限）。
 * <p>会话：解锁后 sid 存 sessionStorage（关标签即失效，不长期落盘），刷新无需重输口令。
 * <p>借阅期（SID_TTL）由后端下发 expireAt，前端不再硬编码；设口令时可「上锁」主动作废 sid。
 */

const route = useRoute()
const token = String(route.params.token || '')

const DAY_MS = 24 * 60 * 60 * 1000
const SESSION_KEY = `secret_sid:${token}`
const ALL = '__all__'
const UNCATEGORIZED = '未归类'
/** 逐卡入场动画的延迟上限，防止长列表尾部等待过久 */
const MAX_STAGGER = 8

type PageState = 'loading' | 'locked' | 'unlocked' | 'notfound' | 'expired'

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

// ===== 展示：分类聚合 / 搜索过滤 / 分组 =====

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

/** 无命中的分组整组隐藏，不留空标题；组内顺序沿用后端（置顶 + 创建时间倒序） */
const groups = computed(() => {
  const bucket = new Map<string, Bookmark[]>()
  for (const b of filtered.value) {
    const name = b.categoryName || UNCATEGORIZED
    if (!bucket.has(name)) bucket.set(name, [])
    bucket.get(name)!.push(b)
  }
  return categories.value
    .map((c) => ({ name: c.name, items: bucket.get(c.name) || [] }))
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

// ===== 展示：favicon / 域名 / 色相 =====

const faviconFailed = ref<Set<string>>(new Set())

function faviconUrl(url: string) {
  try {
    return `https://favicon.yandex.net/favicon/v2/${new URL(url).hostname}`
  } catch {
    return ''
  }
}

function hostOf(url: string) {
  try {
    return new URL(url).hostname.replace(/^www\./, '')
  } catch {
    // 非法 URL 直接原样显示，不打断渲染
    return url
  }
}

const hueCache: Record<string, number> = {}
/** favicon 缺失时降级为色块，色相按分类名哈希，保证同分类一致 */
function hueOf(key: string) {
  if (hueCache[key] == null) {
    let h = 0
    for (let i = 0; i < key.length; i++) h = (h * 31 + key.charCodeAt(i)) % 360
    hueCache[key] = h
  }
  return hueCache[key]
}

function initialOf(item: Bookmark) {
  return (item.title || hostOf(item.url) || '?').trim().slice(0, 1).toUpperCase()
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
      <div class="vault-gate">
        <n-icon size="34" class="vault-gate-icon"><component :is="iconMap.lock" /></n-icon>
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
          @keyup.enter="submitAuth"
        />
        <p class="vault-gate-msg">{{ authError }}</p>
        <n-button type="default" :loading="authing" class="vault-gate-btn" @click="submitAuth">
          进 入
        </n-button>
      </div>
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
          <h1>密 藏</h1>
          <p>只对你开放的收藏</p>

          <div ref="searchBoxRef" class="vault-search">
            <n-icon size="16" class="vault-search-icon"><component :is="iconMap.search" /></n-icon>
            <n-input
              v-model:value="keyword"
              placeholder="搜索标题、网址、简介…"
              class="vault-search-input"
              :input-props="{ type: 'search', autocomplete: 'off' }"
            />
            <kbd v-if="!keyword" class="vault-kbd">/</kbd>
          </div>

          <nav v-if="categories.length" class="vault-chips">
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
        </header>

        <div v-if="loadingList" class="vault-center">
          <n-spin size="large" />
        </div>

        <section v-else-if="groups.length" class="vault-groups">
          <section v-for="g in groups" :key="g.name" class="vault-group">
            <div class="vault-group-head">
              <h2>{{ g.name }}</h2>
              <span>{{ g.items.length }} 条</span>
            </div>
            <div class="vault-grid">
              <div
                v-for="(b, i) in g.items"
                :key="b.id"
                class="vault-card"
                :class="{ bad: b.isValid === 0 }"
                :style="{ animationDelay: `${Math.min(i, MAX_STAGGER) * 24}ms` }"
              >
                <a class="vault-card-link" :href="b.url" target="_blank" rel="noopener noreferrer">
                  <div class="vault-card-top">
                    <img
                      v-if="faviconUrl(b.url) && !faviconFailed.has(b.url)"
                      class="vault-fav"
                      :src="faviconUrl(b.url)"
                      alt=""
                      @error="faviconFailed.add(b.url)"
                    />
                    <span v-else class="vault-fav vault-fav-fallback" :style="{ background: `hsl(${hueOf(b.categoryName || UNCATEGORIZED)} 42% 58%)` }">
                      {{ initialOf(b) }}
                    </span>
                    <span class="vault-card-title">{{ b.title || hostOf(b.url) }}</span>
                    <n-icon v-if="b.isPinned === 1" size="13" class="vault-pin" :title="'置顶'">
                      <component :is="iconMap.pin" />
                    </n-icon>
                  </div>
                  <p class="vault-card-sum">{{ b.summary }}</p>
                  <p class="vault-card-host">
                    {{ hostOf(b.url) }}{{ b.isValid === 0 ? ' · 链接失效' : '' }}
                  </p>
                </a>
                <div class="vault-acts">
                  <button class="vault-act" title="复制链接" @click="copyUrl(b.url)">
                    <n-icon size="13"><component :is="iconMap.copy" /></n-icon>
                  </button>
                </div>
              </div>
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
          <button class="vault-foot-btn" @click="needPassword ? lock() : refresh()">
            {{ needPassword ? '上锁' : '刷新' }}
          </button>
        </footer>
      </div>
    </div>
  </div>
</template>

<style scoped>
/* 局部主题变量：与全局 tokens 解耦，保留本页独立的纸面质感，
   同时随 [data-theme="dark"] 切换，避免暗色模式下打开被亮屏刺眼 */
.vault {
  --v-bg: #fbfaf9;
  --v-card: #ffffff;
  --v-line: #ececea;
  --v-line-2: #e3e2df;
  --v-t1: #1a1c1e;
  --v-t2: #6e7278;
  --v-t3: #9aa0a6;
  --v-accent: #6366f1;
  --v-accent-soft: #f0f1fe;
  --v-accent-line: #c7c9f8;
  --v-danger: #c2410c;
  --v-mono: ui-monospace, SFMono-Regular, 'SF Mono', Menlo, Consolas, monospace;

  min-height: 100vh;
  min-height: 100dvh;
  background: var(--v-bg);
  color: var(--v-t1);
}

[data-theme='dark'] .vault {
  --v-bg: #121315;
  --v-card: #1a1c1f;
  --v-line: #26282c;
  --v-line-2: #32353a;
  --v-t1: #e8eaed;
  --v-t2: #a0a5ad;
  --v-t3: #6b7078;
  --v-accent: #818cf8;
  --v-accent-soft: rgba(129, 140, 248, 0.16);
  --v-accent-line: #4c4f8a;
  --v-danger: #f87171;
}

.vault-center {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 60vh;
  padding: 48px 24px;
}

/* ===== 口令页 ===== */
.vault-gate {
  width: 100%;
  max-width: 300px;
  text-align: center;
}
.vault-gate-icon {
  color: var(--v-t3);
  margin-bottom: 18px;
}
.vault-gate-title {
  font-size: 20px;
  font-weight: 600;
  letter-spacing: 0.08em;
  margin: 0 0 6px;
}
.vault-gate-sub {
  font-size: 13px;
  color: var(--v-t2);
  margin: 0 0 24px;
}
.vault-gate-input {
  text-align: left;
}
.vault-gate-msg {
  font-size: 12px;
  color: var(--v-danger);
  margin: 10px 0 0;
  min-height: 18px;
}
.vault-gate-btn {
  width: 100%;
  height: 42px;
  margin-top: 10px;
}

/* ===== 404 ===== */
.vault-blank {
  text-align: center;
}
.vault-blank-icon {
  color: var(--v-t3);
}
.vault-blank-title {
  font-size: 15px;
  font-weight: 600;
  margin: 14px 0 4px;
}
.vault-blank-sub {
  font-size: 13px;
  color: var(--v-t3);
  margin: 0;
}

/* ===== 主内容 ===== */
.vault-wrap {
  max-width: 1120px;
  margin: 0 auto;
  padding: 0 24px;
}

.vault-hero {
  padding-top: 72px;
  text-align: center;
}
.vault-hero h1 {
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 0.08em;
  margin: 0 0 6px;
}
.vault-hero p {
  font-size: 13px;
  color: var(--v-t2);
  margin: 0;
}

/* ===== 搜索 ===== */
.vault-search {
  position: relative;
  max-width: 520px;
  margin: 28px auto 0;
}
.vault-search-icon {
  position: absolute;
  left: 15px;
  top: 14px;
  color: var(--v-t3);
  z-index: 1;
}
.vault-search :deep(.n-input) {
  border-radius: 999px;
  background: var(--v-card);
}
.vault-search :deep(.n-input__input-el) {
  padding-left: 30px;
  height: 42px;
}
.vault-search :deep(.n-input__state-border) {
  border-color: var(--v-line-2);
}
.vault-search :deep(.n-input.n-input--focus) {
  box-shadow: 0 0 0 4px var(--v-accent-soft);
}
.vault-search :deep(.n-input.n-input--focus .n-input__state-border) {
  border-color: var(--v-accent-line);
}
.vault-kbd {
  position: absolute;
  right: 14px;
  top: 13px;
  font-family: var(--v-mono);
  font-size: 11px;
  color: var(--v-t3);
  border: 1px solid var(--v-line-2);
  border-radius: 5px;
  padding: 1px 5px;
  pointer-events: none;
}

/* ===== 分类 chips ===== */
.vault-chips {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 8px;
  margin-top: 18px;
}
.vault-chip {
  height: 30px;
  padding: 0 14px;
  font-size: 13px;
  font-family: inherit;
  color: var(--v-t2);
  border: 1px solid var(--v-line-2);
  border-radius: 999px;
  background: transparent;
  transition: all 0.16s ease;
}
.vault-chip:hover {
  border-color: var(--v-t3);
  color: var(--v-t1);
}
.vault-chip.on {
  background: var(--v-accent-soft);
  border-color: var(--v-accent-line);
  color: var(--v-accent);
  font-weight: 500;
}

/* ===== 分组 ===== */
.vault-groups {
  margin-top: 40px;
}
.vault-group {
  margin-bottom: 40px;
}
.vault-group-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  padding-bottom: 10px;
  border-bottom: 1px solid var(--v-line);
  margin-bottom: 16px;
}
.vault-group-head h2 {
  font-size: 13px;
  font-weight: 600;
  margin: 0;
  color: var(--v-t1);
}
.vault-group-head span {
  font-size: 12px;
  color: var(--v-t3);
}

.vault-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(212px, 1fr));
  gap: 12px;
}

/* ===== 卡片 ===== */
.vault-card {
  position: relative;
  padding: 14px 16px;
  background: var(--v-card);
  border: 1px solid var(--v-line);
  border-radius: 12px;
  transition: transform 0.16s ease, border-color 0.16s ease;
  animation: vault-rise 0.32s ease both;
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
.vault-card:hover {
  transform: translateY(-2px);
  border-color: var(--v-accent-line);
}
/* stretched link：整卡可点，同时让卡片右上角的操作按钮可独立点击 */
.vault-card-link::after {
  content: '';
  position: absolute;
  inset: 0;
}
.vault-card-top {
  display: flex;
  align-items: center;
  gap: 9px;
}
.vault-fav {
  width: 20px;
  height: 20px;
  border-radius: 5px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 600;
  color: #fff;
}
.vault-card-title {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.vault-pin {
  flex-shrink: 0;
  color: var(--v-t3);
}
.vault-card-sum {
  font-size: 13px;
  line-height: 1.6;
  color: var(--v-t2);
  margin: 6px 0 0;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  min-height: 42px;
}
.vault-card-host {
  font-family: var(--v-mono);
  font-size: 12px;
  color: var(--v-t3);
  margin: 6px 0 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.vault-card.bad .vault-card-host {
  color: var(--v-danger);
}

/* ===== 卡片操作 ===== */
.vault-acts {
  position: absolute;
  top: 12px;
  right: 12px;
  display: flex;
  gap: 4px;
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
  border: 1px solid var(--v-line-2);
  border-radius: 6px;
  background: var(--v-card);
  color: var(--v-t3);
}
.vault-act:hover {
  color: var(--v-t1);
  border-color: var(--v-t3);
}
/* 触摸设备无 hover，操作常驻 */
@media (hover: none) {
  .vault-acts {
    opacity: 1;
  }
}

/* ===== 空态 / 页脚 ===== */
.vault-empty {
  text-align: center;
  padding: 64px 0;
  color: var(--v-t2);
  font-size: 13px;
}
.vault-empty p {
  margin: 0;
}
.vault-empty-btn {
  margin-top: 14px;
  font-size: 13px;
  font-family: inherit;
  color: var(--v-accent);
  background: none;
  border: none;
  padding: 0;
}

.vault-foot {
  padding: 24px 0 56px;
  text-align: center;
  font-size: 12px;
  color: var(--v-t3);
}
.vault-foot-btn {
  font-size: 12px;
  font-family: inherit;
  color: var(--v-t3);
  background: none;
  border: none;
  padding: 0 0 0 4px;
}
.vault-foot-btn:hover {
  color: var(--v-t1);
}

/* ===== 响应式 ===== */
@media (max-width: 600px) {
  .vault-wrap {
    padding: 0 16px;
  }
  .vault-hero {
    padding-top: 48px;
  }
  .vault-grid {
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
  }
  .vault-card-sum {
    min-height: 0;
  }
  .vault-foot {
    padding-bottom: calc(56px + env(safe-area-inset-bottom));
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
