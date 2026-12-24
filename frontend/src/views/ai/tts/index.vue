<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import Input from '@/components/ui/input/Input.vue'
import Tabs from '@/components/ui/tabs/Tabs.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { iconMap } from '@/utils/icons'
import { useAuthStore } from '@/store/auth'
import {
  synthesizeEdgeTts, synthesizeAiTts, getTtsRecordPage, getTtsRecordAudio, deleteTtsRecord,
  batchSynthesizeTts, getTtsPlaylists, getTtsPlaylist, deleteTtsPlaylist, getTtsTrackAudio,
} from '@/api/tts'
import type { TtsPlaylistDetail } from '@/api/tts'
import { getAiModelsByType } from '@/api/ai'
import type { AiModel, TtsRecord } from '@/types/api'
import { formatTime } from '@/utils/format'
import { mimoVoiceGroups, ttsVoiceGroups, getVoiceLabel } from '@/constants/tts-voices'

const router = useRouter()
const authStore = useAuthStore()

const activeTab = ref('edge')
const tabItems = [
  { value: 'edge', label: 'Edge TTS' },
  { value: 'ai', label: 'AI TTS' },
  { value: 'playlist', label: '批量与播放列表' },
]

// ===== Edge TTS =====
const edgeText = ref('欢迎使用 Edge 语音合成，输入文本后选择发音人即可生成高质量神经网络语音。')
const edgeVoice = ref('zh-CN-XiaoxiaoNeural')
const edgeRate = ref(1)
const edgePitch = ref(1)
const edgeVolume = ref(1)
const edgeSynthesizing = ref(false)

// ===== AI TTS =====
const aiText = ref('欢迎使用 AI 语音合成，输入文本后选择音色与风格指令，即可生成富有表现力的神经网络语音。')
const aiModelId = ref<number | null>(null)
const aiVoice = ref('冰糖')
const aiStyle = ref('')
const aiGenerating = ref(false)
const models = ref<AiModel[]>([])
const modelsLoading = ref(false)

// ===== Shared =====
const audioUrl = ref<string | null>(null)
const recentRecords = ref<TtsRecord[]>([])
const historyLoadingId = ref<number | null>(null)
const notice = ref<{ text: string; tone: 'neutral' | 'warning' | 'error' } | null>(null)
const confirmAction = ref<'record' | 'playlist' | null>(null)
const confirmRecord = ref<TtsRecord | null>(null)
let noticeTimer: number | null = null

function showNotice(text: string, tone: 'neutral' | 'warning' | 'error' = 'neutral') {
  notice.value = { text, tone }
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = null
    noticeTimer = null
  }, 2800)
}

const confirmVisible = computed({
  get: () => confirmAction.value !== null,
  set: (open: boolean) => {
    if (!open) {
      confirmAction.value = null
      confirmRecord.value = null
    }
  },
})

const confirmTitle = computed(() =>
  confirmAction.value === 'playlist' ? '删除这个播放列表？' : '删除这条合成记录？',
)
const confirmDescription = computed(() =>
  confirmAction.value === 'playlist'
    ? '播放列表及其中的音轨将被移除，此操作无法撤销。'
    : '这条合成记录及对应音频将被移除，此操作无法撤销。',
)

const edgeCanSynthesize = computed(() => edgeText.value.trim().length > 0 && !edgeSynthesizing.value)
const aiCanGenerate = computed(() => aiText.value.trim().length > 0 && aiModelId.value !== null && !aiGenerating.value)
const hasModel = computed(() => models.value.length > 0)

const modelLabel = (model: AiModel) =>
  model.providerName ? `${model.model}（${model.providerName}）` : model.model

function formatFileSize(bytes?: number): string {
  if (!bytes) return '-'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

function revokeAudioUrl() {
  if (audioUrl.value) {
    URL.revokeObjectURL(audioUrl.value)
    audioUrl.value = null
  }
}

async function loadModels() {
  modelsLoading.value = true
  try {
    const list = await getAiModelsByType('AUDIO')
    models.value = list
    const def = list.find((m) => m.isDefault === 1)
    aiModelId.value = def ? def.id : (list[0]?.id ?? null)
  } catch { /* interceptor handles */ } finally {
    modelsLoading.value = false
  }
}

async function loadRecentRecords() {
  try {
    const res = await getTtsRecordPage({ pageNum: 1, pageSize: 8 })
    recentRecords.value = res.records
  } catch { /* silent */ }
}

async function handleEdgeSynthesize() {
  if (!edgeCanSynthesize.value) return
  revokeAudioUrl()
  edgeSynthesizing.value = true
  try {
    const blob = await synthesizeEdgeTts({
      text: edgeText.value,
      voice: edgeVoice.value as string,
      rate: edgeRate.value,
      pitch: edgePitch.value,
      volume: edgeVolume.value,
    })
    audioUrl.value = URL.createObjectURL(blob)
    showNotice('语音合成成功')
    loadRecentRecords()
  } catch { /* interceptor handles */ } finally {
    edgeSynthesizing.value = false
  }
}

async function handleAiGenerate() {
  if (!aiCanGenerate.value) return
  if (!authStore.isLogin) {
    showNotice('AI 语音合成需登录后使用', 'warning')
    return
  }
  revokeAudioUrl()
  aiGenerating.value = true
  try {
    const blob = await synthesizeAiTts({
      modelId: aiModelId.value!,
      text: aiText.value,
      voice: aiVoice.value as string,
      style: aiStyle.value.trim() || undefined,
    })
    audioUrl.value = URL.createObjectURL(blob)
    showNotice('AI 语音合成成功')
    loadRecentRecords()
  } catch { /* interceptor handles */ } finally {
    aiGenerating.value = false
  }
}

async function handlePlayFromHistory(row: TtsRecord) {
  historyLoadingId.value = row.id
  revokeAudioUrl()
  try {
    const blob = await getTtsRecordAudio(row.id)
    audioUrl.value = URL.createObjectURL(blob)
  } catch { /* interceptor handles */ } finally {
    historyLoadingId.value = null
  }
}

async function handleDeleteRecord(row: TtsRecord) {
  confirmAction.value = null
  confirmRecord.value = null
  try {
    await deleteTtsRecord(row.id)
    recentRecords.value = recentRecords.value.filter((r) => r.id !== row.id)
    showNotice('已删除')
  } catch { /* interceptor handles */ }
}

async function handleDownloadFromHistory(row: TtsRecord) {
  historyLoadingId.value = row.id
  try {
    const blob = await getTtsRecordAudio(row.id)
    const url = URL.createObjectURL(blob)
    const ext = row.audioFormat === 'wav' ? 'wav' : 'mp3'
    const a = document.createElement('a')
    a.href = url
    a.download = `tts_${row.id}_${row.voice}.${ext}`
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    URL.revokeObjectURL(url)
  } catch { /* interceptor handles */ } finally {
    historyLoadingId.value = null
  }
}

function handleDownload() {
  if (!audioUrl.value) return
  const ext = activeTab.value === 'ai' ? 'wav' : 'mp3'
  const a = document.createElement('a')
  a.href = audioUrl.value
  a.download = `tts_${Date.now()}.${ext}`
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
}

function goToAiConfig() {
  router.push('/ai/config')
}

onMounted(() => {
  loadModels()
  // 最近合成为公共墙（游客可读），播放列表仅登录用户
  loadRecentRecords()
  if (authStore.isLogin) {
    loadPlaylists()
  }
})

// ===== 批量合成 / 播放列表（06） =====
const batchTitle = ref('')
const batchTexts = ref('')
const batchSynthesizing = ref(false)
const playlists = ref<{ id: number; title: string }[]>([])
const playlistOptions = computed(() => playlists.value.map((p) => ({ label: p.title, value: p.id })))
const selectedPlaylistId = ref<number | null>(null)
const currentDetail = ref<TtsPlaylistDetail | null>(null)
const currentTrackIndex = ref(-1)
const playlistAudioUrl = ref<string | null>(null)

async function loadPlaylists() {
  try {
    const res = await getTtsPlaylists(1, 50)
    playlists.value = res.records
  } catch {
    // 拦截器已提示
  }
}

async function handleBatchSynthesize() {
  if (!authStore.isLogin) {
    showNotice('请先登录', 'warning')
    return
  }
  const texts = batchTexts.value.split('\n').map((t) => t.trim()).filter(Boolean)
  if (!texts.length) {
    showNotice('请至少输入一段文本', 'warning')
    return
  }
  batchSynthesizing.value = true
  try {
    await batchSynthesizeTts({
      title: batchTitle.value.trim() || undefined,
      texts,
      voice: edgeVoice.value as string,
      rate: edgeRate.value,
      pitch: edgePitch.value,
      volume: edgeVolume.value,
    })
    showNotice('批量合成完成，已生成播放列表')
    batchTexts.value = ''
    await loadPlaylists()
    if (playlists.value.length) {
      selectedPlaylistId.value = playlists.value[0].id
      await onPlaylistChange(selectedPlaylistId.value)
    }
  } catch {
    // 拦截器已提示
  } finally {
    batchSynthesizing.value = false
  }
}

async function onPlaylistChange(id: number) {
  selectedPlaylistId.value = id
  currentTrackIndex.value = -1
  if (playlistAudioUrl.value) {
    URL.revokeObjectURL(playlistAudioUrl.value)
    playlistAudioUrl.value = null
  }
  try {
    currentDetail.value = await getTtsPlaylist(id)
  } catch {
    // 拦截器已提示
  }
}

async function playTrack(i: number) {
  if (!currentDetail.value) return
  const t = currentDetail.value.tracks[i]
  currentTrackIndex.value = i
  try {
    const blob = await getTtsTrackAudio(t.id)
    if (playlistAudioUrl.value) URL.revokeObjectURL(playlistAudioUrl.value)
    playlistAudioUrl.value = URL.createObjectURL(blob)
  } catch {
    // 拦截器已提示
  }
}

function onTrackEnded() {
  if (!currentDetail.value) return
  if (currentTrackIndex.value < currentDetail.value.tracks.length - 1) {
    playTrack(currentTrackIndex.value + 1)
  }
}

async function handleDeletePlaylist() {
  if (!selectedPlaylistId.value) return
  try {
    await deleteTtsPlaylist(selectedPlaylistId.value)
    showNotice('已删除播放列表')
    currentDetail.value = null
    selectedPlaylistId.value = null
    if (playlistAudioUrl.value) {
      URL.revokeObjectURL(playlistAudioUrl.value)
      playlistAudioUrl.value = null
    }
    await loadPlaylists()
  } catch {
    // 拦截器已提示
  } finally {
    confirmAction.value = null
  }
}

function requestDeleteRecord(row: TtsRecord) {
  confirmRecord.value = row
  confirmAction.value = 'record'
}

async function confirmDangerAction() {
  if (confirmAction.value === 'record' && confirmRecord.value) {
    await handleDeleteRecord(confirmRecord.value)
    return
  }
  if (confirmAction.value === 'playlist') await handleDeletePlaylist()
}

onBeforeUnmount(() => {
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  revokeAudioUrl()
  if (playlistAudioUrl.value) URL.revokeObjectURL(playlistAudioUrl.value)
})
</script>

<template>
  <main class="mx-auto flex w-full max-w-7xl min-w-0 flex-col gap-6 pb-8">
    <header class="flex flex-col gap-1.5">
      <h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">语音合成</h1>
      <p class="m-0 text-sm leading-7 text-muted-foreground">
        使用 Edge 或 AI 合成语音，并将结果保存为音频。
      </p>
    </header>

    <div
      v-if="notice"
      class="flex items-center justify-between gap-3 rounded-md border border-solid px-3 py-2 text-sm"
      :class="notice.tone === 'error'
        ? 'border-destructive/30 bg-destructive/10 text-destructive'
        : notice.tone === 'warning'
          ? 'border-warning/30 bg-warning/10 text-warning'
          : 'border-border bg-muted text-foreground'"
      role="status"
      aria-live="polite"
    >
      <span>{{ notice.text }}</span>
      <button type="button" class="ui-focus rounded-sm px-1 text-current" aria-label="关闭提示" @click="notice = null">
        ×
      </button>
    </div>

    <div class="grid min-w-0 gap-5 lg:grid-cols-[minmax(0,1.25fr)_minmax(18rem,0.75fr)] lg:items-start">
      <Card class="min-w-0 p-5 sm:p-6">
        <Tabs v-model="activeTab" :items="tabItems">
          <template #content-edge>
            <div class="flex flex-col gap-5">
              <p class="m-0 text-sm leading-6 text-muted-foreground">
                基于 Microsoft Edge 在线神经网络语音合成，支持多种中文发音人，输出 MP3 音频。
              </p>

              <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                合成文本
                <Textarea
                  v-model="edgeText"
                  rows="7"
                  maxlength="2000"
                  placeholder="请输入需要合成语音的文本"
                  class="min-h-40 resize-y"
                />
                <span class="self-end text-xs font-normal text-muted-foreground">
                  {{ edgeText.length }} / 2000
                </span>
              </label>

              <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                发音人
                <select
                  v-model="edgeVoice"
                  class="ui-focus h-10 w-full rounded-md border border-solid border-input bg-card px-3 text-sm text-foreground"
                  aria-label="发音人"
                >
                  <optgroup v-for="group in ttsVoiceGroups" :key="group.key" :label="group.label">
                    <option v-for="voice in group.children" :key="voice.value" :value="voice.value">
                      {{ voice.label }}
                    </option>
                  </optgroup>
                </select>
              </label>

              <div class="grid gap-4 border-t border-solid border-border/80 pt-5 sm:grid-cols-3">
                <label class="flex min-w-0 flex-col gap-2 text-sm">
                  <span class="flex items-center justify-between gap-2 font-medium text-foreground">
                    语速
                    <Badge variant="secondary">{{ edgeRate.toFixed(1) }}x</Badge>
                  </span>
                  <input
                    v-model.number="edgeRate"
                    class="ui-focus w-full accent-primary"
                    type="range"
                    min="0.5"
                    max="2"
                    step="0.1"
                    aria-label="语速"
                  />
                </label>
                <label class="flex min-w-0 flex-col gap-2 text-sm">
                  <span class="flex items-center justify-between gap-2 font-medium text-foreground">
                    音调
                    <Badge variant="secondary">{{ edgePitch.toFixed(1) }}</Badge>
                  </span>
                  <input
                    v-model.number="edgePitch"
                    class="ui-focus w-full accent-primary"
                    type="range"
                    min="0"
                    max="2"
                    step="0.1"
                    aria-label="音调"
                  />
                </label>
                <label class="flex min-w-0 flex-col gap-2 text-sm">
                  <span class="flex items-center justify-between gap-2 font-medium text-foreground">
                    音量
                    <Badge variant="secondary">{{ Math.round(edgeVolume * 100) }}%</Badge>
                  </span>
                  <input
                    v-model.number="edgeVolume"
                    class="ui-focus w-full accent-primary"
                    type="range"
                    min="0"
                    max="1"
                    step="0.1"
                    aria-label="音量"
                  />
                </label>
              </div>

              <div class="flex flex-wrap gap-2 border-t border-solid border-border/80 pt-5">
                <Button :disabled="!edgeCanSynthesize" :aria-busy="edgeSynthesizing" @click="handleEdgeSynthesize">
                  <component :is="iconMap.sparkles" class="size-4" />
                  {{ edgeSynthesizing ? '合成中…' : '合成语音' }}
                </Button>
                <Button variant="outline" :disabled="!audioUrl" @click="handleDownload">
                  <component :is="iconMap.download" class="size-4" />
                  下载 MP3
                </Button>
              </div>
            </div>
          </template>

          <template #content-ai>
            <div class="flex flex-col gap-5">
              <p class="m-0 text-sm leading-6 text-muted-foreground">
                基于 MiMo-V2.5-TTS 神经网络语音合成，支持预置音色与自然语言风格控制，输出 WAV 音频，需登录。
              </p>

              <div
                v-if="!hasModel && !modelsLoading"
                class="flex flex-wrap items-center gap-2 rounded-md border border-solid border-warning/30 bg-warning/10 px-3 py-2 text-sm text-warning"
              >
                暂无可用 AUDIO 类型模型，请先添加模型。
                <button type="button" class="ui-focus rounded-sm font-medium underline underline-offset-2" @click="goToAiConfig">
                  前往 AI 配置
                </button>
              </div>

              <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                合成文本
                <Textarea
                  v-model="aiText"
                  rows="7"
                  maxlength="2000"
                  placeholder="请输入需要合成语音的文本"
                  class="min-h-40 resize-y"
                />
                <span class="self-end text-xs font-normal text-muted-foreground">
                  {{ aiText.length }} / 2000
                </span>
              </label>

              <div class="grid gap-4 sm:grid-cols-2">
                <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                  AI 模型
                  <select
                    v-model="aiModelId"
                    class="ui-focus h-10 w-full rounded-md border border-solid border-input bg-card px-3 text-sm text-foreground disabled:cursor-not-allowed disabled:opacity-50"
                    :disabled="modelsLoading"
                    aria-label="AI 模型"
                  >
                    <option :value="null">{{ modelsLoading ? '模型加载中…' : '选择 AUDIO 类型模型' }}</option>
                    <option v-for="model in models" :key="model.id" :value="model.id">
                      {{ modelLabel(model) }}
                    </option>
                  </select>
                </label>
                <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                  预置音色
                  <select
                    v-model="aiVoice"
                    class="ui-focus h-10 w-full rounded-md border border-solid border-input bg-card px-3 text-sm text-foreground"
                    aria-label="预置音色"
                  >
                    <optgroup v-for="group in mimoVoiceGroups" :key="group.key" :label="group.label">
                      <option v-for="voice in group.children" :key="voice.value" :value="voice.value">
                        {{ voice.label }}
                      </option>
                    </optgroup>
                  </select>
                </label>
              </div>

              <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                风格指令（可选）
                <Textarea
                  v-model="aiStyle"
                  rows="3"
                  maxlength="500"
                  placeholder="用自然语言描述风格，如：轻快上扬，语速稍快。可留空。"
                />
              </label>

              <div class="flex flex-wrap gap-2 border-t border-solid border-border pt-4">
                <Button :disabled="!aiCanGenerate" :aria-busy="aiGenerating" @click="handleAiGenerate">
                  <component :is="iconMap.sparkles" class="size-4" />
                  {{ aiGenerating ? '合成中…' : '生成语音' }}
                </Button>
                <Button variant="outline" :disabled="!audioUrl" @click="handleDownload">
                  <component :is="iconMap.download" class="size-4" />
                  下载 WAV
                </Button>
              </div>
            </div>
          </template>

          <template #content-playlist>
            <div class="flex flex-col gap-5">
              <p class="m-0 text-sm leading-6 text-muted-foreground">
                多段文本逐条合成，自动归入一个播放列表，可顺序连续播放，需登录。
              </p>

              <label class="flex max-w-md flex-col gap-2 text-sm font-medium text-foreground">
                播放列表标题（可选）
                <Input v-model="batchTitle" maxlength="200" placeholder="如：晨间播客" />
              </label>

              <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                多段文本（每行一段）
                <Textarea
                  v-model="batchTexts"
                  rows="7"
                  placeholder="第一行&#10;第二行&#10;第三行"
                  class="min-h-40 resize-y"
                />
              </label>

              <p class="m-0 rounded-md border border-solid border-warning/30 bg-warning/10 px-3 py-2 text-sm leading-6 text-warning">
                将使用当前 Edge 发音人「{{ getVoiceLabel(edgeVoice) }}」与语速、音调、音量逐段合成。
              </p>

              <div class="flex flex-wrap gap-2 border-t border-solid border-border pt-4">
                <Button :disabled="!authStore.isLogin" :aria-busy="batchSynthesizing" @click="handleBatchSynthesize">
                  {{ batchSynthesizing ? '合成中…' : '批量合成' }}
                </Button>
                <Button v-if="!authStore.isLogin" variant="outline" @click="showNotice('请先登录', 'warning')">
                  登录后可用
                </Button>
              </div>

              <div class="border-t border-solid border-border pt-4">
                <label class="flex flex-col gap-2 text-sm font-medium text-foreground">
                  我的播放列表
                  <select
                    :value="selectedPlaylistId ?? ''"
                    class="ui-focus h-10 w-full max-w-md rounded-md border border-solid border-input bg-card px-3 text-sm text-foreground"
                    aria-label="我的播放列表"
                    @change="onPlaylistChange(Number(($event.target as HTMLSelectElement).value))"
                  >
                    <option value="">选择播放列表</option>
                    <option v-for="playlist in playlists" :key="playlist.id" :value="playlist.id">
                      {{ playlist.title }}
                    </option>
                  </select>
                </label>
              </div>

              <div v-if="currentDetail" class="flex flex-col gap-3">
                <div class="flex flex-wrap items-center gap-2">
                  <h2 class="m-0 text-base font-semibold text-foreground">{{ currentDetail.title }}</h2>
                  <Badge variant="secondary">{{ currentDetail.tracks.length }} 段</Badge>
                  <Button variant="ghost" size="sm" class="ml-auto text-destructive" @click="confirmAction = 'playlist'">
                    删除播放列表
                  </Button>
                </div>
                <ol class="m-0 flex list-none flex-col gap-1 p-0">
                  <li
                    v-for="(track, index) in currentDetail.tracks"
                    :key="track.id"
                    class="flex min-w-0 items-center gap-3 rounded-md px-2 py-2"
                    :class="currentTrackIndex === index ? 'bg-accent text-accent-foreground' : 'text-foreground'"
                  >
                    <span class="w-5 shrink-0 text-right text-xs tabular-nums text-muted-foreground">{{ index + 1 }}</span>
                    <span class="min-w-0 flex-1 truncate text-sm">{{ track.title || '未命名音轨' }}</span>
                    <Button size="sm" :variant="currentTrackIndex === index ? 'default' : 'outline'" @click="playTrack(index)">
                      {{ currentTrackIndex === index ? '播放中' : '播放' }}
                    </Button>
                  </li>
                </ol>
                <audio
                  v-if="playlistAudioUrl"
                  :src="playlistAudioUrl"
                  controls
                  autoplay
                  class="w-full"
                  aria-label="播放列表音轨"
                  @ended="onTrackEnded"
                />
              </div>
              <Empty v-else title="暂无播放列表" description="先批量合成一个播放列表。" />
            </div>
          </template>
        </Tabs>
      </Card>

      <aside class="flex min-w-0 flex-col gap-5 lg:sticky lg:top-4">
        <Card class="p-4 sm:p-5">
          <div class="flex items-center justify-between gap-3">
            <h2 class="m-0 text-base font-semibold text-foreground">音频预览</h2>
            <Badge v-if="audioUrl" variant="success">可播放</Badge>
          </div>
          <audio v-if="audioUrl" :src="audioUrl" controls class="mt-4 w-full" aria-label="合成音频预览" />
          <Empty v-else class="mt-4" title="还没有音频" description="合成后将在这里播放，可试听并下载。" />
        </Card>

        <Card class="min-w-0 p-4 sm:p-5">
          <div class="flex items-center justify-between gap-3">
            <h2 class="m-0 text-base font-semibold text-foreground">最近合成</h2>
            <span class="text-xs text-muted-foreground">{{ recentRecords.length }} 条</span>
          </div>
          <Empty v-if="!recentRecords.length" class="mt-4" title="暂无合成记录" />
          <ul v-else class="m-0 mt-3 flex list-none flex-col p-0">
            <li
              v-for="record in recentRecords"
              :key="record.id"
              class="flex min-w-0 flex-col gap-2 border-t border-solid border-border py-3 first:border-t-0 first:pt-0"
            >
              <p class="m-0 line-clamp-2 text-sm leading-6 text-foreground">{{ record.text }}</p>
              <div class="flex flex-wrap items-center gap-1.5 text-xs text-muted-foreground">
                <Badge :variant="record.audioFormat === 'wav' ? 'secondary' : 'success'">
                  {{ record.audioFormat === 'wav' ? 'AI' : 'Edge' }}
                </Badge>
                <span>{{ getVoiceLabel(record.voice) }}</span>
                <span aria-hidden="true">·</span>
                <span>{{ formatFileSize(record.fileSize) }}</span>
                <span aria-hidden="true">·</span>
                <time>{{ formatTime(record.createTime) }}</time>
              </div>
              <div class="flex flex-wrap gap-1">
                <Button
                  size="sm"
                  variant="ghost"
                  :disabled="historyLoadingId === record.id"
                  @click="handlePlayFromHistory(record)"
                >
                  <component :is="iconMap.play" class="size-4" />
                  {{ historyLoadingId === record.id ? '加载中…' : '试听' }}
                </Button>
                <Button
                  size="sm"
                  variant="ghost"
                  :disabled="historyLoadingId === record.id"
                  @click="handleDownloadFromHistory(record)"
                >
                  <component :is="iconMap.download" class="size-4" />
                  下载
                </Button>
                <Button
                  v-if="authStore.isAdmin"
                  size="sm"
                  variant="ghost"
                  class="text-destructive"
                  @click="requestDeleteRecord(record)"
                >
                  <component :is="iconMap.trash" class="size-4" />
                  删除
                </Button>
              </div>
            </li>
          </ul>
        </Card>
      </aside>
    </div>

    <Dialog
      v-model:open="confirmVisible"
      :title="confirmTitle"
      :description="confirmDescription"
      class="max-w-md"
    >
      <template #footer>
        <Button variant="outline" @click="confirmVisible = false">取消</Button>
        <Button variant="destructive" @click="confirmDangerAction">确认删除</Button>
      </template>
    </Dialog>
  </main>
</template>
