<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Input from '@/components/ui/input/Input.vue'
import { useUIStore } from '../store/ui'
import { useApiConfigStore } from '../store/apiConfig'
import { fetchModels, testConnection } from '../lib/llm'
import AiNotice from './AiNotice.vue'
import type { NoticeTone } from './aiNotice'

const uiStore = useUIStore()
const apiStore = useApiConfigStore()

const show = computed({
  get: () => uiStore.modal === 'api',
  set: (v) => (v ? uiStore.openModal('api') : uiStore.closeModal()),
})

const formData = ref({ endpoint: '', apiKey: '', model: '' })
const modelOptions = ref<string[]>([])
const fetching = ref(false)
const testing = ref(false)
const errors = ref<Partial<Record<'endpoint' | 'apiKey' | 'model', string>>>({})
const notice = ref<{ message: string; tone: NoticeTone } | null>(null)

watch(show, (v) => {
  if (v) {
    formData.value = { ...apiStore.state }
    modelOptions.value = apiStore.state.model ? [apiStore.state.model] : []
    errors.value = {}
    notice.value = null
  }
})

function validate() {
  const next: typeof errors.value = {}
  if (!formData.value.endpoint.trim()) next.endpoint = '请输入接口地址'
  if (!formData.value.apiKey.trim()) next.apiKey = '请输入 API Key'
  if (!formData.value.model.trim()) next.model = '请输入或拉取模型'
  errors.value = next
  return Object.keys(next).length === 0
}

async function handleFetchModels() {
  if (!formData.value.endpoint.trim() || !formData.value.apiKey.trim()) {
    notice.value = { message: '请先填写接口地址和 API Key', tone: 'warning' }
    return
  }
  fetching.value = true
  try {
    const models = await fetchModels({
      endpoint: formData.value.endpoint,
      apiKey: formData.value.apiKey,
    })
    if (models.length === 0) {
      notice.value = { message: '未获取到模型列表', tone: 'neutral' }
    } else {
      modelOptions.value = models
      notice.value = { message: `已拉取 ${models.length} 个模型`, tone: 'success' }
    }
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    fetching.value = false
  }
}

async function handleTest() {
  if (!validate()) return
  testing.value = true
  try {
    await testConnection(formData.value)
    notice.value = { message: '连通正常，可正常调用', tone: 'success' }
  } catch {
    // 错误提示由 axios 拦截器统一处理
  } finally {
    testing.value = false
  }
}

function handleSave() {
  if (!validate()) return
  apiStore.update(formData.value)
  show.value = false
}
</script>

<template>
  <Dialog v-model:open="show" title="API 设置" description="配置个人使用的模型接口，保存后仅存于当前浏览器。">
    <div class="flex flex-col gap-4.5">
      <AiNotice v-if="notice" :message="notice.message" :tone="notice.tone" @dismiss="notice = null" />

      <label class="flex flex-col gap-1.5">
        <span class="text-sm font-medium text-foreground">接口地址</span>
        <Input
          v-model="formData.endpoint"
          placeholder="https://api.openai.com"
          :aria-invalid="!!errors.endpoint"
          @update:model-value="errors.endpoint = ''"
        />
        <span v-if="errors.endpoint" class="text-xs text-destructive" role="alert">{{ errors.endpoint }}</span>
      </label>

      <label class="flex flex-col gap-1.5">
        <span class="text-sm font-medium text-foreground">API Key</span>
        <Input
          v-model="formData.apiKey"
          type="password"
          placeholder="sk-..."
          autocomplete="off"
          :aria-invalid="!!errors.apiKey"
          @update:model-value="errors.apiKey = ''"
        />
        <span v-if="errors.apiKey" class="text-xs text-destructive" role="alert">{{ errors.apiKey }}</span>
      </label>

      <label class="flex flex-col gap-1.5">
        <span class="text-sm font-medium text-foreground">模型名称</span>
        <div class="flex flex-col gap-2 sm:flex-row">
          <Input
            v-model="formData.model"
            list="ai-api-model-options"
            placeholder="gpt-4o-mini，或点右侧拉取"
            :aria-invalid="!!errors.model"
            @update:model-value="errors.model = ''"
          />
          <datalist id="ai-api-model-options">
            <option v-for="model in modelOptions" :key="model" :value="model" />
          </datalist>
          <Button variant="outline" class="flex-shrink-0" :disabled="fetching" @click="handleFetchModels">
            {{ fetching ? '拉取中…' : '拉取模型' }}
          </Button>
        </div>
        <span v-if="errors.model" class="text-xs text-destructive" role="alert">{{ errors.model }}</span>
      </label>

      <Button variant="outline" class="w-full" :disabled="testing" @click="handleTest">
        {{ testing ? '测试中…' : '测试连通（发送一条测试请求）' }}
      </Button>
      <p class="m-0 text-xs leading-5 text-muted-foreground">
        API Key 存于浏览器本地，仅适合个人使用；多人共享需自建代理后端。
      </p>
    </div>

    <template #footer>
      <Button variant="ghost" @click="show = false">取消</Button>
      <Button @click="handleSave">保存</Button>
    </template>
  </Dialog>
</template>
