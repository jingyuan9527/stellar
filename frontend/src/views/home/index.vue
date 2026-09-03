<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { NButton, NTag, NIcon } from 'naive-ui'
import { useAuthStore } from '@/store/auth'
import { useMenuStore } from '@/store/menu'
import { getPublicProfile } from '@/api/profile'
import type { Profile } from '@/types/api'
import { getRouteToolLeaves } from '@/composables/useRouteTools'
import { iconMap } from '@/utils/icons'
import HeroSection from '@/components/HeroSection.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'

const router = useRouter()
const authStore = useAuthStore()
const menuStore = useMenuStore()
const profile = ref<Profile | null>(null)

interface ToolItem {
  key: string
  title: string
  icon?: string
  description?: string
  /** 游客可访问（无需登录）：天然公开或命中后台游客配置 publicKeys */
  public: boolean
}

/** 工具卡分组：自共享叶子里提取带 description 的公开工具，按一级菜单分组 */
const toolGroups = computed(() => {
  const keys = new Set(menuStore.publicKeys)
  const groups = new Map<string, ToolItem[]>()
  for (const t of getRouteToolLeaves()) {
    // 登录用户：列出全部可访问工具（管理员工具仅本人可见）；
    // 游客：仅天然公开或后台配置开放的项。
    const open = authStore.isLogin
      ? !t.admin || authStore.isAdmin
      : t.natural || keys.has(t.key)
    if (!open || !t.description) continue
    const g = t.topName || '工具'
    const arr = groups.get(g) ?? []
    arr.push({
      key: t.key,
      title: t.title,
      icon: t.icon,
      description: t.description,
      public: open,
    })
    groups.set(g, arr)
  }
  return [...groups].map(([category, items]) => ({ category, items }))
})

const skills = computed(() =>
  profile.value?.skills
    ? profile.value.skills.split(',').map((s) => s.trim()).filter(Boolean)
    : [],
)

/** 游客点击后台配置开放的页面：公开项（含配置开放）直接进入 */
function openTool(tool: ToolItem) {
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
              :class="{
                'tool-card-lg': ci === 0 && group.items.length > 1,
                'tool-card-grad': ci === 1 && group.items.length > 1,
              }"
              :style="{ animationDelay: `${(gi * 3 + ci) * 60}ms` }"
              @click="openTool(c)"
            >
              <span v-if="!authStore.isLogin && !c.public" class="tool-card-badge">需登录</span>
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
  display: flex;
  align-items: baseline;
  gap: var(--sp-3);
}

/* 品牌方块标记（bento 同源），非色条 */
.group-title::before {
  content: '';
  flex-shrink: 0;
  align-self: center;
  width: 12px;
  height: 12px;
  border-radius: var(--r-sm);
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  box-shadow: var(--sh-card);
}

/* Bento 网格：桌面 4 列，卡片大小不一，一致间隙 */
.cards-grid {
  display: grid;
  grid-template-columns: repeat(1, minmax(0, 1fr));
  gap: var(--sp-4);
}

@media (min-width: 768px) {
  .cards-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: var(--sp-5);
  }
}

@media (min-width: 1025px) {
  .cards-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
    gap: var(--sp-5);
  }
}

.tool-card {
  position: relative;
  display: flex;
  align-items: center;
  gap: 14px;
  padding: var(--sp-5);
  border-radius: var(--r-xl);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  box-shadow: var(--sh-card);
  cursor: pointer;
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
  animation: list-in 0.5s ease both;
}

/* Bento 特卡：每组合里第一个卡片跨 2 列放大为主卡 */
.tool-card-lg {
  grid-column: span 1;
}

@media (min-width: 768px) {
  .tool-card-lg {
    grid-column: span 2;
  }
}

/* 渐变强调卡：组内第二个用品牌渐变；暗色自动提亮 */
.tool-card-grad {
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  border-color: transparent;
  color: #fff;
}

.tool-card-grad .tool-card-title,
.tool-card-grad .tool-card-desc {
  color: rgba(255, 255, 255, 0.92);
}

.tool-card-grad .tool-card-desc {
  color: rgba(255, 255, 255, 0.72);
}

.tool-card-grad .tool-card-icon {
  background: rgba(255, 255, 255, 0.2);
  color: #fff;
}

.tool-card-grad .tool-card-arrow {
  color: rgba(255, 255, 255, 0.8);
}

.tool-card:hover {
  transform: translateY(-4px) scale(1.01);
  box-shadow: var(--sh-hover);
  border-color: var(--c-brand);
}

.tool-card-grad:hover {
  border-color: transparent;
}

/* 后台配置开放的工具在游客视角标注登录门槛 */
.tool-card-badge {
  position: absolute;
  top: 10px;
  right: 10px;
  font-size: var(--fs-xs);
  line-height: 1;
  padding: 4px 8px;
  border-radius: var(--r-md);
  background: var(--c-warning-bg);
  color: var(--c-warning);
}

.tool-card-grad .tool-card-badge {
  background: rgba(255, 255, 255, 0.22);
  color: #fff;
}

.tool-card-icon {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 42px;
  height: 42px;
  border-radius: var(--r-lg);
  background: var(--c-fill-2);
  color: var(--c-brand);
  flex-shrink: 0;
  transition: transform 0.2s ease-out, color 0.2s ease-out, background 0.2s ease-out;
}

/* 图标 group-hover 独立响应 */
.tool-card:hover .tool-card-icon {
  transform: scale(1.1);
  background: var(--c-brand-bg);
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
