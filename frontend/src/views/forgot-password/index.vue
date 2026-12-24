<script setup lang="ts">
import { onUnmounted, reactive, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { resetPwdByCode, sendPwdResetCode } from '@/api/auth'
import Button from '@/components/ui/button/Button.vue'
import Input from '@/components/ui/input/Input.vue'
import AuthField from '@/views/login/components/AuthField.vue'
import AuthShell from '@/views/login/components/AuthShell.vue'
import PasswordInput from '@/views/login/components/PasswordInput.vue'

const router = useRouter()
const sending = ref(false)
const submitting = ref(false)
const countdown = ref(0)
let timer: ReturnType<typeof setInterval> | undefined
const notice = ref('')

onUnmounted(() => {
  if (timer) clearInterval(timer)
})

const form = reactive({ username: '', code: '', newPassword: '' })
const errors = reactive({ username: '', code: '', newPassword: '' })

function validateField(field: keyof typeof form) {
  if (field === 'username') errors.username = form.username.trim() ? '' : '请输入用户名'
  if (field === 'code') {
    errors.code = !form.code
      ? '请输入验证码'
      : /^\d{6}$/.test(form.code)
        ? ''
        : '验证码为 6 位数字'
  }
  if (field === 'newPassword') {
    errors.newPassword = !form.newPassword
      ? '请输入新密码'
      : form.newPassword.length >= 6 && form.newPassword.length <= 32
        ? ''
        : '密码长度需在 6-32 位之间'
  }
  return !errors[field]
}

function startCountdown() {
  countdown.value = 60
  timer = setInterval(() => {
    countdown.value -= 1
    if (countdown.value <= 0 && timer) clearInterval(timer)
  }, 1000)
}

async function handleSendCode() {
  notice.value = ''
  if (!form.username.trim()) {
    errors.username = '请先输入用户名'
    return
  }
  sending.value = true
  try {
    await sendPwdResetCode(form.username.trim())
    notice.value = '验证码已发送至绑定邮箱，10 分钟内有效'
    startCountdown()
  } catch {
    // 请求拦截器负责即时错误反馈。
  } finally {
    sending.value = false
  }
}

async function handleReset() {
  const fields: (keyof typeof errors)[] = ['username', 'code', 'newPassword']
  if (!fields.map(validateField).every(Boolean)) return
  submitting.value = true
  try {
    await resetPwdByCode({
      username: form.username.trim(),
      code: form.code.trim(),
      newPassword: form.newPassword,
    })
    window.$message?.success('密码重置成功，请使用新密码登录')
    router.replace('/login')
  } catch {
    // 请求拦截器负责即时错误反馈。
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <AuthShell title="找回密码" description="通过绑定邮箱验证码重置密码。">
    <form class="flex flex-col gap-4" novalidate @submit.prevent="handleReset">
      <p
        v-if="notice"
        class="m-0 rounded-md border border-solid border-info/30 bg-info/10 px-3 py-2 text-sm text-info"
        role="status"
      >
        {{ notice }}
      </p>

      <AuthField id="reset-username" label="用户名" :error="errors.username">
        <Input
          id="reset-username"
          v-model="form.username"
          autocomplete="username"
          placeholder="请输入用户名"
          class="h-10"
          :aria-invalid="errors.username ? 'true' : undefined"
          :aria-describedby="errors.username ? 'reset-username-error' : undefined"
          @input="
            errors.username = '';
            notice = ''
          "
        />
      </AuthField>

      <AuthField id="reset-code" label="邮箱验证码" :error="errors.code">
        <div class="flex gap-2">
          <Input
            id="reset-code"
            v-model="form.code"
            inputmode="numeric"
            autocomplete="one-time-code"
            maxlength="6"
            placeholder="6 位验证码"
            class="h-10 min-w-0 flex-1"
            :aria-invalid="errors.code ? 'true' : undefined"
            :aria-describedby="errors.code ? 'reset-code-error' : undefined"
            @input="errors.code && validateField('code')"
          />
          <Button
            variant="outline"
            class="h-10 shrink-0"
            :disabled="sending || countdown > 0"
            @click="handleSendCode"
          >
            {{ countdown > 0 ? `${countdown}s 后重发` : '获取验证码' }}
          </Button>
        </div>
      </AuthField>

      <AuthField id="reset-password" label="新密码" :error="errors.newPassword">
        <PasswordInput
          id="reset-password"
          v-model="form.newPassword"
          autocomplete="new-password"
          placeholder="6-32 位新密码"
          class="h-10"
          :invalid="Boolean(errors.newPassword)"
          :describedby="errors.newPassword ? 'reset-password-error' : undefined"
          @input="errors.newPassword && validateField('newPassword')"
        />
      </AuthField>

      <Button size="lg" class="mt-1 h-10 w-full" type="submit" :disabled="submitting">
        {{ submitting ? '正在重置…' : '重置密码' }}
      </Button>

      <div class="flex items-center justify-between text-sm">
        <RouterLink to="/login" class="ui-focus rounded-sm text-primary hover:underline">
          返回登录
        </RouterLink>
        <RouterLink to="/register" class="ui-focus rounded-sm text-primary hover:underline">
          注册账号
        </RouterLink>
      </div>
    </form>
  </AuthShell>
</template>
