<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRouter, useRoute, type RouteRecordRaw } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Tooltip from '@/components/ui/tooltip/Tooltip.vue'
import { useThemeStore } from '@/store/theme'
import { useMenuStore } from '@/store/menu'
import { useIsMobile } from '@/composables/useBreakpoint'
import { iconMap } from '@/utils/icons'
import { routes } from '@/router'

const router = useRouter()
const route = useRoute()
const themeStore = useThemeStore()
const menuStore = useMenuStore()
const isMobile = useIsMobile()
const mobileNavShow = ref(false)

interface NavItem {
  label: string
  to: string
}

function joinPath(parent: string, child: string) {
  if (child.startsWith('/')) return child
  const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
  return `${base}/${child}`
}

const navItems = computed<NavItem[]>(() => {
  const items: NavItem[] = []
  const seen = new Set<string>()
  const publicKeySet = new Set(menuStore.publicKeys)
  const collectPublicLeaves = (records: RouteRecordRaw[], parentPath: string): RouteRecordRaw[] =>
    records.flatMap((record) => {
      if (record.meta?.hidden) return []
      const fullPath = joinPath(parentPath, record.path)
      const visibleChildren = (record.children ?? []).filter((child) => !child.meta?.hidden)
      if (visibleChildren.length > 0) return collectPublicLeaves(visibleChildren, fullPath)
      return record.meta?.requiresAuth === false || publicKeySet.has(fullPath) ? [record] : []
    })
  const topLevel = (routes.find((item) => item.name === 'Root')?.children ?? [])
    .filter((item) => !item.meta?.hidden)
    .sort((a, b) => ((a.meta?.order as number) ?? 999) - ((b.meta?.order as number) ?? 999))
  for (const section of topLevel) {
    const fullPath = joinPath('', section.path)
    const visibleChildren = (section.children ?? []).filter((child) => !child.meta?.hidden)
    if (visibleChildren.length > 0) {
      const leaves = collectPublicLeaves(visibleChildren, fullPath).sort(
        (a, b) => ((a.meta?.order as number) ?? 999) - ((b.meta?.order as number) ?? 999),
      )
      if (!leaves.length) continue
      const entry = joinPath(fullPath, leaves[0].path)
      if (seen.has(entry)) continue
      seen.add(entry)
      items.push({ label: section.meta?.title as string, to: entry })
    } else if (section.meta?.requiresAuth === false && !seen.has(fullPath)) {
      seen.add(fullPath)
      items.push({ label: section.meta?.title as string, to: fullPath })
    }
  }
  return items
})

function isActive(to: string) {
  if (route.path === to) return true
  const hits = navItems.value.filter((item) => item.to !== '/' && route.path.startsWith(`${item.to}/`))
  if (!hits.length) return false
  const longest = hits.reduce((a, b) => (b.to.length > a.to.length ? b : a))
  return longest.to === to
}

onMounted(() => {
  menuStore.loadPublicConfig()
})

function go(to: string) {
  mobileNavShow.value = false
  router.push(to)
}
</script>

<template>
  <header class="sticky top-0 z-10 flex h-14 shrink-0 items-center justify-between gap-4 border-b border-solid border-border bg-background/95 px-4 backdrop-blur-sm sm:px-6">
    <RouterLink to="/home" class="ui-focus flex shrink-0 items-center gap-2 rounded-md text-foreground no-underline" aria-label="Stellar 首页">
      <span class="flex size-8 items-center justify-center rounded-lg bg-primary text-primary-foreground shadow-sm">
        <component :is="iconMap.grid" class="size-4" />
      </span>
      <span class="text-base font-semibold">Stellar</span>
    </RouterLink>

    <nav v-if="!isMobile" class="flex min-w-0 items-center gap-1" aria-label="主导航">
      <RouterLink
        v-for="item in navItems"
        :key="item.to"
        :to="item.to"
        class="ui-focus rounded-md px-3 py-1.5 text-sm no-underline transition-colors duration-ui"
        :class="isActive(item.to)
          ? 'bg-accent font-medium text-accent-foreground'
          : 'text-muted-foreground hover:bg-muted hover:text-foreground'"
        :aria-current="isActive(item.to) ? 'page' : undefined"
      >
        {{ item.label }}
      </RouterLink>
    </nav>

    <div class="flex shrink-0 items-center gap-1">
      <Tooltip :content="themeStore.darkMode ? '切换浅色模式' : '切换暗色模式'">
        <Button variant="ghost" size="icon" :aria-label="themeStore.darkMode ? '切换浅色模式' : '切换暗色模式'" @click="themeStore.toggleDarkMode()">
          <component :is="themeStore.darkMode ? iconMap.sunny : iconMap.moon" class="size-5" />
        </Button>
      </Tooltip>
      <Button size="sm" @click="go('/login')">登录</Button>
      <Button v-if="isMobile" variant="ghost" size="icon" aria-label="打开导航菜单" @click="mobileNavShow = true">
        <component :is="iconMap.menu" class="size-5" />
      </Button>
    </div>

    <Drawer v-model:open="mobileNavShow" title="导航" side="left">
      <nav class="flex flex-col gap-1" aria-label="移动端主导航">
        <RouterLink
          v-for="item in navItems"
          :key="item.to"
          :to="item.to"
          class="ui-focus rounded-md px-3 py-2 text-sm no-underline transition-colors duration-ui"
          :class="isActive(item.to)
            ? 'bg-accent font-medium text-accent-foreground'
            : 'text-muted-foreground hover:bg-muted hover:text-foreground'"
          :aria-current="isActive(item.to) ? 'page' : undefined"
          @click="go(item.to)"
        >
          {{ item.label }}
        </RouterLink>
      </nav>
    </Drawer>
  </header>
</template>
