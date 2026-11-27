<script setup lang="ts">
import { computed, watchEffect, onMounted, onUnmounted } from 'vue'
import { darkTheme, zhCN, dateZhCN } from 'naive-ui'
import { useThemeStore } from '@/store/theme'
import { buildThemeOverrides } from '@/utils/themeOverrides'
import ErrorBoundary from '@/components/ErrorBoundary.vue'
import { installCommandPalette, useCommandPalette } from '@/composables/useCommandPalette'
import CommandPalette from '@/components/CommandPalette.vue'
import QuickCaptureModal from '@/components/QuickCaptureModal.vue'

const { onGlobalKeydown } = useCommandPalette()
onMounted(() => window.addEventListener('keydown', onGlobalKeydown))
onUnmounted(() => window.removeEventListener('keydown', onGlobalKeydown))

const themeStore = useThemeStore()

const theme = computed(() => (themeStore.darkMode ? darkTheme : null))

// 主题覆盖统一由 utils/themeOverrides.ts 生成（与 discrete API 共用）
const themeOverrides = computed(() => buildThemeOverrides(themeStore.primaryColor))

watchEffect(() => {
  document.documentElement.style.setProperty('--primary-color', themeStore.primaryColor)
  document.documentElement.dataset.theme = themeStore.darkMode ? 'dark' : 'light'
})
</script>

<template>
  <NConfigProvider :theme="theme" :theme-overrides="themeOverrides" :locale="zhCN" :date-locale="dateZhCN">
    <NLoadingBarProvider>
      <NDialogProvider>
        <NMessageProvider>
          <NNotificationProvider>
            <ErrorBoundary>
              <RouterView />
            </ErrorBoundary>
            <CommandPalette />
            <QuickCaptureModal />
          </NNotificationProvider>
        </NMessageProvider>
      </NDialogProvider>
    </NLoadingBarProvider>
  </NConfigProvider>
</template>
