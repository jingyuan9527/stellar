<script setup lang="ts">
import { reactive, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { iconMap } from '@/utils/icons'
import { useAuthStore } from '@/store/auth'
import Button from '@/components/ui/button/Button.vue'
import Input from '@/components/ui/input/Input.vue'
import AuthField from './components/AuthField.vue'
import AuthShell from './components/AuthShell.vue'
import PasswordInput from './components/PasswordInput.vue'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()

const loading = ref(false)
const form = reactive({ username: '', password: '' })
const errors = reactive({ username: '', password: '' })
const notice = ref<{ text: string; tone: 'success' | 'warning' } | null>(null)

function validateField(field: keyof typeof form) {
  errors[field] = form[field].trim() ? '' : field === 'username' ? '请输入用户名' : '请输入密码'
  return !errors[field]
}

async function handleLogin() {
  notice.value = null
  if (![validateField('username'), validateField('password')].every(Boolean)) return
  loading.value = true
  try {
    const res = await authStore.login({ username: form.username, password: form.password })
    // 默认口令首次登录必须先改密。
    if (res.userInfo?.mustChangePassword === 1) {
      notice.value = { text: '首次登录请先修改默认密码', tone: 'warning' }
      router.replace('/system/change-password')
      return
    }
    notice.value = { text: '登录成功', tone: 'success' }
    const redirect = (route.query.redirect as string) || '/'
    router.replace(redirect)
  } catch {
    // 请求拦截器负责即时错误反馈。
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <AuthShell title="欢迎回来" description="登录后继续整理你的知识与实验。">
    <form class="flex flex-col gap-5" novalidate @submit.prevent="handleLogin">
      <p
        v-if="notice"
        class="m-0 rounded-md border border-solid px-3 py-2 text-sm"
        :class="
          notice.tone === 'warning'
            ? 'border-warning/30 bg-warning/10 text-warning'
            : 'border-success/30 bg-success/10 text-success'
        "
        :role="notice.tone === 'warning' ? 'alert' : 'status'"
      >
        {{ notice.text }}
      </p>

      <AuthField id="login-username" label="用户名" :error="errors.username">
        <div class="relative">
          <span
            class="pointer-events-none absolute left-3 top-1/2 flex -translate-y-1/2 text-muted-foreground"
            aria-hidden="true"
          >
            <component :is="iconMap.person" />
          </span>
          <Input
            id="login-username"
            v-model="form.username"
            autocomplete="username"
            placeholder="请输入用户名"
            class="h-10 pl-10"
            :aria-invalid="errors.username ? 'true' : undefined"
            :aria-describedby="errors.username ? 'login-username-error' : undefined"
            @input="errors.username && validateField('username')"
          />
        </div>
      </AuthField>

      <AuthField id="login-password" label="密码" :error="errors.password">
        <PasswordInput
          id="login-password"
          v-model="form.password"
          autocomplete="current-password"
          placeholder="请输入密码"
          class="h-10"
          :invalid="Boolean(errors.password)"
          :describedby="errors.password ? 'login-password-error' : undefined"
          @input="errors.password && validateField('password')"
        />
      </AuthField>

      <div class="flex items-center justify-between text-sm">
        <RouterLink to="/register" class="ui-focus rounded-sm text-primary hover:underline">
          注册账号
        </RouterLink>
        <RouterLink to="/forgot-password" class="ui-focus rounded-sm text-primary hover:underline">
          忘记密码？
        </RouterLink>
      </div>

      <Button size="lg" class="mt-1 h-10 w-full" type="submit" :disabled="loading">
        {{ loading ? '正在登录…' : '登录' }}
      </Button>
    </form>
  </AuthShell>
</template>
