<script setup lang="ts">
import { computed, ref } from 'vue'
import { NButton, NCard, NDescriptions, NDescriptionsItem, NAvatar, NInput, NTag, NGrid, NGridItem, useMessage } from 'naive-ui'
import { useAuthStore } from '@/store/auth'
import { useThemeStore } from '@/store/theme'
import { bindEmail, getUserInfo } from '@/api/user'
import { formatTime } from '@/utils/format'

const message = useMessage()
const authStore = useAuthStore()
const themeStore = useThemeStore()
const user = computed(() => authStore.userInfo)

// 邮箱绑定：找回密码的收件地址，老账号由此补录
const emailDraft = ref('')
const savingEmail = ref(false)

async function saveEmail() {
  const email = emailDraft.value.trim()
  if (!email) {
    message.warning('请输入邮箱')
    return
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    message.warning('邮箱格式不正确')
    return
  }
  savingEmail.value = true
  try {
    await bindEmail(email)
    // 刷新本地用户信息，让页面立即显示新邮箱
    authStore.userInfo = await getUserInfo()
    emailDraft.value = ''
    message.success('邮箱已保存')
  } catch {
    // 错误已由拦截器提示
  } finally {
    savingEmail.value = false
  }
}
</script>

<template>
  <div class="profile-page">
    <NGrid :x-gap="16" :y-gap="16" :cols="4" responsive="screen" item-responsive>
      <!-- 账号安全：渐变主卡 -->
      <NGridItem span="4 m:4 l:2">
        <NCard :bordered="false" class="profile-hero-card">
          <div class="profile-header">
            <NAvatar round size="large" color="rgba(255,255,255,0.2)">
              {{ user?.nickname?.charAt(0) || 'U' }}
            </NAvatar>
            <div class="profile-name">
              <h3>{{ user?.nickname || '用户' }}</h3>
              <NTag size="small" style="background: rgba(255,255,255,0.2); color: #fff; border: none;">管理员</NTag>
            </div>
          </div>
        </NCard>
      </NGridItem>

      <!-- 基本信息 -->
      <NGridItem span="4 m:2 l:1">
        <NCard title="基本信息" :bordered="false" class="profile-info-card">
          <NDescriptions :column="1" label-placement="left" bordered>
            <NDescriptionsItem label="用户ID">{{ user?.id }}</NDescriptionsItem>
            <NDescriptionsItem label="用户名">{{ user?.username }}</NDescriptionsItem>
            <NDescriptionsItem label="昵称">{{ user?.nickname }}</NDescriptionsItem>
            <NDescriptionsItem label="状态">
              <NTag :type="user?.status === 1 ? 'success' : 'error'">
                {{ user?.status === 1 ? '启用' : '禁用' }}
              </NTag>
            </NDescriptionsItem>
            <NDescriptionsItem label="创建时间">{{ formatTime(user?.createTime) }}</NDescriptionsItem>
            <NDescriptionsItem label="更新时间">{{ formatTime(user?.updateTime) }}</NDescriptionsItem>
          </NDescriptions>
        </NCard>
      </NGridItem>

      <!-- 绑定邮箱 -->
      <NGridItem span="4 m:2 l:1">
        <NCard title="绑定邮箱" :bordered="false" class="profile-info-card">
          <div class="email-row">
            <div class="email-current">
              当前邮箱：
              <span v-if="user?.email" class="email-value">{{ user.email }}</span>
              <NTag v-else size="small" type="warning">未绑定（无法自助找回密码）</NTag>
            </div>
            <div class="email-edit">
              <NInput
                v-model:value="emailDraft"
                :placeholder="user?.email ? '输入新邮箱' : '输入要绑定的邮箱'"
                clearable
                @keyup.enter="saveEmail"
              />
              <NButton type="primary" :loading="savingEmail" @click="saveEmail">保存</NButton>
            </div>
          </div>
        </NCard>
      </NGridItem>
    </NGrid>
  </div>
</template>

<style scoped>
.profile-page {
  width: 100%;
}

.profile-hero-card {
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  border-radius: var(--r-xl);
}

.profile-hero-card :deep(.n-card-header__main) {
  color: #fff;
}

.profile-header {
  display: flex;
  align-items: center;
  gap: 16px;
}

.profile-name {
  display: flex;
  align-items: center;
  gap: 10px;
}

.profile-name h3 {
  margin: 0;
  color: #fff;
}

.profile-info-card {
  height: 100%;
  border-radius: var(--r-xl);
}

.email-row {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.email-current {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
}

.email-value {
  color: var(--c-text-1);
}

.email-edit {
  display: flex;
  gap: var(--sp-3);
}

@media (max-width: 768px) {
  .email-edit {
    flex-direction: column;
  }
}
</style>
