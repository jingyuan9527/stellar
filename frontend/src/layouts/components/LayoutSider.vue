<script setup lang="ts">
import { useThemeStore } from '@/store/theme'
import { iconMap } from '@/utils/icons'
import LayoutMenu from './LayoutMenu.vue'

const themeStore = useThemeStore()
</script>

<template>
  <aside
    class="relative z-30 flex h-full shrink-0 flex-col border-r border-solid border-border bg-secondary transition-[width] duration-ui"
    :class="themeStore.siderCollapsed ? 'w-[76px]' : 'w-[286px]'"
    aria-label="侧栏"
  >
    <div
      class="flex h-16 shrink-0 items-center gap-3 px-4"
      :class="themeStore.siderCollapsed && 'justify-center px-0'"
    >
      <div class="flex size-10 shrink-0 items-center justify-center rounded-xl bg-primary text-primary-foreground shadow-sm">
        <component :is="iconMap.grid" class="size-4" />
      </div>
      <div v-if="!themeStore.siderCollapsed" class="min-w-0">
        <span class="block truncate text-[17px] font-semibold tracking-[-0.02em]">Stellar</span>
        <span class="mt-0.5 block text-[11px] tracking-[0.1em] text-muted-foreground">AFTER HOURS</span>
      </div>
    </div>
    <LayoutMenu :collapsed="themeStore.siderCollapsed" class="pt-3" />
    <button
      type="button"
      class="ui-focus mx-4 mb-3 flex h-9 shrink-0 appearance-none items-center justify-center rounded-md border-0 bg-transparent text-muted-foreground transition-colors duration-ui hover:bg-card/60 hover:text-foreground"
      :aria-label="themeStore.siderCollapsed ? '展开侧栏' : '折叠侧栏'"
      :title="themeStore.siderCollapsed ? '展开侧栏' : '折叠侧栏'"
      :aria-expanded="!themeStore.siderCollapsed"
      @click="themeStore.toggleSiderCollapsed()"
    >
      <component :is="iconMap.menu" class="size-4" />
    </button>
  </aside>
</template>
