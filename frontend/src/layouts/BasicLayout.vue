<script setup lang="ts">
import { ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { NLayout, NLayoutContent, NBackTop, NDrawer, NDrawerContent, NIcon } from 'naive-ui'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useThemeStore } from '@/store/theme'
import { useAuthStore } from '@/store/auth'
import { useAiNotifyStore } from '@/store/aiNotify'
import { iconMap } from '@/utils/icons'
import LayoutSider from './components/LayoutSider.vue'
import LayoutHeader from './components/LayoutHeader.vue'
import LayoutTabs from './components/LayoutTabs.vue'
import LayoutMenu from './components/LayoutMenu.vue'
import PublicHeader from './components/PublicHeader.vue'
import ThemeDrawer from './components/ThemeDrawer.vue'
import AppFooter from '@/components/AppFooter.vue'

const isMobile = useIsMobile()
const themeStore = useThemeStore()
const authStore = useAuthStore()
const aiNotifyStore = useAiNotifyStore()

const themeDrawerShow = ref(false)
const refreshKey = ref(0)
const mobileSiderShow = ref(false)

function handleToggleSider() {
  if (isMobile.value) {
    mobileSiderShow.value = true
  } else {
    themeStore.toggleSiderCollapsed()
  }
}

function handleRefresh() {
  refreshKey.value++
}

watch(isMobile, (mobile) => {
  if (!mobile) {
    mobileSiderShow.value = false
  }
})

watch(() => authStore.isLogin, () => {
  aiNotifyStore.disconnect()
  aiNotifyStore.connect()
})

onMounted(() => {
  aiNotifyStore.connect()
})

onBeforeUnmount(() => {
  aiNotifyStore.disconnect()
})
</script>

<template>
  <NLayout position="absolute" has-sider>
    <!-- 游客态：独立顶栏 + 内容，无后台侧栏 -->
    <NLayout v-if="!authStore.isLogin" class="layout-main">
      <PublicHeader />
      <NLayoutContent
        class="layout-content public-content"
        :content-style="isMobile ? 'padding: 12px;' : 'padding: 16px;'"
        :native-scrollbar="false"
      >
        <!-- flex 列容器：内容不足一屏时页脚贴底，超出时自然下推 -->
        <div class="guest-content">
          <RouterView v-slot="{ Component }">
            <Transition name="page" mode="out-in">
              <component :is="Component" :key="refreshKey" />
            </Transition>
          </RouterView>
          <AppFooter />
        </div>
        <NBackTop :right="isMobile ? 16 : 40" :bottom="isMobile ? 16 : 40" />
      </NLayoutContent>
    </NLayout>

    <!-- 登录态：完整后台壳 -->
    <template v-else>
      <LayoutSider v-if="!isMobile" />

      <NDrawer v-model:show="mobileSiderShow" placement="left" :width="240" class="mobile-sider">
        <NDrawerContent :native-scrollbar="false">
          <div class="mobile-logo">
            <div class="mobile-logo-badge">
              <NIcon size="20" color="#fff">
                <component :is="iconMap.grid" />
              </NIcon>
            </div>
            <span class="mobile-logo-text">Stellar</span>
          </div>
          <LayoutMenu @select="mobileSiderShow = false" />
        </NDrawerContent>
      </NDrawer>

      <NLayout class="layout-main">
        <LayoutHeader @open-theme="themeDrawerShow = true" @toggle-sider="handleToggleSider" />
        <LayoutTabs v-if="authStore.isLogin" @refresh="handleRefresh" />
        <NLayoutContent
          class="layout-content"
          :content-style="isMobile ? 'padding: 12px;' : 'padding: 16px;'"
          :native-scrollbar="false"
        >
          <RouterView v-slot="{ Component }">
            <Transition name="page" mode="out-in">
              <component :is="Component" :key="refreshKey" />
            </Transition>
          </RouterView>
          <NBackTop :right="isMobile ? 16 : 40" :bottom="isMobile ? 16 : 40" />
        </NLayoutContent>
      </NLayout>
    </template>

    <ThemeDrawer v-model:show="themeDrawerShow" />
  </NLayout>
</template>

<style scoped>
.layout-main {
  display: flex;
  flex-direction: column;
  height: 100vh;
}

.layout-content {
  flex: 1;
  min-height: 0;
}

/* 内容区高度令牌：56px 顶栏 / +40px 多标签栏。
   全屏工具页（json/cover）引用 --content-height，替代 calc(100vh - 魔法数字)。 */
.public-content {
  --content-height: calc(100vh - 56px);
  /* 与 content-style 内边距对齐，供 guest-content 贴底计算 */
  --guest-pad-x: 16px;
  background: var(--c-bg);
}

.guest-content {
  display: flex;
  flex-direction: column;
  /* naive 自定义滚动下内容盒高度由内容撑开，min-height:% 失效；
     只能按视口算：视口 - 顶栏(56px) - 内边距（上下各 --guest-pad-x）。 */
  min-height: calc(var(--content-height) - var(--guest-pad-x) - var(--guest-pad-x));
}

@media (max-width: 768px) {
  .public-content {
    --guest-pad-x: 12px;
  }
}

.layout-content:not(.public-content) {
  --content-height: calc(100vh - 96px);
  background: var(--c-bg);
}

.mobile-logo {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 18px;
  border-bottom: 1px solid var(--n-border-color, rgba(0, 0, 0, 0.06));
}

.mobile-logo-badge {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  flex-shrink: 0;
  border-radius: var(--r-lg);
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  box-shadow: var(--sh-card);
}

.mobile-logo-text {
  font-size: var(--fs-xl);
  font-weight: 700;
  letter-spacing: 0.5px;
}
</style>