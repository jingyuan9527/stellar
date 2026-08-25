<script setup lang="ts">
import { ref, reactive } from 'vue'
import { useRouter } from 'vue-router'
import { NCard, NForm, NFormItem, NInput, NButton, NIcon, useMessage } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { register } from '@/api/auth'
import { iconMap } from '@/utils/icons'

const router = useRouter()
const message = useMessage()

const formRef = ref<FormInst | null>(null)
const loading = ref(false)

const form = reactive({
  username: '',
  nickname: '',
  email: '',
  password: '',
  confirmPassword: '',
})

const rules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_-]{3,32}$/, message: '3-32 位字母、数字、下划线或短横线', trigger: 'blur' },
  ],
  email: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' },
  ],
  password: [
    { required: true, message: '请输入密码', trigger: 'blur' },
    { min: 6, max: 32, message: '密码长度需在 6-32 位之间', trigger: 'blur' },
  ],
  confirmPassword: [
    {
      validator: (_rule, value) => value === form.password,
      message: '两次输入的密码不一致',
      trigger: 'blur',
    },
  ],
}

async function handleRegister(e: Event) {
  e.preventDefault()
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  loading.value = true
  try {
    await register({
      username: form.username,
      nickname: form.nickname || undefined,
      email: form.email,
      password: form.password,
    })
    message.success('注册成功，请登录')
    router.replace('/login')
  } catch {
    // 错误已由拦截器提示
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-container">
    <div class="auth-bg" />
    <NCard class="auth-card" :bordered="false" size="large">
      <div class="auth-header">
        <NIcon size="40" color="var(--c-brand)">
          <component :is="iconMap.grid" />
        </NIcon>
        <h1 class="auth-title">注册账号</h1>
        <p class="auth-subtitle">加入 Stellar · 个人知识沉淀池</p>
      </div>
      <NForm ref="formRef" :model="form" :rules="rules" size="large" @submit="handleRegister">
        <NFormItem path="username">
          <NInput v-model:value="form.username" placeholder="用户名（3-32 位字母/数字/下划线）" clearable>
            <template #prefix>
              <NIcon><component :is="iconMap.person" /></NIcon>
            </template>
          </NInput>
        </NFormItem>
        <NFormItem path="nickname">
          <NInput v-model:value="form.nickname" placeholder="昵称（选填，默认同用户名）" clearable />
        </NFormItem>
        <NFormItem path="email">
          <NInput v-model:value="form.email" placeholder="邮箱（用于找回密码）" clearable>
            <template #prefix>
              <NIcon><component :is="iconMap.mail" /></NIcon>
            </template>
          </NInput>
        </NFormItem>
        <NFormItem path="password">
          <NInput
            v-model:value="form.password"
            type="password"
            show-password-on="click"
            placeholder="密码（6-32 位）"
            @keyup.enter="handleRegister"
          >
            <template #prefix>
              <NIcon><component :is="iconMap.lock" /></NIcon>
            </template>
          </NInput>
        </NFormItem>
        <NFormItem path="confirmPassword">
          <NInput
            v-model:value="form.confirmPassword"
            type="password"
            show-password-on="click"
            placeholder="确认密码"
            @keyup.enter="handleRegister"
          >
            <template #prefix>
              <NIcon><component :is="iconMap.lock" /></NIcon>
            </template>
          </NInput>
        </NFormItem>
        <NButton
          type="primary"
          block
          size="large"
          :loading="loading"
          attr-type="submit"
          @click="handleRegister"
        >
          注 册
        </NButton>
        <div class="auth-links">
          <RouterLink to="/login" class="auth-link">已有账号？去登录</RouterLink>
        </div>
      </NForm>
    </NCard>
  </div>
</template>

<style scoped src="@/styles/auth-layout.css"></style>
