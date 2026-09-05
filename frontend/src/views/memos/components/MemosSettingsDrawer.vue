<script setup lang="ts">
// Memos 设置抽屉：同步配置（域名/Token/打标提示词）+ Webhook 实时同步配置。
// 状态自持：每次打开重新拉取，避免陈旧快照。
import { reactive, ref, watch } from 'vue'
import { NAlert, NButton, NCard, NDrawer, NDrawerContent, NForm, NFormItem, NInput, NSpace, useMessage } from 'naive-ui'
import {
  getMemosConfig, saveMemosConfig, getMemosWebhookConfig, saveMemosWebhookSecret,
} from '@/api/memos'
import type { MemosConfig } from '@/types/api'

const show = defineModel<boolean>('show', { default: false })

const props = defineProps<{ width?: number | string }>()

const message = useMessage()

// ===== 同步配置 =====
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
  message.success('配置已保存')
  config.token = ''
  await loadConfig()
}

// ===== Webhook 配置 =====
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
    message.success('Webhook 密钥已保存')
    webhookSecret.value = ''
    await loadWebhookConfig()
  } finally {
    webhookSaving.value = false
  }
}

async function copyWebhookUrl() {
  try {
    await navigator.clipboard.writeText(webhookUrl.value)
    message.success('已复制回调地址')
  } catch {
    message.error('复制失败')
  }
}

watch(show, (v) => {
  if (v) {
    loadConfig()
    loadWebhookConfig()
  }
})
</script>

<template>
  <NDrawer :show="show" :width="props.width ?? 660" @update:show="(v: boolean) => (show = v)">
    <NDrawerContent title="Memos 设置" :native-scrollbar="false" closable>
      <NSpace vertical :size="16">
        <NCard title="同步配置" size="small">
          <NForm label-placement="left" :label-width="90" :show-feedback="false">
            <NFormItem label="域名">
              <NInput v-model:value="config.baseUrl" placeholder="https://memo.booksy.cf" :disabled="configLoading" />
            </NFormItem>
            <NFormItem label="Token">
              <NInput v-model:value="config.token" type="password" show-password-on="click"
                :placeholder="config.tokenConfigured ? '已配置（留空不修改）' : '请输入 Memos API Token'" :disabled="configLoading" />
            </NFormItem>
            <NFormItem label="打标提示词">
              <NInput v-model:value="config.promptTemplate" type="textarea" :rows="4"
                placeholder="支持 \{\{content\}\} 占位符替换笔记内容" :disabled="configLoading" />
            </NFormItem>
            <NFormItem label=" ">
              <NButton type="primary" :loading="configLoading" @click="handleSaveConfig">保存配置</NButton>
            </NFormItem>
          </NForm>
        </NCard>

        <NCard title="Webhook 实时同步" size="small">
          <NForm label-placement="left" :label-width="90" :show-feedback="false">
            <NFormItem label="回调地址">
              <NSpace :size="8" style="width: 100%">
                <NInput :value="webhookUrl" readonly></NInput>
                <NButton size="small" :disabled="!webhookUrl" @click="copyWebhookUrl">复制</NButton>
              </NSpace>
            </NFormItem>
            <NFormItem label="签名密钥">
              <NInput v-model:value="webhookSecret" type="password" show-password-on="click"
                :placeholder="webhookSecretConfigured ? '已配置（留空不修改）' : '请输入 webhook 签名密钥'" />
            </NFormItem>
            <NFormItem label=" ">
              <NButton type="primary" :loading="webhookSaving" :disabled="!webhookSecret.trim()"
                @click="handleSaveWebhookSecret">保存密钥</NButton>
            </NFormItem>
          </NForm>
          <NAlert type="info" :bordered="false">
            在 Memos 设置 → 我的 Webhooks 中新建回调：URL 填上面的回调地址，创建后复制签名密钥（whsec_ 开头）填到这里保存。
            此后 Memos 创建/更新/删除笔记时实时推送到本地，与「立即同步」并行、互不影响。
          </NAlert>
        </NCard>
      </NSpace>
    </NDrawerContent>
  </NDrawer>
</template>
