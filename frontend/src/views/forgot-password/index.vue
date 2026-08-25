<script setup lang="ts">
import { ref, reactive, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { NCard, NForm, NFormItem, NInput, NButton, NIcon, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { sendPwdResetCode, resetPwdByCode } from '@/api/auth'
import { iconMap } from '@/utils/icons'

const router = useRouter()
const message = useMessage()

const formRef = ref<FormInst | null>(null)
const sending = ref(false)
const submitting = ref(false)
/** 发码冷却倒计时（秒），0 可发送 */
const countdown = ref(0)
let timer: ReturnType<typeof setInterval> | undefined

onUnmounted(() => {
  if (timer) clearInterval(timer)
})

const form = reactive({
  username: '',
  code: '',
  newPassword: '',
})

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  code: [
    { required: true, message: '请输入验证码', trigger: 'blur' },
    { pattern: /^\d{6}$/, message: '验证码为 6 位数字', trigger: 'blur' },
  ],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度需在 6-32 位之间', trigger: 'blur' },
  ],
}

function startCountdown() {
  countdown.value = 60
  timer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0 && timer) clearInterval(timer)
  }, 1000)
}

async function handleSendCode() {
  if (!form.username.trim()) {
    message.warning('请先输入用户名')
    return
  }
  sending.value = true
  try {
    await sendPwdResetCode(form.username.trim())
    message.success('验证码已发送至绑定邮箱，10 分钟内有效')
    startCountdown()
  } catch {
    // 错误已由拦截器提示
  } finally {
    sending.value = false
  }
}

async function handleReset(e: Event) {
  e.preventDefault()
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  submitting.value = true
  try {
    await resetPwdByCode({
      username: form.username.trim(),
      code: form.code.trim(),
      newPassword: form.newPassword,
    })
    message.success('密码重置成功，请使用新密码登录')
    router.replace('/login')
  } catch {
    // 错误已由拦截器提示
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="auth-container">
    <div class="auth-bg" />
    <NCard class="auth-card" :bordered="false" size="large">
      <div class="auth-header">
        <NIcon size="40" color="var(--c-brand)">
          <component :is="iconMap.lock" />
        </NIcon>
        <h1 class="auth-title">找回密码</h1>
        <p class="auth-subtitle">通过绑定邮箱验证码重置密码</p>
      </div>
      <NForm ref="formRef" :model="form" :rules="rules" size="large" @submit="handleReset">
        <NFormItem path="username">
          <NInput v-model:value="form.username" placeholder="用户名" clearable>
            <template #prefix>
              <NIcon><component :is="iconMap.person" /></NIcon>
            </template>
          </NInput>
        </NFormItem>
        <NFormItem path="code">
          <NInput v-model:value="form.code" placeholder="邮箱验证码" maxlength="6" @keyup.enter="handleReset">
            <template #prefix>
              <NIcon><component :is="iconMap.mail" /></NIcon>
            </template>
          </NInput>
          <NButton
            class="code-btn"
            type="primary"
            ghost
            :loading="sending"
            :disabled="countdown > 0"
            @click="handleSendCode"
          >
            {{ countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
          </NButton>
        </NFormItem>
        <NFormItem path="newPassword">
          <NInput
            v-model:value="form.newPassword"
            type="password"
            show-password-on="click"
            placeholder="新密码（6-32 位）"
            @keyup.enter="handleReset"
          >
            <template #prefix>
              <NIcon><component :is="iconMap.key" /></NIcon>
            </template>
          </NInput>
        </NFormItem>
        <NButton
          type="primary"
          block
          size="large"
          :loading="submitting"
          attr-type="submit"
          @click="handleReset"
        >
          重置密码
        </NButton>
        <div class="auth-links">
          <RouterLink to="/login" class="auth-link">返回登录</RouterLink>
          <RouterLink to="/register" class="auth-link">注册账号</RouterLink>
        </div>
      </NForm>
    </NCard>
  </div>
</template>

<style scoped src="@/styles/auth-layout.css"></style>

<style scoped>
/* 验证码行内按钮：与输入框同排，移动端不换行溢出 */
.code-btn {
  margin-left: var(--sp-3);
  flex-shrink: 0;
}
</style>
