<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { NButton, NCard, NForm, NFormItem, NInputNumber, NSpace, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { getSetting, setSetting } from '@/api/ai'

const message = useMessage()

// 限流阈值来源 sys_setting，与后端 RateLimitService 内置默认一致；页面未改时后端按内置默认兜底
const form = reactive({
  defaultDaily: 50,
  defaultUserDaily: 200,
})
const formRef = ref<FormInst | null>(null)
const saving = ref(false)
const rules: FormRules = {
  defaultDaily: [{ required: true, type: 'number', min: 1, message: '请输入正整数', trigger: ['blur', 'change'] }],
  defaultUserDaily: [{ required: true, type: 'number', min: 1, message: '请输入正整数', trigger: ['blur', 'change'] }],
}

async function load() {
  try {
    const [d, u] = await Promise.all([
      getSetting('rate_limit.default_daily'),
      getSetting('rate_limit.default_user_daily'),
    ])
    if (d !== null && d !== undefined && d !== '') form.defaultDaily = Number(d)
    if (u !== null && u !== undefined && u !== '') form.defaultUserDaily = Number(u)
  } catch {
    // 读取失败沿用默认值，错误已由拦截器提示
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
    await setSetting('rate_limit.default_daily', String(form.defaultDaily))
    await setSetting('rate_limit.default_user_daily', String(form.defaultUserDaily))
    message.success('已保存，限流阈值即时生效')
  } catch {
    // 错误已由拦截器提示
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="setting-page">
    <NCard title="系统设置" :bordered="false">
      <NForm ref="formRef" :model="form" :rules="rules" label-placement="left" label-width="180">
        <NFormItem label="游客单日限流" path="defaultDaily">
          <NInputNumber v-model:value="form.defaultDaily" :min="1" style="width: 160px" />
        </NFormItem>
        <NFormItem label="登录用户单日限流" path="defaultUserDaily">
          <NInputNumber v-model:value="form.defaultUserDaily" :min="1" style="width: 160px" />
        </NFormItem>
        <NFormItem :label="''">
          <NSpace>
            <NButton type="primary" :loading="saving" @click="handleSave">保存</NButton>
          </NSpace>
        </NFormItem>
      </NForm>
      <div class="hint">限流阈值实时生效，无需重启。个别接口在代码内设更严配额（如图片 2/日），以较低者为准。</div>
    </NCard>
  </div>
</template>

<style scoped>
.setting-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 720px;
}

.hint {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  margin-top: 8px;
}
</style>