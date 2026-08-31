<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { NButton, NIcon, NInput, NSpin, NTag } from 'naive-ui'
import service from '@/api/request'
import type { Bookmark } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { useIsMobile } from '@/composables/useBreakpoint'

const route = useRoute()
const isMobile = useIsMobile()

const token = String(route.params.token || '')

// 页面状态：loading 校验中 / locked 需密码 / unlocked 已解锁 / notfound 404
const state = ref<'loading' | 'locked' | 'unlocked' | 'notfound'>('loading')
const password = ref('')
const authing = ref(false)
const authError = ref('')
const list = ref<Bookmark[]>([])
const loadingList = ref(false)

const faviconFailed = ref<Set<string>>(new Set())
function faviconUrl(url: string) {
  try {
    const host = new URL(url).hostname
    return `https://favicon.yandex.net/favicon/v2/${host}`
  } catch {
    return ''
  }
}
function onFaviconError(url: string) {
  faviconFailed.value.add(url)
}

async function loadItems(sid: string) {
  loadingList.value = true
  try {
    const res = await service.post('/bookmarks/secret/items', { token, sid })
    const data = res.data as { code: number; data: Bookmark[] }
    if (data.code !== 200) {
      state.value = 'notfound'
      return
    }
    list.value = data.data
    state.value = 'unlocked'
  } catch {
    state.value = 'notfound'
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
  try {
    const res = await service.get('/bookmarks/secret/info', { params: { token } })
    const data = res.data as { code: number; data: { needPassword: boolean } }
    if (data.code !== 200) {
      state.value = 'notfound'
      return
    }
    if (data.data.needPassword) {
      state.value = 'locked'
    } else {
      // 未设密码：token 即凭据，直接解锁
      const authRes = await service.post('/bookmarks/secret/auth', { token, password: '' })
      const authData = authRes.data as { code: number; data: { sid: string } }
      if (authData.code !== 200) {
        state.value = 'notfound'
        return
      }
      await loadItems(authData.data.sid)
    }
  } catch {
    state.value = 'notfound'
  }
}

async function submitAuth() {
  if (!password.value) {
    authError.value = '请输入密码'
    return
  }
  authing.value = true
  authError.value = ''
  try {
    const res = await service.post('/bookmarks/secret/auth', { token, password: password.value })
    const data = res.data as { code: number; data: { sid: string } }
    if (data.code !== 200) {
      authError.value = '密码错误'
      return
    }
    await loadItems(data.data.sid)
  } catch {
    authError.value = '密码错误'
  } finally {
    authing.value = false
  }
}

onMounted(init)
</script>

<template>
  <div class="secret-page">
    <div v-if="state === 'loading'" class="secret-center">
      <n-spin size="large" />
    </div>

    <div v-else-if="state === 'notfound'" class="secret-center">
      <div class="secret-404">
        <n-icon size="48" color="var(--c-text-3)"><component :is="iconMap.closeCircle" /></n-icon>
        <p class="secret-404-text">页面不存在</p>
      </div>
    </div>

    <div v-else-if="state === 'locked'" class="secret-center">
      <div class="secret-lock">
        <n-icon size="40" color="var(--c-brand)"><component :is="iconMap.lock" /></n-icon>
        <h1 class="secret-title">密藏</h1>
        <p class="secret-sub">此页面受密码保护</p>
        <n-input
          v-model:value="password"
          type="password"
          show-password-on="click"
          placeholder="请输入访问密码"
          class="secret-password"
          @keyup.enter="submitAuth"
        />
        <p v-if="authError" class="secret-error">{{ authError }}</p>
        <n-button type="primary" :loading="authing" class="secret-submit" @click="submitAuth">进入</n-button>
      </div>
    </div>

    <div v-else class="secret-content">
      <div class="secret-header">
        <div class="secret-head-left">
          <n-icon size="20" color="var(--c-brand)"><component :is="iconMap.lock" /></n-icon>
          <h1 class="secret-title">密藏</h1>
        </div>
        <span class="secret-count">{{ list.length }} 条</span>
      </div>

      <div v-if="loadingList" class="secret-center">
        <n-spin size="large" />
      </div>

      <div v-else-if="list.length === 0" class="secret-center">
        <p class="secret-empty">暂无密藏书签</p>
      </div>

      <div v-else class="secret-list">
        <a
          v-for="b in list"
          :key="b.id"
          class="secret-item"
          :href="b.url"
          target="_blank"
          rel="noopener noreferrer"
        >
          <img
            v-if="faviconUrl(b.url) && !faviconFailed.has(b.url)"
            :src="faviconUrl(b.url)"
            class="secret-favicon"
            alt=""
            @error="onFaviconError(b.url)"
          />
          <div v-else class="secret-favicon secret-favicon-fallback">{{ (b.title || b.url).slice(0, 1) }}</div>
          <div class="secret-item-main">
            <div class="secret-item-title">{{ b.title || b.url }}</div>
            <div class="secret-item-url">{{ b.url }}</div>
          </div>
          <n-tag v-if="b.categoryName" size="small" :bordered="false" class="secret-item-cat">{{ b.categoryName }}</n-tag>
        </a>
      </div>
    </div>
  </div>
</template>

<style scoped>
.secret-page {
  min-height: 100vh;
  background: var(--c-bg);
  display: flex;
  flex-direction: column;
}

.secret-center {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 48px 20px;
}

.secret-404 { text-align: center; }
.secret-404-text { color: var(--c-text-3); margin-top: var(--sp-3); }

.secret-lock {
  width: 100%;
  max-width: 320px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--sp-2);
}
.secret-title { font-size: var(--fs-2xl); font-weight: 700; margin: var(--sp-2) 0 0; }
.secret-sub { color: var(--c-text-3); margin: 0 0 var(--sp-3); }
.secret-password { width: 100%; }
.secret-submit { width: 100%; margin-top: var(--sp-2); }
.secret-error { color: var(--c-error, #d03050); font-size: var(--fs-sm); margin: var(--sp-1) 0 0; }

.secret-content {
  max-width: 720px;
  width: 100%;
  margin: 0 auto;
  padding: var(--sp-6) var(--sp-4);
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}
.secret-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.secret-head-left { display: flex; align-items: center; gap: var(--sp-2); }
.secret-count { color: var(--c-text-3); font-size: var(--fs-sm); }
.secret-empty { color: var(--c-text-3); }

.secret-list { display: flex; flex-direction: column; gap: var(--sp-2); }
.secret-item {
  display: flex;
  align-items: center;
  gap: var(--sp-3);
  padding: var(--sp-3) var(--sp-4);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  border-radius: var(--r-md);
  text-decoration: none;
  transition: border-color 0.2s ease, transform 0.2s ease;
}
.secret-item:hover { border-color: var(--c-brand); transform: translateY(-1px); }
.secret-favicon { width: 28px; height: 28px; border-radius: var(--r-xs); flex-shrink: 0; }
.secret-favicon-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--c-fill-2);
  font-size: var(--fs-sm);
  color: var(--c-brand);
  font-weight: 600;
}
.secret-item-main { flex: 1; min-width: 0; }
.secret-item-title {
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--c-text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.secret-item-url {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.secret-item-cat { flex-shrink: 0; }
</style>