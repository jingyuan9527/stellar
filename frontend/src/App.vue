<script setup lang="ts">
import { watchEffect, onMounted, onUnmounted } from 'vue'
import { useThemeStore } from '@/store/theme'
import { syncUiTheme } from '@/utils/themeBridge'
import ErrorBoundary from '@/components/ErrorBoundary.vue'
import { useCommandPalette } from '@/composables/useCommandPalette'
import CommandPalette from '@/components/CommandPalette.vue'
import QuickCaptureModal from '@/components/QuickCaptureModal.vue'
import FeedbackViewport from '@/components/ui/feedback/FeedbackViewport.vue'

const { onGlobalKeydown } = useCommandPalette()
onMounted(() => window.addEventListener('keydown', onGlobalKeydown))
onUnmounted(() => window.removeEventListener('keydown', onGlobalKeydown))

const themeStore = useThemeStore()

watchEffect(() => {
  document.documentElement.style.setProperty('--primary-color', themeStore.primaryColor)
  document.documentElement.dataset.theme = themeStore.darkMode ? 'dark' : 'light'
  syncUiTheme(themeStore.primaryColor)
})
</script>

<template>
  <ErrorBoundary>
    <RouterView />
  </ErrorBoundary>
  <CommandPalette />
  <QuickCaptureModal />
  <FeedbackViewport />
</template>
