<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Input from '@/components/ui/input/Input.vue'
import PageHeading from '@/components/ui/page-heading/PageHeading.vue'
import { useAuthStore } from '@/store/auth'
import { changePassword } from '@/api/user'

const router = useRouter()
const authStore = useAuthStore()
const saving = ref(false)
const errors = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })
const form = reactive({ oldPassword: '', newPassword: '', confirmPassword: '' })

function validate(): boolean {
  errors.oldPassword = form.oldPassword ? '' : '请输入当前密码'
  errors.newPassword = !form.newPassword
    ? '请输入新密码'
    : form.newPassword.length < 6 || form.newPassword.length > 32
      ? '新密码长度需在 6-32 位之间'
      : ''
  errors.confirmPassword = !form.confirmPassword
    ? '请再次输入新密码'
    : form.confirmPassword !== form.newPassword
      ? '两次输入的新密码不一致'
      : ''
  return !Object.values(errors).some(Boolean)
}

async function handleSubmit() {
  if (!validate()) return
  saving.value = true
  try {
    await changePassword({ oldPassword: form.oldPassword, newPassword: form.newPassword })
    window.$message?.success('密码修改成功')
    if (authStore.userInfo) authStore.userInfo.mustChangePassword = 0
    router.replace('/')
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <main class="flex justify-center py-6">
    <Card class="w-full max-w-md p-6">
      <PageHeading class="border-b-0 pb-0" title="修改密码" />
      <p class="mb-0 mt-2 rounded-md border border-solid border-primary/20 bg-primary/5 px-3 py-2 text-sm leading-6 text-muted-foreground">
        当前账号使用初始默认密码，为保障安全请先设置新密码后再使用系统。
      </p>
      <form class="mt-6 space-y-4" novalidate @submit.prevent="handleSubmit">
        <label class="block">
          <span class="mb-1.5 block text-sm font-medium text-foreground">当前密码</span>
          <Input v-model="form.oldPassword" type="password" placeholder="请输入当前密码" autocomplete="current-password" :aria-invalid="Boolean(errors.oldPassword)" />
          <span v-if="errors.oldPassword" class="mt-1 block text-xs text-destructive">{{ errors.oldPassword }}</span>
        </label>
        <label class="block">
          <span class="mb-1.5 block text-sm font-medium text-foreground">新密码</span>
          <Input v-model="form.newPassword" type="password" placeholder="6-32 位" autocomplete="new-password" :aria-invalid="Boolean(errors.newPassword)" />
          <span v-if="errors.newPassword" class="mt-1 block text-xs text-destructive">{{ errors.newPassword }}</span>
        </label>
        <label class="block">
          <span class="mb-1.5 block text-sm font-medium text-foreground">确认新密码</span>
          <Input v-model="form.confirmPassword" type="password" placeholder="再次输入新密码" autocomplete="new-password" :aria-invalid="Boolean(errors.confirmPassword)" />
          <span v-if="errors.confirmPassword" class="mt-1 block text-xs text-destructive">{{ errors.confirmPassword }}</span>
        </label>
        <div class="flex justify-end pt-2">
          <Button type="submit" :disabled="saving">{{ saving ? '提交中…' : '确认修改' }}</Button>
        </div>
      </form>
    </Card>
  </main>
</template>
