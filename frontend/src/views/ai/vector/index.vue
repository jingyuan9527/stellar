<script setup lang="ts">
import { onMounted, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import { getVectorStoreConfig, saveVectorStoreConfig, testVectorStoreConfig } from '@/api/vector-store'
import type { VectorStoreConfig } from '@/api/vector-store'

const loading = ref(false)
const loadError = ref(false)
const saving = ref(false)
const testing = ref(false)
const form = ref<VectorStoreConfig>({ provider: 'memory', host: '', port: 6333, https: false, url: '', apiKey: null, hasApiKey: false, token: null, hasToken: false })
const apiKeyInput = ref('')
const tokenInput = ref('')
const formError = ref('')

function validate(): string {
  if (form.value.provider === 'qdrant' && !form.value.host.trim()) return '启用 Qdrant 时主机地址不能为空'
  if (form.value.provider === 'upstash' && !form.value.url.trim()) return '启用 Upstash 时索引 URL 不能为空'
  if (form.value.provider === 'qdrant' && (!Number.isInteger(form.value.port) || form.value.port < 1 || form.value.port > 65535)) return '端口必须在 1 到 65535 之间'
  return ''
}

async function load() {
  loading.value = true
  try {
    const cfg = await getVectorStoreConfig()
    form.value = { ...cfg, apiKey: null, token: null }
    apiKeyInput.value = ''
    tokenInput.value = ''
    loadError.value = false
  } catch {
    loadError.value = true
  } finally { loading.value = false }
}

function payload(): VectorStoreConfig {
  return { ...form.value, host: form.value.host.trim(), url: form.value.url.trim(), apiKey: apiKeyInput.value.trim() || null, token: tokenInput.value.trim() || null }
}

async function handleSave() {
  formError.value = validate()
  if (formError.value) return
  saving.value = true
  try { await saveVectorStoreConfig(payload()); window.$message?.success('已保存'); await load() } catch { /* 拦截器负责提示 */ } finally { saving.value = false }
}

async function handleSaveAndTest() {
  formError.value = validate()
  if (formError.value) return
  testing.value = true
  try {
    const ok = await testVectorStoreConfig(payload())
    if (ok) { window.$message?.success('连通正常，配置已生效'); await load() }
    else window.$message?.error('连通失败：检查服务是否启动、地址端口与密钥是否正确（详情见后端日志）')
  } catch { /* 拦截器负责提示 */ } finally { testing.value = false }
}

onMounted(load)
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">向量库配置</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">RAG 稠密检索的存储源与连接设置。</p></header>
    <Card class="p-5">
      <div class="mb-5 rounded-md border border-solid border-border bg-muted/40 p-3 text-sm leading-6 text-muted-foreground">
        默认使用内存余弦。切换到 Qdrant 或 Upstash Vector 后，新写入的向量会双写至外部库；外部源不可用时自动回退内存余弦。切换后建议对各知识库/备忘执行一次「重建索引」。
      </div>
      <ErrorState v-if="loadError" @retry="load" />
      <div v-else-if="loading" class="max-w-xl space-y-3"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <form v-else class="max-w-xl space-y-5" @submit.prevent="handleSave">
        <fieldset class="space-y-2">
          <legend class="mb-2 text-sm font-medium">存储源</legend>
          <div class="flex flex-wrap gap-2">
            <label v-for="option in [{ value: 'memory', label: '内存余弦' }, { value: 'qdrant', label: 'Qdrant' }, { value: 'upstash', label: 'Upstash Vector' }]" :key="option.value" class="cursor-pointer rounded-md border border-solid px-3 py-2 text-sm" :class="form.provider === option.value ? 'border-primary bg-primary/10 text-primary' : 'border-border text-muted-foreground'">
              <input v-model="form.provider" type="radio" name="provider" :value="option.value" class="sr-only" />{{ option.label }}
            </label>
          </div>
        </fieldset>

        <template v-if="form.provider === 'qdrant'">
          <label class="block text-sm font-medium">主机地址<Input v-model="form.host" class="mt-1.5" placeholder="如 127.0.0.1 或 qdrant.internal" /></label>
          <div class="grid gap-4 sm:grid-cols-[12rem_1fr]">
            <label class="block text-sm font-medium">HTTP 端口<Input v-model="form.port" class="mt-1.5" type="number" min="1" max="65535" /></label>
            <label class="flex items-center gap-2 self-end pb-2 text-sm font-medium"><input v-model="form.https" type="checkbox" class="size-4 accent-primary" /> HTTPS</label>
          </div>
          <label class="block text-sm font-medium">API Key<Input v-model="apiKeyInput" class="mt-1.5" type="password" autocomplete="off" :placeholder="form.hasApiKey ? '已配置（留空保持不变）' : '未配置（Qdrant 未设认证可留空）'" /></label>
        </template>
        <template v-if="form.provider === 'upstash'">
          <label class="block text-sm font-medium">索引 URL<Input v-model="form.url" class="mt-1.5" placeholder="如 https://demo-abc123.upstash.io（控制台索引页复制 REST URL）" /></label>
          <label class="block text-sm font-medium">REST Token<Input v-model="tokenInput" class="mt-1.5" type="password" autocomplete="off" :placeholder="form.hasToken ? '已配置（留空保持不变）' : '未配置（控制台索引页复制 token）'" /></label>
        </template>
        <p v-if="formError" class="m-0 text-sm text-destructive" role="alert">{{ formError }}</p>
        <div class="flex flex-wrap gap-2"><Button type="submit" :disabled="saving">{{ saving ? '保存中…' : '保存' }}</Button><Button v-if="form.provider !== 'memory'" variant="outline" :disabled="testing" @click="handleSaveAndTest">{{ testing ? '测试中…' : '保存并测试连通' }}</Button></div>
      </form>
    </Card>
  </div>
</template>
