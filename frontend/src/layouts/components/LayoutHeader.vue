<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Input from '@/components/ui/input/Input.vue'
import DropdownMenu from '@/components/ui/dropdown-menu/DropdownMenu.vue'
import Tooltip from '@/components/ui/tooltip/Tooltip.vue'
import { useThemeStore } from '@/store/theme'
import { useAuthStore } from '@/store/auth'
import { useIsMobile } from '@/composables/useBreakpoint'
import { iconMap } from '@/utils/icons'
import { changePassword } from '@/api/user'

const route = useRoute()
const router = useRouter()
const themeStore = useThemeStore()
const authStore = useAuthStore()
const isMobile = useIsMobile()

const emit = defineEmits<{ 'open-theme': []; 'toggle-sider': [] }>()

const breadcrumbItems = computed(() =>
  route.matched
    .filter((item) => item.meta?.title && item.path !== '/')
    .map((item) => ({ title: item.meta!.title!, path: item.path })),
)

const userOptions = [
  { label: '账号安全', value: 'profile' },
  { label: '修改密码', value: 'change-password' },
  { separator: true, label: '' },
  { label: '退出登录', value: 'logout', danger: true },
]

function handleUserSelect(item: { value?: string }) {
  if (item.value === 'profile') {
    router.push('/system/user-profile')
  } else if (item.value === 'change-password') {
    openPasswordModal()
  } else if (item.value === 'logout') {
    authStore.logout()
  }
}

const avatarText = computed(() => authStore.userInfo?.nickname?.charAt(0) || 'U')
const showPasswordModal = ref(false)
const saving = ref(false)
const passwordForm = ref({ oldPassword: '', newPassword: '', confirmPassword: '' })

function openPasswordModal() {
  passwordForm.value = { oldPassword: '', newPassword: '', confirmPassword: '' }
  showPasswordModal.value = true
}

async function handleSubmitPassword() {
  const { oldPassword, newPassword, confirmPassword } = passwordForm.value
  if (!oldPassword || !newPassword || !confirmPassword) {
    window.$message?.warning('请填写完整')
    return
  }
  if (newPassword !== confirmPassword) {
    window.$message?.warning('两次输入的新密码不一致')
    return
  }
  if (newPassword.length < 6 || newPassword.length > 32) {
    window.$message?.warning('新密码长度需在 6-32 位之间')
    return
  }
  saving.value = true
  try {
    await changePassword({ oldPassword, newPassword })
    window.$message?.success('密码修改成功')
    showPasswordModal.value = false
    if (authStore.userInfo) {
      authStore.userInfo.mustChangePassword = 0
    }
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <header class="flex h-14 shrink-0 items-center justify-between border-b border-solid border-border bg-background/95 px-4 backdrop-blur-sm">
    <div class="flex min-w-0 items-center gap-3">
      <Tooltip content="切换侧栏">
        <Button variant="ghost" size="icon" aria-label="切换侧栏" @click="emit('toggle-sider')">
          <component :is="iconMap.menu" class="size-5" />
        </Button>
      </Tooltip>
      <nav v-if="!isMobile && breadcrumbItems.length" class="min-w-0" aria-label="面包屑">
        <ol class="m-0 flex list-none items-center gap-1.5 p-0 text-xs">
          <li
            v-for="(item, index) in breadcrumbItems"
            :key="item.path"
            class="min-w-0 truncate"
            :class="index === breadcrumbItems.length - 1 ? 'font-medium text-foreground' : 'text-muted-foreground/80'"
          >
            <span v-if="index > 0" class="mr-1.5 text-muted-foreground/40" aria-hidden="true">/</span>
            {{ item.title }}
          </li>
        </ol>
      </nav>
    </div>

    <div class="flex items-center gap-1">
      <Tooltip :content="themeStore.darkMode ? '切换浅色模式' : '切换暗色模式'">
        <Button variant="ghost" size="icon" :aria-label="themeStore.darkMode ? '切换浅色模式' : '切换暗色模式'" @click="themeStore.toggleDarkMode()">
          <component :is="themeStore.darkMode ? iconMap.sunny : iconMap.moon" class="size-4" />
        </Button>
      </Tooltip>
      <Tooltip content="主题配置">
        <Button variant="ghost" size="icon" aria-label="主题配置" @click="emit('open-theme')">
          <component :is="iconMap.palette" class="size-4" />
        </Button>
      </Tooltip>
      <DropdownMenu v-if="authStore.isLogin" :items="userOptions" align="end" @select="handleUserSelect">
        <template #trigger>
          <button type="button" class="ui-focus flex items-center gap-2 rounded-full border border-solid border-transparent px-2 py-1 text-sm transition-colors duration-ui hover:bg-card/70">
            <span class="flex size-7 items-center justify-center rounded-full border border-solid border-border bg-card text-xs font-medium text-primary">
              {{ avatarText }}
            </span>
            <span v-if="!isMobile" class="max-w-32 truncate">{{ authStore.userInfo?.nickname || '用户' }}</span>
          </button>
        </template>
      </DropdownMenu>
      <Button v-else size="sm" @click="router.push('/login')">登录</Button>
    </div>

    <Dialog v-model:open="showPasswordModal" title="修改密码" description="更新当前账号的登录密码">
      <form class="flex flex-col gap-4" @submit.prevent="handleSubmitPassword">
        <label class="flex flex-col gap-1.5 text-sm font-medium">
          旧密码
          <Input v-model="passwordForm.oldPassword" type="password" placeholder="请输入当前密码" autocomplete="current-password" />
        </label>
        <label class="flex flex-col gap-1.5 text-sm font-medium">
          新密码
          <Input v-model="passwordForm.newPassword" type="password" placeholder="6-32 位" autocomplete="new-password" />
        </label>
        <label class="flex flex-col gap-1.5 text-sm font-medium">
          确认新密码
          <Input v-model="passwordForm.confirmPassword" type="password" placeholder="再次输入新密码" autocomplete="new-password" />
        </label>
        <div class="flex justify-end gap-2 pt-1">
          <Button variant="ghost" @click="showPasswordModal = false">取消</Button>
          <Button type="submit" :disabled="saving">{{ saving ? '保存中...' : '确认' }}</Button>
        </div>
      </form>
    </Dialog>
  </header>
</template>
