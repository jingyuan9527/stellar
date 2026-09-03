<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NIcon, NButton, NDrawer, NDrawerContent } from 'naive-ui'
import { useRouter, useRoute, type RouteRecordRaw } from 'vue-router'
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

/**
 * 公开导航由路由 meta + 后台游客配置驱动（铁律：禁止硬编码导航清单）：
 * 收集 天然公开（requiresAuth===false）或后台配置开放（publicKeys 命中）且未 hidden 的叶子路由，
 * 按一级类目分组，组内取第一个公开叶子作为入口。独立公开页（home/about）自成一项。
 */
const navItems = computed<NavItem[]>(() => {
  const items: NavItem[] = []
  const seen = new Set<string>()
  const publicKeySet = new Set(menuStore.publicKeys)

  const collectPublicLeaves = (records: RouteRecordRaw[], parentPath: string): RouteRecordRaw[] =>
    records.flatMap((r) => {
      if (r.meta?.hidden) return []
      const fullPath = joinPath(parentPath, r.path)
      const visibleChildren = (r.children ?? []).filter((c) => !c.meta?.hidden)
      if (visibleChildren.length > 0) return collectPublicLeaves(visibleChildren, fullPath)
      return r.meta?.requiresAuth === false || publicKeySet.has(fullPath) ? [r] : []
    })

  const topLevel = (routes.find((r) => r.name === 'Root')?.children ?? [])
    .filter((r) => !r.meta?.hidden)
    .sort((a, b) => ((a.meta?.order as number) ?? 999) - ((b.meta?.order as number) ?? 999))

  for (const section of topLevel) {
    const fullPath = joinPath('', section.path)
    const visibleChildren = (section.children ?? []).filter((c) => !c.meta?.hidden)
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

/** 前缀最长匹配高亮，保证 /ai/chat 等子路由命中所属导航 */
function isActive(to: string) {
  if (route.path === to) return true
  const hits = navItems.value.filter((n) => n.to !== '/' && route.path.startsWith(`${n.to}/`))
  if (!hits.length) return false
  const longest = hits.reduce((a, b) => (b.to.length > a.to.length ? b : a))
  return longest.to === to
}

// 游客顶栏只挂载于游客布局：每次挂载拉取最新后台公开配置，命中项进导航
onMounted(() => {
  menuStore.loadPublicConfig()
})

function go(to: string) {
  mobileNavShow.value = false
  router.push(to)
}
</script>

<template>
  <div class="public-header">
    <div class="ph-logo" @click="go('/home')">
      <div class="ph-logo-badge">
        <NIcon size="18" color="#fff">
          <component :is="iconMap.grid" />
        </NIcon>
      </div>
      <span class="ph-logo-text">Stellar</span>
    </div>

    <!-- 桌面端横排导航 -->
    <nav v-if="!isMobile" class="ph-nav" aria-label="主导航">
      <a
        v-for="item in navItems"
        :key="item.to"
        :href="item.to"
        class="ph-nav-item"
        :class="{ active: isActive(item.to) }"
        :aria-current="isActive(item.to) ? 'page' : undefined"
        @click.prevent="go(item.to)"
      >
        {{ item.label }}
      </a>
    </nav>

    <div class="ph-actions">
      <NButton text @click="themeStore.toggleDarkMode">
        <template #icon>
          <NIcon size="20">
            <component :is="themeStore.darkMode ? iconMap.sunny : iconMap.moon" />
          </NIcon>
        </template>
      </NButton>
      <NButton type="primary" size="small" @click="go('/login')">登录</NButton>

      <!-- 移动端汉堡导航：游客态导航可达性与登录态对等 -->
      <NButton v-if="isMobile" text aria-label="打开导航菜单" @click="mobileNavShow = true">
        <template #icon>
          <NIcon size="22"><component :is="iconMap.menu" /></NIcon>
        </template>
      </NButton>
    </div>

    <NDrawer v-model:show="mobileNavShow" placement="left" :width="240">
      <NDrawerContent title="导航" :native-scrollbar="false" closable>
        <nav class="ph-mobile-nav" aria-label="移动端主导航">
          <a
            v-for="item in navItems"
            :key="item.to"
            :href="item.to"
            class="ph-mobile-item"
            :class="{ active: isActive(item.to) }"
            @click.prevent="go(item.to)"
          >
            {{ item.label }}
          </a>
        </nav>
      </NDrawerContent>
    </NDrawer>
  </div>
</template>

<style scoped>
.public-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--sp-4);
  height: 56px;
  padding: 0 var(--sp-5);
  background: var(--c-fill);
  border-bottom: 1px solid var(--c-border);
  position: sticky;
  top: 0;
  z-index: 10;
}

.ph-logo {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  cursor: pointer;
  user-select: none;
}

/* Bento 品牌小块：渐变圆角徽章 */
.ph-logo-badge {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 30px;
  height: 30px;
  border-radius: var(--r-lg);
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  box-shadow: var(--sh-card);
}

.ph-logo-text {
  font-size: var(--fs-xl);
  font-weight: 700;
  letter-spacing: 0.5px;
}

.ph-nav {
  display: flex;
  gap: var(--sp-2);
}

.ph-nav-item {
  font-size: var(--fs-md);
  color: var(--c-text-2);
  cursor: pointer;
  padding: 5px 12px;
  border-radius: var(--r-md);
  transition: background 0.2s, color 0.2s;
}

.ph-nav-item:hover {
  color: var(--c-brand);
  background: var(--c-fill-2);
}

.ph-nav-item.active {
  color: var(--c-brand);
  background: var(--c-brand-bg);
  font-weight: 600;
}

.ph-actions {
  display: flex;
  align-items: center;
  gap: 10px;
}

.ph-mobile-nav {
  display: flex;
  flex-direction: column;
}

.ph-mobile-item {
  padding: 12px 8px;
  font-size: var(--fs-md);
  color: var(--c-text-1);
  border-radius: var(--r-sm);
  cursor: pointer;
  transition: background 0.15s;
}

.ph-mobile-item:hover {
  background: var(--c-fill-2);
}

.ph-mobile-item.active {
  color: var(--c-brand);
  background: var(--c-brand-bg);
  font-weight: 600;
}

@media (max-width: 768px) {
  .public-header {
    padding: 0 var(--sp-4);
  }
}
</style>
