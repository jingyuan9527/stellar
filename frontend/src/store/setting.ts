import { defineStore } from 'pinia'
import { ref } from 'vue'
import { getSetting, setSetting } from '@/api/ai'

/** 密藏书签总开关的 sys_setting key */
export const SECRET_BOOKMARK_ENABLED_KEY = 'secret_bookmark_enabled'

/**
 * 全局功能开关 store：承载不归属具体业务实体的 sys_setting 开关。
 * <p>目前仅密藏书签总开关。关闭后后台所有密藏入口隐藏，
 * 用于演示场景下彻底收起该功能（存量密藏数据不受影响）。
 */
export const useSettingStore = defineStore('setting', () => {
  /** 密藏功能是否启用。默认 true：库里无记录或读取失败时按启用处理，避免误隐藏。 */
  const secretEnabled = ref(true)
  /** 是否已加载过。避免多页面重复请求。 */
  const secretLoaded = ref(false)

  /** 加载密藏开关（幂等；已加载则跳过）。 */
  async function loadSecretEnabled() {
    if (secretLoaded.value) return
    try {
      const v = await getSetting(SECRET_BOOKMARK_ENABLED_KEY)
      secretEnabled.value = v !== '0'
    } catch {
      // 读取失败沿用默认 true，错误已由拦截器提示
      secretEnabled.value = true
    } finally {
      secretLoaded.value = true
    }
  }

  /** 写入密藏开关并同步本地状态。 */
  async function setSecretEnabled(v: boolean) {
    await setSetting(SECRET_BOOKMARK_ENABLED_KEY, v ? '1' : '0')
    secretEnabled.value = v
  }

  return { secretEnabled, loadSecretEnabled, setSecretEnabled }
})
