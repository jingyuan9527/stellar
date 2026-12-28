<script setup lang="ts">
import { computed, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { useRoute } from 'vue-router'
import Drawer from '@/components/ui/drawer/Drawer.vue'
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
const route = useRoute()
const fullScreen = computed(() => route.meta.fullScreen === true)
const fixedWorkbench = computed(() => route.meta.fixedWorkbench === true)
const desktopFixedWorkbench = computed(() => fixedWorkbench.value && !isMobile.value)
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
  if (!mobile) mobileSiderShow.value = false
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
  <div class="flex h-screen w-full overflow-hidden bg-background text-foreground">
    <template v-if="!authStore.isLogin">
      <div class="layout-main flex min-w-0 flex-1 flex-col">
        <PublicHeader />
        <main class="layout-content public-content min-h-0 flex-1" :class="fullScreen || desktopFixedWorkbench ? 'overflow-hidden' : 'overflow-y-auto'" >
          <div
            class="guest-content flex flex-col"
            :class="desktopFixedWorkbench
              ? 'h-full min-h-0 px-3 py-3 md:px-4 md:py-4'
              : fullScreen
              ? 'h-full min-h-0'
              : 'min-h-[calc(100vh-80px)] px-3 py-3 md:min-h-[calc(100vh-88px)] md:px-4 md:py-4'"
          >
            <div class="min-w-0 flex-1" :class="(fullScreen || desktopFixedWorkbench) && 'flex min-h-0 w-full'">
              <RouterView v-slot="{ Component }">
                <Transition name="page" mode="out-in">
                  <component :is="Component" :key="refreshKey" :class="desktopFixedWorkbench && 'h-full w-full'" />
                </Transition>
              </RouterView>
            </div>
            <AppFooter v-if="!fullScreen && !desktopFixedWorkbench" />
          </div>
        </main>
      </div>
    </template>

    <template v-else>
      <LayoutSider v-if="!isMobile" />
      <Drawer v-model:open="mobileSiderShow" side="left" class="[&>div]:w-[240px] [&>div]:p-0">
        <div class="flex h-16 shrink-0 items-center gap-3 px-4">
          <span class="flex size-10 items-center justify-center rounded-xl bg-primary text-primary-foreground shadow-sm">
            <component :is="iconMap.grid" class="size-4" />
          </span>
          <span class="min-w-0">
            <span class="block text-[17px] font-semibold tracking-[-0.02em]">Stellar</span>
            <span class="mt-0.5 block text-[11px] tracking-[0.1em] text-muted-foreground">AFTER HOURS</span>
          </span>
        </div>
        <LayoutMenu @select="mobileSiderShow = false" />
      </Drawer>
      <div class="layout-main flex min-w-0 flex-1 flex-col">
        <LayoutHeader @open-theme="themeDrawerShow = true" @toggle-sider="handleToggleSider" />
        <LayoutTabs v-if="authStore.isLogin" @refresh="handleRefresh" />
        <main
          class="layout-content min-h-0 flex-1 bg-background"
          :class="fullScreen
            ? 'overflow-hidden'
            : desktopFixedWorkbench
            ? 'overflow-hidden px-3 py-3 md:px-4 md:py-4'
            : 'overflow-y-auto px-3 py-3 md:px-4 md:py-4'"
        >
          <RouterView v-slot="{ Component }">
            <Transition name="page" mode="out-in">
              <component :is="Component" :key="refreshKey" :class="desktopFixedWorkbench && 'h-full w-full'" />
            </Transition>
          </RouterView>
        </main>
      </div>
    </template>

    <ThemeDrawer v-model:show="themeDrawerShow" />
  </div>
</template>

<style scoped>
.layout-content {
  --content-height: calc(100vh - 56px);
}

.layout-content:not(.public-content) {
  --content-height: calc(100vh - 96px);
}
</style>
