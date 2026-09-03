<script setup lang="ts">
import { h } from 'vue'
import { NIcon } from 'naive-ui'
import { useThemeStore } from '@/store/theme'
import { iconMap } from '@/utils/icons'
import LayoutMenu from './LayoutMenu.vue'

const themeStore = useThemeStore()

function renderLogoIcon() {
  return h(NIcon, { size: 20, color: '#fff' }, { default: () => h(iconMap.grid) })
}
</script>

<template>
  <NLayoutSider
    bordered
    collapse-mode="width"
    :collapsed-width="64"
    :width="220"
    :collapsed="themeStore.siderCollapsed"
    show-trigger="bar"
    @collapse="themeStore.siderCollapsed = true"
    @expand="themeStore.siderCollapsed = false"
  >
    <div class="logo" :class="{ collapsed: themeStore.siderCollapsed }">
      <div class="logo-badge">
        <component :is="renderLogoIcon" />
      </div>
      <span v-show="!themeStore.siderCollapsed" class="logo-text">Stellar</span>
    </div>
    <LayoutMenu :collapsed="themeStore.siderCollapsed" />
  </NLayoutSider>
</template>

<style scoped>
.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 14px;
  overflow: hidden;
  white-space: nowrap;
}

.logo.collapsed {
  justify-content: center;
  padding: 0;
}

/* Bento 品牌小块：渐变圆角，呼应强调卡语言 */
.logo-badge {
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

.logo-text {
  font-size: var(--fs-xl);
  font-weight: 700;
  letter-spacing: 0.5px;
}
</style>
