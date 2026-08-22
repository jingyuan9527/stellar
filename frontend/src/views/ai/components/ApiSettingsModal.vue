<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  NModal, NForm, NFormItem, NInput, NAutoComplete, NButton, NSpace, useMessage,
} from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { useUIStore } from '../store/ui'
import { useApiConfigStore } from '../store/apiConfig'
import { fetchModels, testConnection } from '../lib/llm'

const uiStore = useUIStore()
const apiStore = useApiConfigStore()
const message = useMessage()

const show = computed({
  get: () => uiStore.modal === 'api',
  set: (v) => (v ? uiStore.openModal('api') : uiStore.closeModal()),
})

const formData = ref({ endpoint: '', apiKey: '', model: '' })
const modelOptions = ref<string[]>([])
const fetching = ref(false)
const testing = ref(false)

// 拉取/测试/保存均要求三项齐全：无端点与密钥的模型配置无法调用，统一字段级校验
const formRef = ref<FormInst | null>(null)
const formRules: FormRules = {
  endpoint: [{ required: true, whitespace: true, message: '请输入接口地址', trigger: ['blur', 'input'] }],
  apiKey: [{ required: true, whitespace: true, message: '请输入 API Key', trigger: ['blur', 'input'] }],
  model: [{ required: true, whitespace: true, message: '请输入或拉取模型', trigger: ['blur', 'input'] }],
}

watch(show, (v) => {
  if (v) {
    formData.value = { ...apiStore.state }
    modelOptions.value = apiStore.state.model ? [apiStore.state.model] : []
  }
})

async function handleFetchModels() {
  if (!formData.value.endpoint || !formData.value.apiKey) {
    message.warning('请先填写接口地址和 API Key')
    return
  }
  fetching.value = true
  try {
    const models = await fetchModels({
      endpoint: formData.value.endpoint,
      apiKey: formData.value.apiKey,
    })
    if (models.length === 0) {
      message.info('未获取到模型列表')
    } else {
      modelOptions.value = models
      message.success(`已拉取 ${models.length} 个模型`)
    }
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    fetching.value = false
  }
}

async function handleTest() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  testing.value = true
  try {
    await testConnection(formData.value)
    message.success('连通正常，可正常调用')
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    testing.value = false
  }
}

async function handleSave() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  apiStore.update(formData.value)
  message.success('API 配置已保存')
  show.value = false
}
</script>

<template>
  <NModal
    v-model:show="show"
    preset="card"
    title="API 设置"
    :style="{ width: 'var(--modal-md)', maxWidth: '90vw' }"
  >
    <NForm ref="formRef" :model="formData" :rules="formRules" label-placement="top">
      <NFormItem label="接口地址" path="endpoint">
        <NInput
          v-model:value="formData.endpoint"
          placeholder="https://api.openai.com"
        />
      </NFormItem>
      <NFormItem label="API Key" path="apiKey">
        <NInput
          v-model:value="formData.apiKey"
          type="password"
          show-password-on="click"
          placeholder="sk-..."
        />
      </NFormItem>
      <NFormItem label="模型名称" path="model">
        <div style="display: flex; gap: 8px; width: 100%">
          <NAutoComplete
            v-model:value="formData.model"
            :options="modelOptions.map((m) => ({ label: m, value: m }))"
            placeholder="gpt-4o-mini，或点右侧拉取"
            clearable
          />
          <NButton :loading="fetching" @click="handleFetchModels">拉取模型</NButton>
        </div>
      </NFormItem>
    </NForm>
    <NButton block :loading="testing" @click="handleTest">
      测试连通（发送一条测试请求）
    </NButton>
    <p class="hint">API Key 存于浏览器本地，仅适合个人使用；多人共享需自建代理后端。</p>
    <template #footer>
      <NSpace justify="end">
        <NButton @click="show = false">取消</NButton>
        <NButton type="primary" @click="handleSave">保存</NButton>
      </NSpace>
    </template>
  </NModal>
</template>

<style scoped>
.hint {
  color: var(--n-text-color-3, var(--c-text-3));
  font-size: var(--fs-xs);
  margin: 12px 0 0;
}
</style>
