<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Table from '@/components/ui/table/Table.vue'
import { createUser, deleteUser, getUserList, resetUserPassword, updateUserRole, updateUserStatus } from '@/api/user'
import { useAuthStore } from '@/store/auth'
import type { SysUser } from '@/types/api'
import { formatTime } from '@/utils/format'

const authStore = useAuthStore()
const loading = ref(false)
const loadError = ref(false)
const users = ref<SysUser[]>([])
const notice = ref<{ text: string; tone: 'neutral' | 'error' } | null>(null)
let noticeTimer: number | null = null

function showNotice(text: string, tone: 'neutral' | 'error' = 'neutral') {
  notice.value = { text, tone }
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = null
    noticeTimer = null
  }, 2800)
}

async function loadData() {
  loading.value = true
  loadError.value = false
  try {
    users.value = await getUserList()
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function isCurrentUser(user: SysUser) {
  return authStore.userInfo?.id === user.id
}

async function handleToggleStatus(user: SysUser) {
  const next: 0 | 1 = user.status === 1 ? 0 : 1
  try {
    await updateUserStatus(user.id, next)
    showNotice(next === 1 ? '已启用' : '已禁用并踢出会话')
    await loadData()
  } catch {
    // 请求拦截器负责展示错误。
  }
}

async function handleToggleRole(user: SysUser) {
  const next: 'admin' | 'user' = user.role === 'admin' ? 'user' : 'admin'
  try {
    await updateUserRole(user.id, next)
    showNotice(next === 'admin' ? `已将 ${user.username} 设为管理员` : `已将 ${user.username} 降为普通用户（会话已踢出）`)
    await loadData()
  } catch {
    // 请求拦截器负责展示错误。
  }
}

const confirmAction = ref<'reset' | 'delete' | null>(null)
const confirmUser = ref<SysUser | null>(null)
const confirmBusy = ref(false)
const revealedPassword = ref<{ username: string; password: string } | null>(null)

function askAction(action: 'reset' | 'delete', user: SysUser) {
  confirmAction.value = action
  confirmUser.value = user
}

function closeConfirm() {
  if (confirmBusy.value) return
  confirmAction.value = null
  confirmUser.value = null
}

const confirmTitle = computed(() => confirmAction.value === 'reset' ? '重置密码' : '删除用户')
const confirmDescription = computed(() => {
  const user = confirmUser.value
  if (!user) return ''
  return confirmAction.value === 'reset'
    ? `将 ${user.username} 的密码重置为系统初始口令？重置后该账号下次登录强制修改密码，且现有会话全部失效。`
    : `确认删除用户 ${user.username}？逻辑删除后用户名不可复用。`
})

async function confirmActionNow() {
  const action = confirmAction.value
  const user = confirmUser.value
  if (!action || !user) return
  confirmBusy.value = true
  try {
    if (action === 'reset') {
      const password = await resetUserPassword(user.id)
      revealedPassword.value = { username: user.username, password }
      showNotice('密码已重置')
    } else {
      await deleteUser(user.id)
      showNotice(`已删除用户 ${user.username}`)
      await loadData()
    }
    confirmAction.value = null
    confirmUser.value = null
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    confirmBusy.value = false
  }
}

const showCreate = ref(false)
const creating = ref(false)
const createForm = reactive({
  username: '',
  nickname: '',
  email: '',
  password: '',
  role: 'user' as 'admin' | 'user',
})
const submitted = ref(false)

const usernameError = computed(() => {
  if (!submitted.value) return ''
  if (!createForm.username.trim()) return '请输入用户名'
  if (!/^[a-zA-Z0-9_-]{3,32}$/.test(createForm.username.trim())) return '3-32 位字母、数字、下划线或短横线'
  return ''
})
const emailError = computed(() => {
  if (!submitted.value || !createForm.email.trim()) return ''
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(createForm.email.trim()) ? '' : '邮箱格式不正确'
})
const roleOptions = [
  { label: '普通用户', value: 'user' },
  { label: '管理员', value: 'admin' },
]
const roleValue = computed({
  get: () => createForm.role,
  set: (value: string | undefined) => {
    if (value === 'admin' || value === 'user') createForm.role = value
  },
})

function openCreate() {
  Object.assign(createForm, { username: '', nickname: '', email: '', password: '', role: 'user' })
  submitted.value = false
  showCreate.value = true
}

async function submitCreate() {
  submitted.value = true
  if (usernameError.value || emailError.value) return
  creating.value = true
  try {
    await createUser({
      username: createForm.username.trim(),
      nickname: createForm.nickname.trim() || undefined,
      email: createForm.email.trim() || undefined,
      password: createForm.password || undefined,
      role: createForm.role,
    })
    showNotice(createForm.password ? '用户已创建' : '用户已创建（初始口令登录后强制修改）')
    showCreate.value = false
    await loadData()
  } catch {
    // 请求拦截器负责展示错误。
  } finally {
    creating.value = false
  }
}

onMounted(loadData)
onBeforeUnmount(() => {
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="m-0 text-2xl font-semibold text-foreground">用户管理</h1>
        <p class="mb-0 mt-1 max-w-3xl text-sm text-muted-foreground">
          管理员由角色控制。不能对当前登录账号执行禁用、删除或角色变更，最后一个可用管理员受保护。
        </p>
      </div>
      <Button @click="openCreate">新建用户</Button>
    </header>

    <div v-if="notice" role="status" class="rounded-md border border-solid px-3 py-2 text-sm" :class="notice.tone === 'error' ? 'border-destructive/30 bg-destructive/10 text-destructive' : 'border-border bg-muted text-foreground'">
      {{ notice.text }}
    </div>

    <ErrorState v-if="loadError" @retry="loadData" />
    <div v-else class="overflow-hidden rounded-lg border border-solid border-border bg-card shadow-ui">
      <div v-if="loading" class="space-y-2 p-4" aria-label="正在加载用户">
        <Skeleton v-for="index in 5" :key="index" class="h-10 w-full" />
      </div>
      <Empty v-else-if="!users.length" title="暂无用户" description="创建用户后可在此管理" />
      <template v-else>
        <div class="hidden md:block">
          <Table>
            <thead>
              <tr class="border-b border-solid border-border text-xs text-muted-foreground">
                <th class="px-4 py-3 font-medium">ID</th>
                <th class="px-4 py-3 font-medium">用户</th>
                <th class="px-4 py-3 font-medium">邮箱</th>
                <th class="px-4 py-3 font-medium">状态</th>
                <th class="px-4 py-3 font-medium">角色</th>
                <th class="px-4 py-3 font-medium">创建时间</th>
                <th class="px-4 py-3 text-right font-medium">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="user in users" :key="user.id" class="border-b border-solid border-border last:border-0">
                <td class="px-4 py-3 tabular-nums text-muted-foreground">{{ user.id }}</td>
                <td class="px-4 py-3">
                  <span class="font-medium text-foreground">{{ user.username }}</span>
                  <span v-if="user.nickname" class="ml-2 text-muted-foreground">{{ user.nickname }}</span>
                </td>
                <td class="px-4 py-3 text-muted-foreground">{{ user.email || '-' }}</td>
                <td class="px-4 py-3"><Badge :variant="user.status === 1 ? 'success' : 'destructive'">{{ user.status === 1 ? '启用' : '禁用' }}</Badge></td>
                <td class="px-4 py-3"><Badge :variant="user.role === 'admin' ? 'warning' : 'secondary'">{{ user.role === 'admin' ? '管理员' : '用户' }}</Badge></td>
                <td class="whitespace-nowrap px-4 py-3 text-muted-foreground">{{ formatTime(user.createTime) }}</td>
                <td class="px-4 py-3">
                  <div class="flex justify-end gap-1">
                    <Button variant="ghost" size="sm" :disabled="isCurrentUser(user)" @click="handleToggleStatus(user)">{{ user.status === 1 ? '禁用' : '启用' }}</Button>
                    <Button variant="ghost" size="sm" :disabled="isCurrentUser(user)" @click="handleToggleRole(user)">{{ user.role === 'admin' ? '降为用户' : '设为管理员' }}</Button>
                    <Button variant="ghost" size="sm" @click="askAction('reset', user)">重置密码</Button>
                    <Button variant="ghost" size="sm" class="text-destructive hover:text-destructive" :disabled="isCurrentUser(user)" @click="askAction('delete', user)">删除</Button>
                  </div>
                </td>
              </tr>
            </tbody>
          </Table>
        </div>

        <ul class="m-0 list-none divide-y divide-border p-0 md:hidden">
          <li v-for="user in users" :key="user.id" class="flex flex-col gap-3 p-4">
            <div class="flex items-start justify-between gap-3">
              <div class="min-w-0">
                <p class="m-0 font-medium text-foreground">{{ user.username }}</p>
                <p class="mb-0 mt-1 break-all text-xs text-muted-foreground">{{ user.email || '未填写邮箱' }}</p>
              </div>
              <div class="flex shrink-0 gap-1">
                <Badge :variant="user.status === 1 ? 'success' : 'destructive'">{{ user.status === 1 ? '启用' : '禁用' }}</Badge>
                <Badge :variant="user.role === 'admin' ? 'warning' : 'secondary'">{{ user.role === 'admin' ? '管理员' : '用户' }}</Badge>
              </div>
            </div>
            <div class="flex flex-wrap gap-1">
              <Button variant="outline" size="sm" :disabled="isCurrentUser(user)" @click="handleToggleStatus(user)">{{ user.status === 1 ? '禁用' : '启用' }}</Button>
              <Button variant="outline" size="sm" :disabled="isCurrentUser(user)" @click="handleToggleRole(user)">{{ user.role === 'admin' ? '降为用户' : '设为管理员' }}</Button>
              <Button variant="outline" size="sm" @click="askAction('reset', user)">重置密码</Button>
              <Button variant="outline" size="sm" class="text-destructive" :disabled="isCurrentUser(user)" @click="askAction('delete', user)">删除</Button>
            </div>
          </li>
        </ul>
      </template>
    </div>

    <Dialog v-model:open="showCreate" title="新建用户" description="为账号设置初始角色；密码留空时由系统生成初始口令。">
      <form class="grid gap-5" novalidate @submit.prevent="submitCreate">
        <label class="grid gap-1.5 text-sm font-medium">
          用户名
          <Input v-model="createForm.username" placeholder="3-32 位字母、数字、下划线或短横线" :aria-invalid="Boolean(usernameError)" />
          <span v-if="usernameError" class="text-xs font-normal text-destructive">{{ usernameError }}</span>
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          昵称（选填）
          <Input v-model="createForm.nickname" placeholder="默认同用户名" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          邮箱（选填）
          <Input v-model="createForm.email" type="email" placeholder="用于找回密码" :aria-invalid="Boolean(emailError)" />
          <span v-if="emailError" class="text-xs font-normal text-destructive">{{ emailError }}</span>
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          初始密码（选填）
          <Input v-model="createForm.password" type="password" placeholder="留空则使用系统初始口令并强制首登修改" />
        </label>
        <label class="grid gap-1.5 text-sm font-medium">
          角色
          <Select v-model="roleValue" :options="roleOptions" placeholder="选择角色" />
        </label>
        <div class="flex justify-end gap-2 pt-1">
          <Button variant="outline" :disabled="creating" @click="showCreate = false">取消</Button>
          <Button type="submit" :disabled="creating">{{ creating ? '创建中...' : '创建' }}</Button>
        </div>
      </form>
    </Dialog>

    <Dialog :open="Boolean(confirmAction)" :title="confirmTitle" :description="confirmDescription" @update:open="(value) => { if (!value) closeConfirm() }">
      <template #footer>
        <Button variant="outline" :disabled="confirmBusy" @click="closeConfirm">取消</Button>
        <Button :variant="confirmAction === 'delete' ? 'destructive' : 'default'" :disabled="confirmBusy" @click="confirmActionNow">
          {{ confirmBusy ? '处理中...' : confirmAction === 'reset' ? '重置' : '删除' }}
        </Button>
      </template>
    </Dialog>

    <Dialog :open="Boolean(revealedPassword)" title="重置成功" description="新密码仅展示一次，请立即告知用户。" @update:open="(value) => { if (!value) revealedPassword = null }">
      <div v-if="revealedPassword" class="rounded-md border border-solid border-border bg-muted p-4">
        <p class="m-0 text-sm text-muted-foreground">{{ revealedPassword.username }} 的新密码</p>
        <p class="mb-0 mt-2 select-all break-all font-mono text-lg font-semibold text-foreground">{{ revealedPassword.password }}</p>
      </div>
      <template #footer><Button @click="revealedPassword = null">知道了</Button></template>
    </Dialog>
  </div>
</template>
