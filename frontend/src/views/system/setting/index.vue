<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { NButton, NCard, NForm, NFormItem, NInput, NInputNumber, NSpace, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { getSetting, setSetting } from '@/api/ai'
import {
  getSecretBookmarkConfig, resetSecretBookmarkToken, setSecretBookmarkPassword,
} from '@/api/bookmarks'
import type { SecretBookmarkConfig } from '@/types/api'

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

// ===== 密藏书签配置 =====
const secretConfig = ref<SecretBookmarkConfig | null>(null)
const secretLoading = ref(false)
const secretResetting = ref(false)
const secretPassword = ref('')
const secretPasswordSaving = ref(false)

async function loadSecret() {
  secretLoading.value = true
  try {
    secretConfig.value = await getSecretBookmarkConfig()
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretLoading.value = false
  }
}

function secretLink() {
  if (!secretConfig.value) return ''
  return `${window.location.origin}${secretConfig.value.url}`
}

async function copySecretLink() {
  try {
    await navigator.clipboard.writeText(secretLink())
    message.success('链接已复制')
  } catch {
    message.error('复制失败，请手动复制')
  }
}

async function handleResetToken() {
  secretResetting.value = true
  try {
    const res = await resetSecretBookmarkToken()
    secretConfig.value = { ...secretConfig.value!, token: res.token, url: `/bookmarks/secret/${res.token}` }
    message.success('已重置 token，旧链接失效')
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretResetting.value = false
  }
}

async function handleSavePassword() {
  secretPasswordSaving.value = true
  try {
    await setSecretBookmarkPassword(secretPassword.value)
    secretPassword.value = ''
    secretConfig.value = { ...secretConfig.value!, needPassword: true }
    message.success('密码已设置')
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretPasswordSaving.value = false
  }
}

async function handleClearPassword() {
  secretPasswordSaving.value = true
  try {
    await setSecretBookmarkPassword('')
    secretConfig.value = { ...secretConfig.value!, needPassword: false }
    message.success('已清除密码')
  } catch {
    // 错误已由拦截器提示
  } finally {
    secretPasswordSaving.value = false
  }
}

onMounted(() => {
  load()
  loadSecret()
})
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

    <NCard title="密藏书签" :bordered="false">
      <div v-if="secretLoading" class="secret-loading">加载中…</div>
      <div v-else-if="secretConfig" class="secret-config">
        <div class="secret-row">
          <span class="secret-label">访问链接</span>
          <div class="secret-link-wrap">
            <span class="secret-link">{{ secretLink() }}</span>
            <NButton size="small" secondary @click="copySecretLink">复制</NButton>
          </div>
        </div>
        <div class="secret-row">
          <span class="secret-label">访问密码</span>
          <div class="secret-pwd-wrap">
            <NInput
              v-model:value="secretPassword"
              type="password"
              show-password-on="click"
              placeholder="设置访问密码（留空保存=清除）"
              class="secret-pwd-input"
              @keyup.enter="handleSavePassword"
            />
            <NButton size="small" type="primary" :loading="secretPasswordSaving" @click="handleSavePassword">设置</NButton>
            <NButton v-if="secretConfig.needPassword" size="small" secondary :loading="secretPasswordSaving" @click="handleClearPassword">清除密码</NButton>
          </div>
        </div>
        <div class="secret-row">
          <span class="secret-label">当前状态</span>
          <span class="secret-status">{{ secretConfig.needPassword ? '已启用密码保护' : '仅 token 保护' }}</span>
        </div>
        <div class="secret-row">
          <span class="secret-label">重置 token</span>
          <NButton size="small" secondary :loading="secretResetting" @click="handleResetToken">重置</NButton>
        </div>
        <div class="hint">密藏书签仅通过上方链接访问，不在任何菜单/列表展示。重置 token 后旧链接立即失效。</div>
      </div>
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

.secret-loading { color: var(--c-text-3); font-size: var(--fs-sm); }
.secret-config { display: flex; flex-direction: column; gap: 14px; }
.secret-row { display: flex; align-items: center; gap: 12px; }
.secret-label { width: 72px; flex-shrink: 0; color: var(--c-text-2); font-size: var(--fs-sm); }
.secret-link-wrap { display: flex; align-items: center; gap: 8px; flex: 1; min-width: 0; }
.secret-link {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-sm);
  color: var(--c-brand);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.secret-pwd-wrap { display: flex; align-items: center; gap: 8px; flex: 1; }
.secret-pwd-input { max-width: 260px; }
.secret-status { font-size: var(--fs-sm); color: var(--c-text-1); }

@media (max-width: 768px) {
  .secret-row { flex-wrap: wrap; }
  .secret-pwd-wrap { flex-wrap: wrap; }
  .secret-pwd-input { max-width: 100%; }
}
</style>