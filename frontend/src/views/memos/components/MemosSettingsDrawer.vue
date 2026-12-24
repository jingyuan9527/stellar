<script setup lang="ts">
// 设置抽屉：状态自持，每次打开重新读取，避免展示陈旧配置。
import { reactive, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Input from '@/components/ui/input/Input.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import {
  getMemosConfig, saveMemosConfig, getMemosWebhookConfig, saveMemosWebhookSecret,
} from '@/api/memos'
import type { MemosConfig } from '@/types/api'
import { iconMap } from '@/utils/icons'

const show = defineModel<boolean>('show', { default: false })
const props = defineProps<{ width?: number | string }>()

const config = reactive<MemosConfig & { token: string }>({
  baseUrl: '',
  tokenConfigured: false,
  token: '',
  promptTemplate: '',
})
const configLoading = ref(false)

async function loadConfig() {
  configLoading.value = true
  try {
    const c = await getMemosConfig()
    config.baseUrl = c.baseUrl
    config.tokenConfigured = c.tokenConfigured
    config.promptTemplate = c.promptTemplate
  } finally {
    configLoading.value = false
  }
}

async function handleSaveConfig() {
  await saveMemosConfig({
    baseUrl: config.baseUrl || undefined,
    token: config.token || undefined,
    promptTemplate: config.promptTemplate,
  })
  window.$message?.success('配置已保存')
  config.token = ''
  await loadConfig()
}

const webhookUrl = ref('')
const webhookSecretConfigured = ref(false)
const webhookSecret = ref('')
const webhookSaving = ref(false)

function buildWebhookUrl() {
  return `${window.location.origin}/memos/webhook`
}

async function loadWebhookConfig() {
  webhookUrl.value = buildWebhookUrl()
  const c = await getMemosWebhookConfig()
  webhookSecretConfigured.value = c.secretConfigured
}

async function handleSaveWebhookSecret() {
  if (!webhookSecret.value.trim()) return
  webhookSaving.value = true
  try {
    await saveMemosWebhookSecret(webhookSecret.value.trim())
    window.$message?.success('Webhook 密钥已保存')
    webhookSecret.value = ''
    await loadWebhookConfig()
  } finally {
    webhookSaving.value = false
  }
}

async function copyWebhookUrl() {
  try {
    await navigator.clipboard.writeText(webhookUrl.value)
    window.$message?.success('已复制回调地址')
  } catch {
    window.$message?.error('复制失败')
  }
}

watch(show, (value) => {
  if (value) {
    loadConfig()
    loadWebhookConfig()
  }
})
</script>

<template>
  <Drawer
    v-model:open="show"
    title="Memos 设置"
    :class="props.width ? '' : 'w-[min(660px,100vw)] max-w-[100vw]'"
    :style="props.width ? { width: typeof props.width === 'number' ? `${props.width}px` : props.width } : undefined"
  >
    <div class="space-y-4">
      <section class="rounded-xl border border-solid border-border bg-card p-4">
        <h2 class="m-0 text-sm font-semibold text-foreground">同步配置</h2>
        <div class="mt-4 grid gap-3">
          <label class="grid gap-1.5 text-sm text-muted-foreground">
            域名
            <Input v-model="config.baseUrl" placeholder="https://memo.booksy.cf" :disabled="configLoading" />
          </label>
          <label class="grid gap-1.5 text-sm text-muted-foreground">
            Token
            <Input
              v-model="config.token"
              type="password"
              autocomplete="off"
              :placeholder="config.tokenConfigured ? '已配置（留空不修改）' : '请输入 Memos API Token'"
              :disabled="configLoading"
            />
          </label>
          <label class="grid gap-1.5 text-sm text-muted-foreground">
            打标提示词
            <Textarea
              v-model="config.promptTemplate"
              class="min-h-28 resize-y"
              placeholder="支持 {{content}} 占位符替换笔记内容"
              :disabled="configLoading"
            />
          </label>
          <div>
            <Button :disabled="configLoading" @click="handleSaveConfig">
              {{ configLoading ? '读取中…' : '保存配置' }}
            </Button>
          </div>
        </div>
      </section>

      <section class="rounded-xl border border-solid border-border bg-card p-4">
        <h2 class="m-0 text-sm font-semibold text-foreground">Webhook 实时同步</h2>
        <div class="mt-4 grid gap-3">
          <label class="grid gap-1.5 text-sm text-muted-foreground">
            回调地址
            <div class="flex gap-2">
              <Input :model-value="webhookUrl" readonly class="min-w-0 flex-1" />
              <Button variant="outline" :disabled="!webhookUrl" @click="copyWebhookUrl">
                <component :is="iconMap.copy" class="size-4" aria-hidden="true" />
                复制
              </Button>
            </div>
          </label>
          <label class="grid gap-1.5 text-sm text-muted-foreground">
            签名密钥
            <Input
              v-model="webhookSecret"
              type="password"
              autocomplete="off"
              :placeholder="webhookSecretConfigured ? '已配置（留空不修改）' : '请输入 webhook 签名密钥'"
            />
          </label>
          <div>
            <Button :disabled="webhookSaving || !webhookSecret.trim()" @click="handleSaveWebhookSecret">
              {{ webhookSaving ? '保存中…' : '保存密钥' }}
            </Button>
          </div>
          <p class="m-0 rounded-md bg-muted px-3 py-2 text-sm leading-6 text-muted-foreground">
            在 Memos 设置 → 我的 Webhooks 中新建回调：URL 填上面的回调地址，创建后复制签名密钥（whsec_ 开头）填到这里保存。
            此后 Memos 创建/更新/删除笔记时实时推送到本地，与「立即同步」并行、互不影响。
          </p>
        </div>
      </section>
    </div>
  </Drawer>
</template>
