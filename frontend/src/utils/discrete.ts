import { createDiscreteApi, darkTheme, zhCN, dateZhCN } from 'naive-ui'
import { reactive, watchEffect } from 'vue'
import { useThemeStore } from '@/store/theme'
import { buildThemeOverrides } from '@/utils/themeOverrides'

let installed = false

export function setupDiscreteApi() {
  if (installed) return
  installed = true

  const themeStore = useThemeStore()
  const configProviderProps = reactive<Record<string, unknown>>({})

  watchEffect(() => {
    // 与 App.vue 共用同一份主题覆盖来源，避免双轨漂移
    configProviderProps.theme = themeStore.darkMode ? darkTheme : null
    configProviderProps.themeOverrides = buildThemeOverrides(themeStore.primaryColor)
    configProviderProps.locale = zhCN
    configProviderProps.dateLocale = dateZhCN
  })

  const discrete = createDiscreteApi(
    ['message', 'dialog', 'notification', 'loadingBar'] as const,
    { configProviderProps: configProviderProps as never },
  )

  window.$message = discrete.message
  window.$dialog = discrete.dialog
  window.$notification = discrete.notification
  window.$loadingBar = discrete.loadingBar
}
