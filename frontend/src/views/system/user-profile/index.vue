<script setup lang="ts">
import { computed, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Input from '@/components/ui/input/Input.vue'
import { useAuthStore } from '@/store/auth'
import { bindEmail, getUserInfo } from '@/api/user'
import { formatTime } from '@/utils/format'

const authStore = useAuthStore()
const user = computed(() => authStore.userInfo)
const emailDraft = ref('')
const savingEmail = ref(false)
const emailError = ref('')

async function saveEmail() {
  const email = emailDraft.value.trim()
  emailError.value = !email
    ? '请输入邮箱'
    : !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)
      ? '邮箱格式不正确'
      : ''
  if (emailError.value) return
  savingEmail.value = true
  try {
    await bindEmail(email)
    authStore.userInfo = await getUserInfo()
    emailDraft.value = ''
    window.$message?.success('邮箱已保存')
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    savingEmail.value = false
  }
}
</script>

<template>
  <main class="mx-auto flex w-full max-w-5xl min-w-0 flex-col gap-6 pb-8">
    <header class="border-b border-solid border-border pb-6">
      <p class="m-0 text-xs font-medium uppercase tracking-[0.16em] text-primary/70">Account settings</p>
      <h1 class="m-0 mt-2 text-3xl font-semibold tracking-[-0.04em] text-foreground">账号安全</h1>
      <p class="mb-0 mt-2 text-sm leading-7 text-muted-foreground">查看当前账号信息，并维护用于找回密码的邮箱地址。</p>
    </header>

    <Card class="flex flex-col gap-5 p-5 sm:flex-row sm:items-center sm:justify-between sm:p-6">
      <div class="flex min-w-0 items-center gap-4">
        <div class="flex size-14 shrink-0 items-center justify-center rounded-full bg-primary text-xl font-semibold text-primary-foreground">
          {{ user?.nickname?.charAt(0) || 'U' }}
        </div>
        <div class="min-w-0">
          <div class="flex flex-wrap items-center gap-2">
            <h2 class="m-0 truncate text-xl font-semibold text-foreground">{{ user?.nickname || '用户' }}</h2>
            <Badge :variant="user?.role === 'admin' ? 'secondary' : 'outline'">{{ user?.role === 'admin' ? '管理员' : '普通用户' }}</Badge>
          </div>
          <p class="m-0 mt-1 text-sm text-muted-foreground">@{{ user?.username || '-' }}</p>
        </div>
      </div>
      <div class="flex items-center gap-2 border-t border-solid border-border pt-4 text-sm text-muted-foreground sm:border-t-0 sm:pt-0">
        <span>账号状态</span>
        <Badge :variant="user?.status === 1 ? 'success' : 'destructive'">{{ user?.status === 1 ? '启用' : '禁用' }}</Badge>
      </div>
    </Card>

    <div class="grid min-w-0 gap-5 lg:grid-cols-[minmax(0,1.05fr)_minmax(0,0.95fr)]">
      <Card class="p-5 sm:p-6">
        <h2 class="m-0 text-base font-semibold text-foreground">基本信息</h2>
        <dl class="mb-0 mt-5 grid grid-cols-1 gap-x-8 gap-y-5 text-sm sm:grid-cols-2">
          <div><dt class="text-muted-foreground">用户 ID</dt><dd class="m-0 mt-1 font-medium text-foreground">{{ user?.id ?? '-' }}</dd></div>
          <div><dt class="text-muted-foreground">用户名</dt><dd class="m-0 mt-1 font-medium text-foreground">{{ user?.username ?? '-' }}</dd></div>
          <div><dt class="text-muted-foreground">昵称</dt><dd class="m-0 mt-1 font-medium text-foreground">{{ user?.nickname ?? '-' }}</dd></div>
          <div><dt class="text-muted-foreground">账号状态</dt><dd class="m-0 mt-1"><Badge :variant="user?.status === 1 ? 'success' : 'destructive'">{{ user?.status === 1 ? '启用' : '禁用' }}</Badge></dd></div>
          <div><dt class="text-muted-foreground">创建时间</dt><dd class="m-0 mt-1 text-foreground">{{ formatTime(user?.createTime) }}</dd></div>
          <div><dt class="text-muted-foreground">更新时间</dt><dd class="m-0 mt-1 text-foreground">{{ formatTime(user?.updateTime) }}</dd></div>
        </dl>
      </Card>

      <Card class="p-5 sm:p-6">
        <h2 class="m-0 text-base font-semibold text-foreground">绑定邮箱</h2>
        <p class="mb-0 mt-3 text-sm text-muted-foreground">用于登录、找回密码和接收重要通知。</p>
        <div class="mt-4 rounded-lg bg-muted/60 px-4 py-3">
          <p class="m-0 text-xs text-muted-foreground">当前邮箱</p>
          <p v-if="user?.email" class="m-0 mt-1 break-all text-sm font-medium text-foreground">{{ user.email }}</p>
          <Badge v-else variant="warning">未绑定邮箱</Badge>
        </div>
        <form class="mt-5 flex flex-col gap-2" novalidate @submit.prevent="saveEmail">
          <label for="bind-email" class="text-sm font-medium text-foreground">{{ user?.email ? '更新邮箱' : '绑定邮箱' }}</label>
          <Input id="bind-email" v-model="emailDraft" :placeholder="user?.email ? '输入新邮箱' : '输入要绑定的邮箱'" autocomplete="email" :aria-invalid="Boolean(emailError)" :aria-describedby="emailError ? 'bind-email-error' : undefined" />
          <span v-if="emailError" id="bind-email-error" class="text-xs text-destructive" role="alert">{{ emailError }}</span>
          <Button type="submit" class="mt-1 self-start" :disabled="savingEmail">{{ savingEmail ? '保存中…' : '保存邮箱' }}</Button>
        </form>
      </Card>
    </div>
  </main>
</template>
