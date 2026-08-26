<script setup lang="ts">
import { h, onMounted, reactive, ref } from 'vue'
import {
  NButton,
  NCard,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NPopconfirm,
  NSelect,
  NSpace,
  NTag,
  useDialog,
  useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules } from 'naive-ui'
import { useAuthStore } from '@/store/auth'
import { getUserList, createUser, updateUserStatus, updateUserRole, resetUserPassword, deleteUser } from '@/api/user'
import type { SysUser } from '@/types/api'
import StateError from '@/components/StateError.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'

const message = useMessage()
const dialog = useDialog()
const authStore = useAuthStore()

const loading = ref(false)
const loadError = ref(false)
const users = ref<SysUser[]>([])

// ---------- 列表 ----------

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

function formatTime(v?: string | null) {
  return v ? v.replace('T', ' ').slice(0, 19) : '-'
}

const columns: DataTableColumns<SysUser> = [
  { title: 'ID', key: 'id', width: 64 },
  { title: '用户名', key: 'username', width: 140 },
  { title: '昵称', key: 'nickname', width: 140, render: (r) => r.nickname || '-' },
  { title: '邮箱', key: 'email', ellipsis: { tooltip: true }, render: (r) => r.email || '-' },
  {
    title: '状态',
    key: 'status',
    width: 90,
    render: (r) =>
      h(NTag, { type: r.status === 1 ? 'success' : 'error', size: 'small', bordered: false }, () =>
        r.status === 1 ? '启用' : '禁用',
      ),
  },
  {
    title: '角色',
    key: 'role',
    width: 90,
    render: (r) =>
      h(NTag, { type: r.role === 'admin' ? 'warning' : 'default', size: 'small', bordered: false }, () =>
        r.role === 'admin' ? '管理员' : '用户',
      ),
  },
  { title: '创建时间', key: 'createTime', width: 170, render: (r) => formatTime(r.createTime) },
  {
    title: '操作',
    key: 'actions',
    width: 300,
    render: (r) => {
      const isSelf = authStore.userInfo?.id === r.id
      return h(NSpace, { size: 'small', wrap: false }, () => [
        h(
          NButton,
          {
            size: 'tiny',
            tertiary: true,
            disabled: isSelf,
            onClick: () => handleToggleStatus(r),
          },
          () => (r.status === 1 ? '禁用' : '启用'),
        ),
        h(
          NButton,
          {
            size: 'tiny',
            tertiary: true,
            type: 'info',
            disabled: isSelf,
            onClick: () => handleToggleRole(r),
          },
          () => (r.role === 'admin' ? '降为用户' : '设为管理员'),
        ),
        h(
          NButton,
          { size: 'tiny', tertiary: true, type: 'warning', onClick: () => handleResetPassword(r) },
          () => '重置密码',
        ),
        h(
          NPopconfirm,
          { onPositiveClick: () => handleDelete(r) },
          {
            trigger: () =>
              h(NButton, { size: 'tiny', tertiary: true, type: 'error' }, () => '删除'),
            default: () => `确认删除用户 ${r.username}？（逻辑删除，用户名不可复用）`,
          },
        ),
      ])
    },
  },
]

async function handleToggleStatus(r: SysUser) {
  const next: 0 | 1 = r.status === 1 ? 0 : 1
  try {
    await updateUserStatus(r.id, next)
    message.success(next === 1 ? '已启用' : '已禁用并踢出会话')
    await loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleToggleRole(r: SysUser) {
  const next: 'admin' | 'user' = r.role === 'admin' ? 'user' : 'admin'
  try {
    await updateUserRole(r.id, next)
    message.success(next === 'admin' ? `已将 ${r.username} 设为管理员` : `已将 ${r.username} 降为普通用户（会话已踢出）`)
    await loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

function handleResetPassword(r: SysUser) {
  dialog.warning({
    title: '重置密码',
    content: `将 ${r.username} 的密码重置为系统初始口令？重置后该账号下次登录强制修改密码，且现有会话全部失效。`,
    positiveText: '重置',
    negativeText: '取消',
    onPositiveClick: async () => {
      try {
        const pwd = await resetUserPassword(r.id)
        dialog.info({
          title: '重置成功',
          content: `${r.username} 的新密码为：${pwd}\n请立即告知该用户，此弹窗仅展示一次。`,
          positiveText: '知道了',
        })
      } catch {
        // 错误已由拦截器提示
      }
    },
  })
}

async function handleDelete(r: SysUser) {
  try {
    await deleteUser(r.id)
    message.success(`已删除用户 ${r.username}`)
    await loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

// ---------- 创建用户 ----------

const showCreate = ref(false)
const creating = ref(false)
const createFormRef = ref<FormInst | null>(null)
const createForm = reactive({
  username: '',
  nickname: '',
  email: '',
  password: '',
  role: 'user' as 'admin' | 'user',
})
const createRules: FormRules = {
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_-]{3,32}$/, message: '3-32 位字母、数字、下划线或短横线', trigger: 'blur' },
  ],
  email: [{ type: 'email', message: '邮箱格式不正确', trigger: 'blur' }],
}

function openCreate() {
  createForm.username = ''
  createForm.nickname = ''
  createForm.email = ''
  createForm.password = ''
  createForm.role = 'user'
  showCreate.value = true
}

async function submitCreate(e: Event) {
  e.preventDefault()
  try {
    await createFormRef.value?.validate()
  } catch {
    return
  }
  creating.value = true
  try {
    await createUser({
      username: createForm.username.trim(),
      nickname: createForm.nickname.trim() || undefined,
      email: createForm.email.trim() || undefined,
      password: createForm.password || undefined,
      role: createForm.role,
    })
    message.success(createForm.password ? '用户已创建' : '用户已创建（初始口令登录后强制修改）')
    showCreate.value = false
    await loadData()
  } catch {
    // 错误已由拦截器提示
  } finally {
    creating.value = false
  }
}

onMounted(loadData)
</script>

<template>
  <div class="user-manage">
    <NCard title="用户管理" :bordered="false">
      <template #header-extra>
        <NButton type="primary" @click="openCreate">新建用户</NButton>
      </template>
      <div class="user-tip">
        管理员由「角色」列控制（sys_user.role），不能对当前登录账号执行禁用/删除/角色变更，
        最后一个可用管理员受保护。
      </div>
      <StateError v-if="loadError" @retry="loadData" />
      <NDataTable
        v-else
        :columns="columns"
        :data="users"
        :loading="loading"
        :bordered="false"
        size="small"
        :scroll-x="1000"
      >
        <template #empty>
          <BrandEmpty size="small" title="暂无用户" description="创建用户后可在此管理" />
        </template>
      </NDataTable>
    </NCard>

    <NModal
      v-model:show="showCreate"
      preset="card"
      title="新建用户"
      class="user-create-modal"
      :style="{ width: '420px', maxWidth: '92vw' }"
    >
      <NForm ref="createFormRef" :model="createForm" :rules="createRules" label-placement="top">
        <NFormItem label="用户名" path="username">
          <NInput v-model:value="createForm.username" placeholder="3-32 位字母/数字/下划线" clearable />
        </NFormItem>
        <NFormItem label="昵称（选填）" path="nickname">
          <NInput v-model:value="createForm.nickname" placeholder="默认同用户名" clearable />
        </NFormItem>
        <NFormItem label="邮箱（选填）" path="email">
          <NInput v-model:value="createForm.email" placeholder="用于找回密码" clearable />
        </NFormItem>
        <NFormItem label="初始密码（选填）" path="password">
          <NInput
            v-model:value="createForm.password"
            type="password"
            show-password-on="click"
            placeholder="留空则使用系统初始口令并强制首登修改"
          />
        </NFormItem>
        <NFormItem label="角色" path="role">
          <NSelect
            v-model:value="createForm.role"
            :options="[
              { label: '普通用户', value: 'user' },
              { label: '管理员', value: 'admin' },
            ]"
          />
        </NFormItem>
        <NSpace justify="end">
          <NButton @click="showCreate = false">取消</NButton>
          <NButton type="primary" :loading="creating" attr-type="submit" @click="submitCreate">
            创建
          </NButton>
        </NSpace>
      </NForm>
    </NModal>
  </div>
</template>

<style scoped>
.user-manage {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.user-tip {
  margin-bottom: var(--sp-4);
  font-size: var(--fs-sm);
  color: var(--c-text-3);
}
</style>
