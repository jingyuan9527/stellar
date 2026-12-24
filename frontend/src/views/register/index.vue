<script setup lang="ts">
import { reactive, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import { register } from '@/api/auth'
import Button from '@/components/ui/button/Button.vue'
import Input from '@/components/ui/input/Input.vue'
import AuthField from '@/views/login/components/AuthField.vue'
import AuthShell from '@/views/login/components/AuthShell.vue'
import PasswordInput from '@/views/login/components/PasswordInput.vue'

const router = useRouter()
const loading = ref(false)
const form = reactive({ username: '', nickname: '', email: '', password: '', confirmPassword: '' })
const errors = reactive({ username: '', email: '', password: '', confirmPassword: '' })

function validateField(field: keyof typeof errors) {
  if (field === 'username') {
    errors.username = !form.username
      ? '请输入用户名'
      : /^[a-zA-Z0-9_-]{3,32}$/.test(form.username)
        ? ''
        : '3-32 位字母、数字、下划线或短横线'
  } else if (field === 'email') {
    errors.email = !form.email
      ? '请输入邮箱'
      : /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(form.email)
        ? ''
        : '邮箱格式不正确'
  } else if (field === 'password') {
    errors.password = !form.password
      ? '请输入密码'
      : form.password.length >= 6 && form.password.length <= 32
        ? ''
        : '密码长度需在 6-32 位之间'
  } else if (field === 'confirmPassword') {
    errors.confirmPassword = form.confirmPassword === form.password ? '' : '两次输入的密码不一致'
  }
  return !errors[field]
}

async function handleRegister() {
  const fields: (keyof typeof errors)[] = ['username', 'email', 'password', 'confirmPassword']
  if (!fields.map(validateField).every(Boolean)) return
  loading.value = true
  try {
    await register({
      username: form.username,
      nickname: form.nickname || undefined,
      email: form.email,
      password: form.password,
    })
    window.$message?.success('注册成功，请登录')
    router.replace('/login')
  } catch {
    // 请求拦截器负责即时错误反馈。
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <AuthShell title="注册账号" description="创建账号，开始建立你的 Stellar。">
    <form class="flex flex-col gap-4" novalidate @submit.prevent="handleRegister">
      <AuthField id="register-username" label="用户名" :error="errors.username">
        <Input
          id="register-username"
          v-model="form.username"
          autocomplete="username"
          placeholder="3-32 位字母、数字、下划线或短横线"
          class="h-10"
          :aria-invalid="errors.username ? 'true' : undefined"
          :aria-describedby="errors.username ? 'register-username-error' : undefined"
          @input="errors.username && validateField('username')"
        />
      </AuthField>

      <AuthField id="register-nickname" label="昵称" optional>
        <Input
          id="register-nickname"
          v-model="form.nickname"
          autocomplete="nickname"
          placeholder="默认同用户名"
          class="h-10"
        />
      </AuthField>

      <AuthField id="register-email" label="邮箱" :error="errors.email">
        <Input
          id="register-email"
          v-model="form.email"
          type="email"
          autocomplete="email"
          placeholder="用于找回密码"
          class="h-10"
          :aria-invalid="errors.email ? 'true' : undefined"
          :aria-describedby="errors.email ? 'register-email-error' : undefined"
          @input="errors.email && validateField('email')"
        />
      </AuthField>

      <AuthField id="register-password" label="密码" :error="errors.password">
        <PasswordInput
          id="register-password"
          v-model="form.password"
          autocomplete="new-password"
          placeholder="6-32 位密码"
          class="h-10"
          :invalid="Boolean(errors.password)"
          :describedby="errors.password ? 'register-password-error' : undefined"
          @input="errors.password && validateField('password')"
        />
      </AuthField>

      <AuthField id="register-confirm-password" label="确认密码" :error="errors.confirmPassword">
        <PasswordInput
          id="register-confirm-password"
          v-model="form.confirmPassword"
          autocomplete="new-password"
          placeholder="再次输入密码"
          class="h-10"
          :invalid="Boolean(errors.confirmPassword)"
          :describedby="errors.confirmPassword ? 'register-confirm-password-error' : undefined"
          @input="errors.confirmPassword && validateField('confirmPassword')"
        />
      </AuthField>

      <Button size="lg" class="mt-1 h-10 w-full" type="submit" :disabled="loading">
        {{ loading ? '正在注册…' : '注册' }}
      </Button>

      <RouterLink to="/login" class="ui-focus self-center rounded-sm text-sm text-primary hover:underline">
        已有账号？去登录
      </RouterLink>
    </form>
  </AuthShell>
</template>
