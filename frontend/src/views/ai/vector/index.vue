<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  NAlert, NButton, NCard, NForm, NFormItem, NInput, NInputNumber,
  NRadioButton, NRadioGroup, NSpace, NSwitch, useMessage,
} from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import {
  getVectorStoreConfig, saveVectorStoreConfig, testVectorStoreConfig,
} from '@/api/vector-store'
import type { VectorStoreConfig } from '@/api/vector-store'

const message = useMessage()

const loading = ref(false)
const loadError = ref(false)
const saving = ref(false)
const testing = ref(false)
const formRef = ref<FormInst | null>(null)

const form = ref<VectorStoreConfig>({
  provider: 'memory',
  host: '',
  port: 6333,
  https: false,
  url: '',
  apiKey: null,
  hasApiKey: false,
  token: null,
  hasToken: false,
})

// 密钥输入框独立承载（v-model 不可写表达式；null 语义=保持不变，空输入即保持）
const apiKeyInput = ref('')
const tokenInput = ref('')

const rules: FormRules = {
  host: [{
    validator: (_r, _v: string) => form.value.provider !== 'qdrant' || !!form.value.host.trim(),
    message: '启用 Qdrant 时主机地址不能为空',
    trigger: ['blur', 'input'],
  }],
  url: [{
    validator: (_r, _v: string) => form.value.provider !== 'upstash' || !!form.value.url.trim(),
    message: '启用 Upstash 时索引 URL 不能为空',
    trigger: ['blur', 'input'],
  }],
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
    // 页面级错误占位 + 重试
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function payload(): VectorStoreConfig {
  return {
    ...form.value,
    host: form.value.host.trim(),
    url: form.value.url.trim(),
    apiKey: apiKeyInput.value.trim() ? apiKeyInput.value.trim() : null,
    token: tokenInput.value.trim() ? tokenInput.value.trim() : null,
  }
}

async function handleSave() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    await saveVectorStoreConfig(payload())
    message.success('已保存')
    await load()
  } catch {
    // 错误已由拦截器提示
  } finally {
    saving.value = false
  }
}

async function handleSaveAndTest() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  testing.value = true
  try {
    const ok = await testVectorStoreConfig(payload())
    if (ok) {
      message.success('连通正常，配置已生效')
      await load()
    } else {
      message.error('连通失败：检查服务是否启动、地址端口与密钥是否正确（详情见后端日志）')
    }
  } catch {
    // 错误已由拦截器提示
  } finally {
    testing.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="vector-store-page">
    <NCard title="向量库配置" :bordered="false">
      <NSpace vertical :size="12">
        <NAlert type="info" :bordered="false">
          RAG 稠密检索的存储源。默认内存余弦；切换到 Qdrant 或 Upstash Vector 后新写入的向量双写至外部库，
          检索优先走外部源。外部集合尚未灌数据或故障时自动回退内存余弦，切换零感知、不阻断聊天。
          切换后建议对各知识库/备忘执行一次「重建索引」把历史向量灌入外部库。
          Upstash 为 Serverless 索引：需先在控制台创建 DENSE+COSINE 索引（维度与默认 Embedding 模型一致），
          再把索引 REST URL 与 token 填到这里。
        </NAlert>

        <StateError v-if="loadError" @retry="load" />

        <NForm
          v-else
          ref="formRef"
          :model="form"
          :rules="rules"
          label-placement="left"
          label-width="110"
          class="config-form"
        >
          <NFormItem label="存储源" path="provider">
            <NRadioGroup v-model:value="form.provider" name="provider">
              <NSpace :size="8" wrap>
                <NRadioButton value="memory">内存余弦</NRadioButton>
                <NRadioButton value="qdrant">Qdrant</NRadioButton>
                <NRadioButton value="upstash">Upstash Vector</NRadioButton>
              </NSpace>
            </NRadioGroup>
          </NFormItem>
          <template v-if="form.provider === 'qdrant'">
            <NFormItem label="主机地址" path="host">
              <NInput v-model:value="form.host" placeholder="如 127.0.0.1 或 qdrant.internal" />
            </NFormItem>
            <NFormItem label="HTTP 端口" path="port">
              <NInputNumber v-model:value="form.port" :min="1" :max="65535" style="width: 160px" />
            </NFormItem>
            <NFormItem label="HTTPS" path="https">
              <NSwitch v-model:value="form.https" />
            </NFormItem>
            <NFormItem label="API Key" path="apiKey">
              <NInput
                v-model:value="apiKeyInput"
                type="password"
                show-password-on="click"
                :placeholder="form.hasApiKey ? '已配置（留空保持不变）' : '未配置（Qdrant 未设认证可留空）'"
              />
            </NFormItem>
          </template>
          <template v-if="form.provider === 'upstash'">
            <NFormItem label="索引 URL" path="url">
              <NInput
                v-model:value="form.url"
                placeholder="如 https://demo-abc123.upstash.io（控制台索引页复制 REST URL）"
              />
            </NFormItem>
            <NFormItem label="REST Token" path="token">
              <NInput
                v-model:value="tokenInput"
                type="password"
                show-password-on="click"
                :placeholder="form.hasToken ? '已配置（留空保持不变）' : '未配置（控制台索引页复制 token）'"
              />
            </NFormItem>
          </template>
          <NSpace :size="8" wrap>
            <NButton type="primary" :loading="saving" @click="handleSave">保存</NButton>
            <NButton
              v-if="form.provider === 'qdrant' || form.provider === 'upstash'"
              :loading="testing"
              @click="handleSaveAndTest"
            >
              保存并测试连通
            </NButton>
          </NSpace>
        </NForm>
      </NSpace>
    </NCard>
  </div>
</template>

<style scoped>
.vector-store-page {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.config-form {
  max-width: 560px;
}
</style>