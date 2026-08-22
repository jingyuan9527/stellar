<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { NButton, NTag, NIcon, useMessage } from 'naive-ui'
import { useAuthStore } from '@/store/auth'
import { useMenuStore } from '@/store/menu'
import { routes } from '@/router'
import type { RouteRecordRaw } from 'vue-router'
import { getPublicProfile } from '@/api/profile'
import type { Profile } from '@/types/api'
import { iconMap } from '@/utils/icons'
import HeroSection from '@/components/HeroSection.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'

const router = useRouter()
const message = useMessage()
const authStore = useAuthStore()
const menuStore = useMenuStore()
const profile = ref<Profile | null>(null)

function joinPath(parent: string, child: string) {
  if (child.startsWith('/')) return child
  const base = parent.endsWith('/') ? parent.slice(0, -1) : parent
  return `${base}/${child}`
}

interface ToolItem {
  key: string
  title: string
  icon?: string
  description?: string
  /** 天然公开（meta.requiresAuth===false）；false 表示仅由后台游客配置开放，游客点击需先登录 */
  natural: boolean
}

/** 工具卡分组：从路由提取带 description 的公开叶子，按一级类目分组 */
const toolGroups = computed(() => {
  const keys = new Set(menuStore.publicKeys)
  const groups: Record<string, ToolItem[]> = {}
  const walk = (records: RouteRecordRaw[], parentPath: string, category: string | undefined, isTopLevel: boolean) => {
    for (const r of records) {
      if (r.meta?.hidden) continue
      const fullPath = joinPath(parentPath, r.path)
      const visibleChildren = r.children?.filter((c) => !c.meta?.hidden) ?? []
      const cat = isTopLevel ? r.meta?.title : category
      if (visibleChildren.length > 0) {
        walk(r.children!, fullPath, cat, false)
      } else if (r.meta?.description) {
        const natural = r.meta?.requiresAuth === false
        if (natural || keys.has(fullPath)) {
          const g = cat || '工具'
          ;(groups[g] ??= []).push({
            key: fullPath,
            title: r.meta.title as string,
            icon: r.meta.icon as string,
            description: r.meta.description as string,
            natural,
          })
        }
      }
    }
  }
  const root = routes.find((r) => r.name === 'Root')
  if (root?.children) walk(root.children, '', undefined, true)
  return Object.entries(groups).map(([category, items]) => ({ category, items }))
})

const skills = computed(() =>
  profile.value?.skills
    ? profile.value.skills.split(',').map((s) => s.trim()).filter(Boolean)
    : [],
)

/** 游客点击后台配置开放的页面：提示后引导登录 */
function openTool(tool: ToolItem) {
  if (!authStore.isLogin && !tool.natural) {
    message.warning('该工具需登录后使用，请先登录')
    router.push(`/login?redirect=${encodeURIComponent(tool.key)}`)
    return
  }
  router.push(tool.key)
}

function scrollToTools() {
  document.getElementById('tools')?.scrollIntoView({ behavior: 'smooth' })
}

onMounted(async () => {
  if (!authStore.isLogin) {
    await menuStore.loadPublicConfig()
  }
  try {
    profile.value = await getPublicProfile()
  } catch {
    // 游客访问公开 profile，不应失败；失败则用默认文案
  }
})
</script>

<template>
  <div class="home-page">
    <!-- Hero：主 CTA 引导进入工具区，次按钮了解我 -->
    <HeroSection
      :eyebrow="'个人知识沉淀池'"
      :title="profile?.nickname || 'Stellar'"
      :subtitle="profile?.bio || '把灵感、实验与工具沉淀下来，随时取用。'"
    >
      <div v-if="skills.length" class="hero-skills">
        <NTag v-for="t in skills" :key="t" size="small" round :bordered="false">{{ t }}</NTag>
      </div>
      <div class="hero-actions">
        <NButton size="large" round type="primary" @click="scrollToTools">
          开始使用
          <template #icon>
            <NIcon><component :is="iconMap.arrow" /></NIcon>
          </template>
        </NButton>
        <NButton size="large" round secondary @click="router.push('/about')">了解我</NButton>
      </div>
    </HeroSection>

    <!-- 工具区 -->
    <section id="tools" class="tools">
      <template v-if="toolGroups.length">
        <div v-for="(group, gi) in toolGroups" :key="group.category" class="tool-group">
          <h2 class="group-title">{{ group.category }}</h2>
          <div class="cards-grid">
            <div
              v-for="(c, ci) in group.items"
              :key="c.key"
              class="tool-card"
              :style="{ animationDelay: `${(gi * 3 + ci) * 60}ms` }"
              @click="openTool(c)"
            >
              <span v-if="!authStore.isLogin && !c.natural" class="tool-card-badge">需登录</span>
              <div class="tool-card-icon">
                <NIcon size="22">
                  <component :is="iconMap[c.icon || 'grid']" />
                </NIcon>
              </div>
              <div class="tool-card-body">
                <div class="tool-card-title">{{ c.title }}</div>
                <div class="tool-card-desc">{{ c.description }}</div>
              </div>
              <NIcon size="18" class="tool-card-arrow">
                <component :is="iconMap.arrow" />
              </NIcon>
            </div>
          </div>
        </div>
      </template>
      <BrandEmpty
        v-else
        title="暂未开放工具"
        description="登录后可在「游客访问配置」中开放工具给访客"
      />
    </section>
  </div>
</template>

<style scoped>
.home-page {
  width: 100%;
  max-width: 1200px;
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  gap: 48px;
}

.hero-skills {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: var(--sp-2);
  margin-bottom: 28px;
}

.hero-actions {
  display: flex;
  gap: var(--sp-3);
  flex-wrap: wrap;
  justify-content: center;
}

/* ===== 工具区 ===== */
.tools {
  display: flex;
  flex-direction: column;
  gap: 36px;
}

.tool-group {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.group-title {
  margin: 0;
  font-size: var(--fs-3xl);
  font-weight: 700;
  padding-left: var(--sp-3);
  border-left: 4px solid var(--c-brand);
}

.cards-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 14px;
}

.tool-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: var(--sp-5);
  border-radius: var(--r-md);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  cursor: pointer;
  transition: transform 0.2s ease, box-shadow 0.2s ease, border-color 0.2s ease;
  animation: list-in 0.5s ease both;
}

.tool-card:hover {
  transform: translateY(-3px);
  box-shadow: var(--sh-card);
  border-color: var(--c-brand);
}

/* 后台配置开放的工具在游客视角标注登录门槛 */
.tool-card-badge {
  position: absolute;
  top: 8px;
  right: 8px;
  font-size: var(--fs-xs);
  line-height: 1;
  padding: 4px 8px;
  border-radius: var(--r-xs);
  background: var(--c-warning-bg);
  color: var(--c-warning);
}

.tool-card-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: var(--r-sm);
  background: var(--c-fill-2);
  color: var(--c-brand);
  flex-shrink: 0;
}

.tool-card-body {
  flex: 1;
  min-width: 0;
}

.tool-card-title {
  font-size: var(--fs-lg);
  font-weight: 600;
  margin-bottom: 2px;
}

/* 描述两行截断，保留信息量不削字 */
.tool-card-desc {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  line-height: var(--lh-snug);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.tool-card-arrow {
  color: var(--c-text-3);
  flex-shrink: 0;
  transition: transform 0.2s ease;
}

.tool-card:hover .tool-card-arrow {
  transform: translateX(3px);
  color: var(--c-brand);
}

@media (max-width: 768px) {
  .home-page {
    gap: 32px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .tool-card {
    animation: none;
    transition: none;
  }
  .tool-card,
  .tool-card-arrow {
    transition: none;
  }
}
</style>
