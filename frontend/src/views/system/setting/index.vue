<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import {
  NButton, NCard, NForm, NFormItem, NInput, NInputNumber, NSpace, NSwitch, NGrid, NGridItem, useMessage,
} from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { getSetting, setSetting } from '@/api/ai'
import {
  getSecretBookmarkConfig, resetSecretBookmarkToken, setSecretBookmarkPassword,
} from '@/api/bookmarks'
import { useSettingStore } from '@/store/setting'
import type { SecretBookmarkConfig } from '@/types/api'

const message = useMessage()
const settingStore = useSettingStore()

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
const secretToggling = ref(false)

/**
 * 切换密藏总开关。开关本身常驻可见——若关闭后连开关一起隐藏，
 * 站主将无法重新开启（死锁）。关闭时清空 config，避免陈旧链接残留在页面上。
 */
async function handleToggleSecret(v: boolean) {
  secretToggling.value = true
  try {
    await settingStore.setSecretEnabled(v)
    if (v) {
      await loadSecret()
    } else {
      secretConfig.value = null
      secretPassword.value = ''
    }
    message.success(v ? '已开启密藏' : '已关闭密藏，后台入口已隐藏')
  } catch {
    // 写入失败时 store 内状态未变更，开关自动回弹
  } finally {
    secretToggling.value = false
  }
}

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

// ===== 钉钉通知推送 =====
const dingForm = reactive({
  enabled: false,
  webhook: '',
  secret: '',
})
const dingSaving = ref(false)

async function loadDing() {
  try {
    const [e, w, s] = await Promise.all([
      getSetting('notify.dingtalk.enabled'),
      getSetting('notify.dingtalk.webhook'),
      getSetting('notify.dingtalk.secret'),
    ])
    dingForm.enabled = e === '1' || e === 'true'
    dingForm.webhook = w ?? ''
    dingForm.secret = s ?? ''
  } catch {
    // 读取失败沿用默认值
  }
}

async function saveDing() {
  dingSaving.value = true
  try {
    await setSetting('notify.dingtalk.enabled', dingForm.enabled ? '1' : '0')
    await setSetting('notify.dingtalk.webhook', dingForm.webhook)
    await setSetting('notify.dingtalk.secret', dingForm.secret)
    message.success('钉钉通知配置已保存')
  } catch {
    // 错误已由拦截器提示
  } finally {
    dingSaving.value = false
  }
}

onMounted(async () => {
  load()
  loadDing()
  // 开关关闭时不拉取密藏配置：config() 有「首次访问自动生成 token」的副作用，关闭期间不应触发生成
  await settingStore.loadSecretEnabled()
  if (settingStore.secretEnabled) {
    loadSecret()
  }
})
</script>

<template>
  <div class="setting-page">
    <NGrid :x-gap="16" :y-gap="16" :cols="4" responsive="screen" item-responsive>
      <!-- 系统设置 + 通知推送：并列 span-1 -->
      <NGridItem span="4 m:2 l:1">
        <NCard title="系统设置" :bordered="false" class="setting-card">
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
      </NGridItem>

      <NGridItem span="4 m:2 l:1">
        <NCard title="通知推送（钉钉）" :bordered="false" class="setting-card">
          <NForm :model="dingForm" label-placement="left" label-width="120">
            <NFormItem label="启用推送">
              <NSwitch v-model:value="dingForm.enabled" />
            </NFormItem>
            <NFormItem label="Webhook 地址">
              <NInput v-model:value="dingForm.webhook" placeholder="https://oapi.dingtalk.com/robot/send?access_token=..." />
            </NFormItem>
            <NFormItem label="加签密钥">
              <NInput v-model:value="dingForm.secret" type="password" show-password-on="click" placeholder="机器人安全设置中的加签 secret" />
            </NFormItem>
            <NFormItem :label="''">
              <NSpace>
                <NButton type="primary" :loading="dingSaving" @click="saveDing">保存</NButton>
              </NSpace>
            </NFormItem>
          </NForm>
          <div class="hint">启用后，备忘同步完成 / 商城订单交付与核销 / AI 图片视频生成完成时将推送至钉钉机器人。未启用或地址为空时不推送。</div>
        </NCard>
      </NGridItem>

      <!-- 密藏书签：span-2 渐变主卡 -->
      <NGridItem span="4 m:4 l:2">
        <NCard title="密藏书签" :bordered="false" class="setting-card secret-card">
          <div class="secret-row">
            <span class="secret-label">启用密藏</span>
            <NSwitch
              :value="settingStore.secretEnabled"
              :loading="secretToggling"
              @update:value="handleToggleSecret"
            />
            <span class="secret-toggle-tip">
              {{ settingStore.secretEnabled ? '已启用' : '已关闭，后台入口已隐藏' }}
            </span>
          </div>

          <template v-if="settingStore.secretEnabled">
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
          </template>
          <div v-else class="secret-off-hint">
            密藏入口已全部隐藏：书签管理中不再出现「密藏」分组、筛选与批量操作，本卡片也不再展示访问链接。
            已存在的密藏书签数据保持不变，重新开启后即可恢复管理。
            注意：此前已发出的访问链接仍可直接打开；若要让其失效，请先重新开启，再执行重置 token。
          </div>
        </NCard>
      </NGridItem>
    </NGrid>
  </div>
</template>

<style scoped>
.setting-page {
  width: 100%;
}

.setting-card {
  height: 100%;
  border-radius: var(--r-xl);
}

/* Bento 渐变主卡：密藏书签突出 */
.setting-card.secret-card {
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
}

.setting-card.secret-card :deep(.n-card-header__main) {
  color: rgba(255, 255, 255, 0.9);
}

.setting-card.secret-card .secret-label {
  color: rgba(255, 255, 255, 0.75);
}

.setting-card.secret-card .secret-toggle-tip,
.setting-card.secret-card .secret-status,
.setting-card.secret-card .hint,
.setting-card.secret-card .secret-off-hint {
  color: rgba(255, 255, 255, 0.65);
}

.setting-card.secret-card .secret-link {
  color: #fff;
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
.secret-toggle-tip { font-size: var(--fs-xs); color: var(--c-text-3); }
.secret-off-hint {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  margin-top: 10px;
  line-height: 1.7;
}

@media (max-width: 768px) {
  .secret-row { flex-wrap: wrap; }
  .secret-pwd-wrap { flex-wrap: wrap; }
  .secret-pwd-input { max-width: 100%; }
}
</style>