<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, nextTick, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import { useAuthStore } from '@/store/auth'
import { useIsMobile } from '@/composables/useBreakpoint'
import {
  listMyChatSessions, createChatSession, getChatMessages, deleteChatSession,
  clearMyChatSessions, streamChat, listEnabledPersonas, listKnowledgeBases,
  submitFeedback,
} from '@/api/chat'
import { getAiModelsByType as _getModels } from '@/api/ai'
import { mimoVoiceGroups, ttsVoiceGroups } from '@/constants/tts-voices'
import type { AiChatSession, AiChatMessage, AiPersona, AiKnowledgeBase, AiModel } from '@/types/api'
import { iconMap } from '@/utils/icons'

const authStore = useAuthStore()
const isMobile = useIsMobile()
const sessionCollapsed = ref(true)
const confirmAction = ref<'delete' | 'clear' | null>(null)
const confirmSessionId = ref<number | null>(null)
const copiedText = ref('')
const notice = ref<{ text: string; tone: 'neutral' | 'error' } | null>(null)
let noticeTimer: number | null = null
// 乐观消息临时 id（负数，避免与后端真实 id 冲突导致 v-for 重复 key）
let tmpMsgId = 0
let disposed = false

// ===== 会话 =====
const sessions = ref<AiChatSession[]>([])
const currentSessionId = ref<number | null>(null)
const messages = ref<AiChatMessage[]>([])
const loadingMessages = ref(false)

// ===== 顶部设置（用于新建对话）=====
const personas = ref<AiPersona[]>([])
const personaId = ref<number | null>(null)
const knowledgeBases = ref<AiKnowledgeBase[]>([])
const kbId = ref<number | null>(null)
const textModels = ref<AiModel[]>([])
const modelId = ref<number | null>(null)

const personaOptions = computed(() =>
  personas.value.map((p) => ({ value: p.id, label: p.name })))
const kbOptions = computed(() =>
  knowledgeBases.value.map((k) => ({ value: k.id, label: k.name })))
const modelOptions = computed(() =>
  textModels.value.map((m) => ({
    value: m.id,
    label: m.providerName ? `${m.model} (${m.providerName})` : m.model,
  })))

const voiceGroups = computed(() =>
  [
    ...ttsVoiceGroups.map((group) => ({ ...group, label: `[Edge] ${group.label}` })),
    ...mimoVoiceGroups.map((group) => ({ ...group, label: `[AI] ${group.label}` })),
  ].map((group) => ({
    label: group.label,
    options: group.children.map((option) => ({
      value: option.value,
      label: option.label,
    })),
  })),
)

const confirmVisible = computed({
  get: () => confirmAction.value !== null,
  set: (open: boolean) => {
    if (!open) confirmAction.value = null
  },
})

const confirmTitle = computed(() => confirmAction.value === 'clear' ? '清空全部会话？' : '删除这个会话？')
const confirmDescription = computed(() => confirmAction.value === 'clear'
  ? '所有历史对话都会被移除，此操作无法撤销。'
  : '该会话及其中消息将被移除，此操作无法撤销。')

function showNotice(text: string, tone: 'neutral' | 'error' = 'neutral') {
  notice.value = { text, tone }
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = null
    noticeTimer = null
  }, 2400)
}

// ===== 输入与流式 =====
const input = ref('')
const streaming = ref(false)
const abortRef = ref<AbortController | null>(null)
// 流式 assistant 消息（本地乐观渲染）
const streamingContent = ref('')
// 流式进度状态（generating_image/generating_audio），工具执行期间显示进度提示
const streamingStatus = ref('')
const streamError = ref('')
// TTS 音色（仅登录用户工具调用生效；用户选了具体音色则按音色所属引擎走覆盖系统开关）
const ttsVoice = ref<string | null>(null)

// 回复反馈（👍有用/👎没用）：记录当前已选评价值，切换/取消本地即时反馈，异步落库
const feedbackMap = ref<Record<number, number>>({})

async function handleFeedback(messageId: number, value: number) {
  if (!messageId || !authStore.isLogin) return
  const next = feedbackMap.value[messageId] === value ? 0 : value
  // 乐观更新，失败回滚
  const prev = feedbackMap.value[messageId] ?? 0
  feedbackMap.value[messageId] = next
  try {
    await submitFeedback(messageId, next)
  } catch {
    feedbackMap.value[messageId] = prev
    // 错误已由拦截器提示
  }
}

// 当前应用壳的滚动区不给子页面高度约束，因此按视口扣除外壳占位。
const chatPageStyle = computed(() => {
  const padding = isMobile.value ? 12 : 16
  const chrome = 56 + (authStore.isLogin ? 40 : 0) + padding * 2
  return { height: `calc(100vh - ${chrome}px)` }
})

const messageListRef = ref<HTMLElement | null>(null)
const messageInputRef = ref<HTMLTextAreaElement | null>(null)

function scrollToBottom() {
  nextTick(() => {
    if (messageListRef.value) {
      messageListRef.value.scrollTop = messageListRef.value.scrollHeight
    }
  })
}

watch(() => messages.value.length, () => scrollToBottom())
watch(() => streamingContent.value, () => scrollToBottom())
watch(input, () => nextTick(syncInputHeight))

function syncInputHeight() {
  const el = messageInputRef.value
  if (!el) return
  el.style.height = 'auto'
  el.style.height = `${Math.min(el.scrollHeight, 160)}px`
}

// ===== 加载 =====
async function loadSessions() {
  try {
    const result = await listMyChatSessions()
    if (disposed) return
    sessions.value = result
    if (sessions.value.length > 0 && currentSessionId.value === null) {
      await selectSession(sessions.value[0].id)
    } else if (sessions.value.length === 0) {
      await newSession()
    }
  } catch {
    // 错误已由拦截器提示
  }
}

async function loadPersonas() {
  try {
    const result = await listEnabledPersonas()
    if (disposed) return
    personas.value = result
    if (personaId.value === null && personas.value.length > 0) {
      personaId.value = personas.value[0].id
    }
  } catch {
    // 错误已由拦截器提示
  }
}

async function loadKnowledgeBases() {
  if (!authStore.isLogin) return
  try {
    const result = await listKnowledgeBases()
    if (disposed) return
    knowledgeBases.value = result
  } catch {
    // 错误已由拦截器提示
  }
}

async function loadModels() {
  if (!authStore.isLogin) return
  try {
    const result = await _getModels('TEXT')
    if (disposed) return
    textModels.value = result
    if (modelId.value === null && textModels.value.length > 0) {
      const def = textModels.value.find((m) => m.isDefault === 1)
      modelId.value = def?.id ?? textModels.value[0].id
    }
  } catch {
    // 错误已由拦截器提示
  }
}

async function selectSession(id: number) {
  if (disposed) return
  currentSessionId.value = id
  loadingMessages.value = true
  streamError.value = ''
  try {
    const result = await getChatMessages(id)
    if (disposed) return
    messages.value = result
    // 回填历史反馈（"有用/没用"选中态），保证切会话/刷新后状态不丢
    const map: Record<number, number> = {}
    for (const m of result) {
      if (m.role === 'assistant' && m.feedbackValue) map[m.id] = m.feedbackValue
    }
    feedbackMap.value = map
    scrollToBottom()
  } catch {
    // 错误已由拦截器提示
  } finally {
    if (!disposed) loadingMessages.value = false
  }
}

async function newSession() {
  try {
    const s = await createChatSession({
      personaId: personaId.value,
      kbId: authStore.isLogin ? kbId.value : null,
      title: '新对话',
    })
    if (disposed) return
    sessions.value.unshift(s)
    await selectSession(s.id)
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleDeleteSession(id: number) {
  try {
    await deleteChatSession(id)
    sessions.value = sessions.value.filter((s) => s.id !== id)
    if (currentSessionId.value === id) {
      currentSessionId.value = null
      messages.value = []
      if (sessions.value.length > 0) {
        await selectSession(sessions.value[0].id)
      } else {
        await newSession()
      }
    }
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleClearSessions() {
  try {
    await clearMyChatSessions()
    sessions.value = []
    currentSessionId.value = null
    messages.value = []
    await newSession()
    showNotice('已清空全部会话')
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 发送 =====
async function send() {
  const text = input.value.trim()
  if (!text) return
  if (!currentSessionId.value) {
    await newSession()
    if (!currentSessionId.value) return
  }
  if (streaming.value) return

  // 乐观：本地先追加 user + 空 assistant
  const now = new Date().toISOString()
  messages.value.push({
    id: --tmpMsgId, sessionId: currentSessionId.value, role: 'user', content: text,
    tokens: null, createTime: now, attachmentType: null, attachmentFileId: null,
    attachmentUrl: null, ragRefs: null, refs: null, feedbackValue: null,
  })
  streamingContent.value = ''
  streamingStatus.value = ''
  streamError.value = ''
  input.value = ''
  streaming.value = true
  const ac = new AbortController()
  abortRef.value = ac

  try {
    await streamChat(
      currentSessionId.value,
      text,
      (delta) => {
        if (!disposed) streamingContent.value = delta
      },
      ac.signal,
      authStore.isLogin ? modelId.value : null,
      authStore.isLogin ? ttsVoice.value : null,
      (status) => {
        if (!disposed) streamingStatus.value = status
      },
    )
    if (disposed) return
    // 流式完成：先把 assistant 乐观加入消息列表，再关 streaming 行——
    // 让回答从 streaming 行无缝衔接到消息流，避免“消失再重现”的闪烁
    messages.value.push({
      id: --tmpMsgId,
      sessionId: currentSessionId.value!,
      role: 'assistant',
      content: streamingContent.value,
      tokens: null,
      createTime: new Date().toISOString(),
      attachmentType: null,
      attachmentFileId: null,
      attachmentUrl: null,
      ragRefs: null,
      refs: null,
      feedbackValue: null,
    })
    streaming.value = false
    streamingContent.value = ''
    streamingStatus.value = ''
    if (currentSessionId.value) {
      await selectSession(currentSessionId.value)
    }
    if (disposed) return
    const result = await listMyChatSessions()
    if (disposed) return
    sessions.value = result
  } catch (e) {
    if (disposed) return
    streaming.value = false
    streamingStatus.value = ''
    const aborted = (e as Error).name === 'AbortError'
    if (currentSessionId.value) {
      await selectSession(currentSessionId.value)
    }
    if (disposed) return
    if (!aborted) {
      streamError.value = (e as Error).message || '请求失败'
      showNotice('请求失败', 'error')
    } else {
      streamingContent.value = ''
    }
  } finally {
    if (!disposed && abortRef.value === ac) abortRef.value = null
  }
}

function stop() {
  abortRef.value?.abort()
}

async function copyText(text: string) {
  try {
    await navigator.clipboard.writeText(text)
    copiedText.value = text
    window.setTimeout(() => {
      if (copiedText.value === text) copiedText.value = ''
    }, 1500)
    showNotice('已复制')
  } catch {
    showNotice('复制失败，请手动选择文本', 'error')
  }
}

function openDeleteConfirm(id: number) {
  confirmSessionId.value = id
  confirmAction.value = 'delete'
}

async function confirmDangerAction() {
  const action = confirmAction.value
  const sessionId = confirmSessionId.value
  confirmAction.value = null
  if (action === 'delete' && sessionId !== null) {
    await handleDeleteSession(sessionId)
  } else if (action === 'clear') {
    await handleClearSessions()
  }
}

function onKeydown(e: KeyboardEvent) {
  if (e.key === 'Enter' && !e.shiftKey && !e.isComposing) {
    e.preventDefault()
    send()
  }
}

onBeforeUnmount(() => {
  disposed = true
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  abortRef.value?.abort()
})

onMounted(() => {
  disposed = false
  loadPersonas()
  loadKnowledgeBases()
  loadModels()
  loadSessions()
  nextTick(syncInputHeight)
})
</script>

<template>
  <div class="chat-page flex w-full min-w-0 gap-4 overflow-hidden rounded-lg border border-solid border-border/90 bg-card text-card-foreground shadow-ui" :style="chatPageStyle">
    <aside class="session-panel flex min-h-0 w-64 shrink-0 flex-col border-r border-solid border-border/80 bg-secondary/45" aria-label="会话列表">
      <div class="session-panel-header flex flex-col gap-2 p-3">
        <Button size="sm" class="w-full" @click="newSession">
          <component :is="iconMap.add" class="size-4" />
          新建对话
        </Button>
        <Button v-if="isMobile" size="sm" variant="ghost" class="w-full" :aria-expanded="!sessionCollapsed" @click="sessionCollapsed = !sessionCollapsed">
          {{ sessionCollapsed ? '展开会话列表' : '收起会话列表' }}
        </Button>
      </div>
      <div v-show="!isMobile || !sessionCollapsed" class="session-list min-h-0 flex-1 space-y-0.5 overflow-y-auto px-2">
        <div
          v-for="s in sessions"
          :key="s.id"
          class="session-item group flex items-center gap-2 rounded-md px-2.5 py-2 text-sm text-foreground transition-colors duration-ui"
          :class="{ active: s.id === currentSessionId }"
        >
          <button
            type="button"
            class="ui-focus session-title min-w-0 flex-1 truncate bg-transparent p-0 text-left text-sm text-current"
            :aria-current="s.id === currentSessionId ? 'true' : undefined"
            @click="selectSession(s.id)"
          >
            {{ s.title }}
          </button>
          <button
            type="button"
            class="ui-focus session-del shrink-0 rounded-sm p-1 text-muted-foreground hover:bg-destructive/10 hover:text-destructive"
            :aria-label="'删除会话：' + s.title"
            @click.stop="openDeleteConfirm(s.id)"
          >
            <component :is="iconMap.trash" class="size-3.5" />
          </button>
        </div>
        <Empty
          v-if="sessions.length === 0"
          title="还没有对话"
          description="会话将保存于此，可随时新建"
          class="mt-4"
        />
      </div>
      <div v-show="!isMobile || !sessionCollapsed" class="session-panel-footer p-3">
        <Button size="sm" variant="ghost" class="w-full text-destructive" :disabled="sessions.length === 0" @click="confirmAction = 'clear'">
          <component :is="iconMap.trash" class="size-3.5" />
          清空全部
        </Button>
      </div>
    </aside>

    <section class="chat-panel flex min-h-0 min-w-0 flex-1 flex-col">
      <header class="chat-header flex flex-wrap items-center gap-3 border-b border-solid border-border/80 px-5 py-4">
        <div class="header-field flex items-center gap-2">
          <label for="chat-persona" class="field-label text-xs text-muted-foreground">人设</label>
          <select id="chat-persona" v-model="personaId" class="ui-focus h-8 w-40 rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
            <option :value="null">通用助手</option>
            <option v-for="option in personaOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
          </select>
        </div>
        <template v-if="!isMobile">
          <div v-if="authStore.isLogin" class="header-field flex items-center gap-2">
            <label for="chat-kb" class="field-label text-xs text-muted-foreground">知识库</label>
            <select id="chat-kb" v-model="kbId" class="ui-focus h-8 w-44 rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
              <option :value="null">不关联</option>
              <option v-for="option in kbOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
            </select>
          </div>
          <div v-if="authStore.isLogin && modelOptions.length > 0" class="header-field flex items-center gap-2">
            <label for="chat-model" class="field-label text-xs text-muted-foreground">模型</label>
            <select id="chat-model" v-model="modelId" class="ui-focus h-8 w-48 rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
              <option v-for="option in modelOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
            </select>
          </div>
          <div v-if="authStore.isLogin" class="header-field flex items-center gap-2">
            <label for="chat-voice" class="field-label text-xs text-muted-foreground">TTS 音色</label>
            <select id="chat-voice" v-model="ttsVoice" class="ui-focus h-8 w-40 rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
              <option :value="null">按系统开关</option>
              <optgroup v-for="group in voiceGroups" :key="group.label" :label="group.label">
                <option v-for="option in group.options" :key="option.value" :value="option.value">{{ option.label }}</option>
              </optgroup>
            </select>
          </div>
          <span class="header-hint ml-auto text-xs text-muted-foreground">人设和知识库用于新对话</span>
        </template>
        <details v-else-if="authStore.isLogin" class="relative">
          <summary class="ui-focus flex h-8 cursor-pointer list-none items-center rounded-md border border-solid border-border bg-card px-3 text-sm text-foreground">设置</summary>
          <div class="mobile-settings absolute right-0 z-20 mt-2 flex w-64 flex-col gap-3 rounded-lg border border-solid border-border bg-popover p-3 text-popover-foreground shadow-ui">
            <div class="header-field flex flex-col gap-1">
              <label for="chat-kb-mobile" class="field-label text-xs text-muted-foreground">知识库</label>
              <select id="chat-kb-mobile" v-model="kbId" class="ui-focus h-9 w-full rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
                <option :value="null">不关联</option>
                <option v-for="option in kbOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
              </select>
            </div>
            <div v-if="modelOptions.length > 0" class="header-field flex flex-col gap-1">
              <label for="chat-model-mobile" class="field-label text-xs text-muted-foreground">模型</label>
              <select id="chat-model-mobile" v-model="modelId" class="ui-focus h-9 w-full rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
                <option v-for="option in modelOptions" :key="option.value" :value="option.value">{{ option.label }}</option>
              </select>
            </div>
            <div class="header-field flex flex-col gap-1">
              <label for="chat-voice-mobile" class="field-label text-xs text-muted-foreground">TTS 音色</label>
              <select id="chat-voice-mobile" v-model="ttsVoice" class="ui-focus h-9 w-full rounded-md border border-solid border-input bg-card px-2 text-sm text-foreground">
                <option :value="null">按系统开关</option>
                <optgroup v-for="group in voiceGroups" :key="group.label" :label="group.label">
                  <option v-for="option in group.options" :key="option.value" :value="option.value">{{ option.label }}</option>
                </optgroup>
              </select>
            </div>
            <p class="mobile-hint text-xs text-muted-foreground">人设和知识库用于新对话</p>
          </div>
        </details>
      </header>

      <div ref="messageListRef" class="message-list min-h-0 flex-1 space-y-6 overflow-y-auto px-5 py-7 sm:px-7">
        <template v-if="loadingMessages && messages.length === 0">
          <div class="mx-auto flex max-w-3xl flex-col gap-3">
            <div class="h-5 w-24 animate-pulse rounded bg-muted" />
            <div class="h-16 w-full animate-pulse rounded-lg bg-muted" />
            <div class="h-5 w-16 animate-pulse rounded bg-muted" />
          </div>
        </template>
        <template v-for="m in messages" :key="m.id">
          <div v-if="m.role !== 'system'" class="msg-row mx-auto flex w-full max-w-3xl gap-3" :class="m.role">
            <div v-if="m.role === 'assistant'" class="msg-role flex size-7 shrink-0 items-center justify-center rounded-full bg-accent text-primary" aria-label="AI">
              <component :is="iconMap.sparkles" class="size-3.5" />
            </div>
            <div class="min-w-0 max-w-full" :class="{ 'ml-auto': m.role === 'user' }">
              <div v-if="m.role === 'user'" class="mb-1 text-right text-xs text-muted-foreground">你</div>
              <div class="bubble whitespace-pre-wrap break-words text-sm leading-7" :class="m.role">
                <img
                  v-if="m.attachmentType === 'image' && m.attachmentUrl"
                  :src="m.attachmentUrl"
                  class="msg-image"
                  loading="lazy"
                />
                <audio
                  v-else-if="m.attachmentType === 'audio' && m.attachmentUrl"
                  :src="m.attachmentUrl"
                  controls
                  class="msg-audio"
                />
                <span v-if="m.content" class="msg-text">{{ m.content }}</span>
                <div v-if="m.role === 'assistant' && m.refs && m.refs.length" class="msg-refs">
                  <div class="refs-label">参考来源</div>
                  <div class="refs-list">
                    <template v-for="(r, i) in m.refs" :key="r.source + ':' + r.sourceKey">
                      <a
                        v-if="r.url"
                        :href="r.url"
                        target="_blank"
                        rel="noopener noreferrer"
                        class="ui-focus ref-link"
                        :title="r.title ?? ''"
                      >{{ r.title || '来源' + (i + 1) }}</a>
                      <span v-else class="ref-text">{{ r.title || '来源' + (i + 1) }}</span>
                    </template>
                  </div>
                </div>
              </div>
              <div v-if="m.content" class="msg-tools">
                <button type="button" class="msg-tool ui-focus" @click="copyText(m.content)">
                  <component :is="iconMap.copy" class="size-3.5" />
                  {{ copiedText === m.content ? '已复制' : '复制' }}
                </button>
                <template v-if="m.role === 'assistant' && m.id && authStore.isLogin">
                  <button
                    type="button"
                    class="msg-tool ui-focus"
                    :class="{ active: feedbackMap[m.id] === 1 }"
                    :disabled="feedbackMap[m.id] === -1"
                    @click="handleFeedback(m.id, 1)"
                  >
                    <component :is="iconMap.checkmark" class="size-3.5" />
                    {{ feedbackMap[m.id] === 1 ? '有用' : '有用' }}
                  </button>
                  <button
                    type="button"
                    class="msg-tool ui-focus"
                    :class="{ active: feedbackMap[m.id] === -1 }"
                    :disabled="feedbackMap[m.id] === 1"
                    @click="handleFeedback(m.id, -1)"
                  >
                    <component :is="iconMap.close" class="size-3.5" />
                    没用
                  </button>
                </template>
              </div>
            </div>
          </div>
        </template>
        <div v-if="streaming" class="msg-row assistant mx-auto flex w-full max-w-3xl gap-3">
          <div class="msg-role flex size-7 shrink-0 items-center justify-center rounded-full bg-accent text-primary" aria-label="AI">
            <component :is="iconMap.sparkles" class="size-3.5 animate-pulse motion-reduce:animate-none" />
          </div>
          <div class="bubble whitespace-pre-wrap break-words text-base leading-7 assistant text-foreground">
            <span v-if="streamingContent">{{ streamingContent }}</span>
            <span v-else class="typing">{{
              streamingStatus === 'retrieving'
                ? '正在检索资料…'
                : streamingStatus === 'generating_image'
                  ? '正在生成图片…'
                  : streamingStatus === 'generating_audio'
                    ? '正在合成语音…'
                    : '正在思考…'
            }}</span>
          </div>
        </div>
        <div v-if="streamError" class="msg-row assistant mx-auto flex w-full max-w-3xl gap-3">
          <div class="msg-role flex size-7 shrink-0 items-center justify-center rounded-full bg-destructive/10 text-destructive" aria-label="AI">
            <component :is="iconMap.close" class="size-3.5" />
          </div>
          <div role="alert" class="bubble error whitespace-pre-wrap break-words text-sm leading-7">
            <span class="error-title">回复失败</span>
            <span class="error-detail">{{ streamError }}</span>
          </div>
        </div>
        <Empty
          v-if="!loadingMessages && messages.length === 0 && !streaming && !streamError"
          title="开始一段新对话"
          description="向 AI 提问，获取灵感与答案"
          class="mx-auto max-w-md border-0"
        />
      </div>

      <footer class="input-area border-t border-solid border-border/80 bg-card px-4 pb-4 pt-3.5 sm:px-6">
        <div v-if="!authStore.isLogin" class="mb-2 rounded-md bg-muted px-3 py-2 text-xs leading-5 text-muted-foreground">
          游客每日 20 次（受 IP 限流）。会话按 IP 记录，同网络下他人可见。登录后可用知识库、备忘笔记 RAG 与长期记忆。
        </div>
        <div class="input-row mx-auto flex max-w-3xl items-end gap-2">
          <textarea
            ref="messageInputRef"
            v-model="input"
            rows="1"
            class="ui-focus message-input min-h-10 flex-1 resize-none rounded-lg border border-solid border-input bg-background px-3 py-2 text-sm leading-6 text-foreground placeholder:text-muted-foreground"
            aria-label="消息内容"
            placeholder="输入消息，Enter 发送，Shift+Enter 换行"
            @keydown="onKeydown"
          />
          <Button v-if="!streaming" :disabled="!input.trim()" aria-label="发送消息" @click="send">
            <component :is="iconMap.send" class="size-4" />
            <span class="hidden sm:inline">发送</span>
          </Button>
          <Button v-else variant="destructive" aria-label="停止生成" @click="stop">
            <component :is="iconMap.stop" class="size-3.5 fill-current" />
            停止
          </Button>
        </div>
      </footer>
    </section>

    <Dialog v-model:open="confirmVisible" :title="confirmTitle" :description="confirmDescription">
      <div class="flex justify-end gap-2 pt-2">
        <Button variant="outline" @click="confirmVisible = false">取消</Button>
        <Button variant="destructive" @click="confirmDangerAction">确认{{ confirmAction === 'clear' ? '清空' : '删除' }}</Button>
      </div>
    </Dialog>
    <div
      v-if="notice"
      role="status"
      aria-live="polite"
      class="fixed bottom-5 right-5 z-[70] rounded-lg border border-solid border-border bg-popover px-3.5 py-2.5 text-sm shadow-ui"
      :class="notice.tone === 'error' ? 'text-destructive' : 'text-popover-foreground'"
    >
      {{ notice.text }}
    </div>
  </div>
</template>

<style scoped>
.session-item:hover {
  background: rgb(var(--ui-muted));
}

.session-item.active {
  background: rgb(var(--ui-accent));
  color: rgb(var(--ui-accent-foreground));
  font-weight: 600;
}

.bubble.assistant {
  min-width: 0;
}

.bubble.user {
  max-width: min(42rem, 85vw);
  border-radius: 14px 14px 4px 14px;
  background: rgb(var(--ui-primary));
  color: rgb(var(--ui-primary-foreground));
  padding: 11px 15px;
  box-shadow: 0 2px 6px rgb(var(--ui-primary) / 0.11);
}

.bubble.assistant {
  padding: 2px 0;
  line-height: 1.8;
}

.bubble.error {
  padding: 12px 14px;
  border: 1px solid rgb(var(--ui-destructive) / 0.25);
  border-radius: var(--ui-radius-md);
  background: rgb(var(--ui-destructive) / 0.08);
  color: rgb(var(--ui-destructive));
}

.error-title,
.error-detail {
  display: block;
}

.error-title {
  font-weight: 600;
  margin-bottom: 4px;
}

.error-detail {
  opacity: 0.85;
}

.typing {
  color: rgb(var(--ui-muted-foreground));
}

.msg-image {
  display: block;
  max-width: 100%;
  max-height: 300px;
  margin-bottom: 8px;
  border-radius: var(--ui-radius-md);
  object-fit: contain;
}

.msg-audio {
  display: block;
  width: 100%;
  max-width: 280px;
  margin-bottom: 8px;
}

.msg-refs {
  margin-top: 12px;
  padding-top: 10px;
  border-top: 1px solid rgb(var(--ui-border));
}

.refs-label {
  margin-bottom: 6px;
  font-size: 0.75rem;
  color: rgb(var(--ui-muted-foreground));
}

.refs-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.ref-link,
.ref-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding: 2px 8px;
  border-radius: var(--ui-radius-sm);
  background: rgb(var(--ui-muted));
  font-size: 0.75rem;
}

.ref-link {
  color: rgb(var(--ui-primary));
}

.ref-link:hover {
  text-decoration: underline;
}

.ref-text {
  color: rgb(var(--ui-muted-foreground));
}

.msg-tools {
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: 5px;
  opacity: 0;
  transition: opacity var(--ui-motion) ease;
}

.msg-row:hover .msg-tools,
.msg-tools:focus-within {
  opacity: 1;
}

.msg-tool {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  min-height: 26px;
  padding: 2px 6px;
  border: 0;
  border-radius: var(--ui-radius-sm);
  background: transparent;
  color: rgb(var(--ui-muted-foreground));
  font-size: 0.75rem;
}

.msg-tool:hover,
.msg-tool.active {
  background: rgb(var(--ui-muted));
  color: rgb(var(--ui-foreground));
}

.msg-tool:disabled {
  cursor: not-allowed;
  opacity: 0.45;
}

.message-input {
  max-height: 10rem;
}

@media (max-width: 768px) {
  .chat-page {
    flex-direction: column;
  }

  .session-panel {
    width: 100%;
    max-height: 200px;
    border-right: 0;
    border-bottom: 1px solid rgb(var(--ui-border));
  }

  .message-list {
    padding-inline: 14px;
  }

  .bubble.user {
    max-width: 90vw;
  }

  .msg-tools {
    opacity: 1;
  }
}

@media (prefers-reduced-motion: reduce) {
  .session-item,
  .msg-tools {
    transition: none;
  }
}
</style>
