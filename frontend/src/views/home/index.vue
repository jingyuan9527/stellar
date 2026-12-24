<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { useAuthStore } from '@/store/auth'
import { useMenuStore } from '@/store/menu'
import { getPublicProfile } from '@/api/profile'
import type { Profile } from '@/types/api'
import { getRouteToolLeaves } from '@/composables/useRouteTools'
import { splitSkills } from '@/composables/useProfileLinks'
import { iconMap } from '@/utils/icons'
import Button from '@/components/ui/button/Button.vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Card from '@/components/ui/card/Card.vue'
import Empty from '@/components/ui/empty/Empty.vue'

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

const skills = computed(() => splitSkills(profile.value?.skills))
const toolCount = computed(() =>
  toolGroups.value.reduce((count, group) => count + group.items.length, 0),
)

function scrollToTools() {
  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches
  document.getElementById('tools')?.scrollIntoView({ behavior: reducedMotion ? 'auto' : 'smooth' })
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
  <main class="mx-auto flex w-full max-w-6xl min-w-0 flex-col gap-10 pb-10">
    <header class="pt-5 sm:pt-8">
      <div class="flex flex-col gap-7 lg:flex-row lg:items-end lg:justify-between lg:gap-16">
        <div>
          <p class="m-0 text-xs font-medium text-muted-foreground">个人实验场</p>
          <h1 class="m-0 mt-3 text-4xl font-semibold leading-[1.08] tracking-[-0.035em] text-foreground sm:text-5xl">
            {{ profile?.nickname || 'Stellar' }}
          </h1>
          <p class="mb-0 mt-4 max-w-2xl text-base leading-7 text-muted-foreground">
            {{ profile?.bio || '把灵感、实验与工具沉淀下来，随时取用。' }}
          </p>
        </div>

        <div class="flex flex-wrap items-center gap-3 lg:justify-end">
          <ul v-if="skills.length" class="m-0 flex list-none flex-wrap gap-2 p-0" aria-label="技能">
            <li v-for="skill in skills" :key="skill">
              <Badge variant="secondary">{{ skill }}</Badge>
            </li>
          </ul>
          <Button size="lg" @click="scrollToTools">
            开始使用
            <span aria-hidden="true" class="inline-flex"><component :is="iconMap.arrow" /></span>
          </Button>
          <Button variant="ghost" size="lg" @click="router.push('/about')">了解我</Button>
        </div>
      </div>
    </header>

    <section id="tools" class="flex min-w-0 flex-col gap-6" aria-labelledby="tools-title">
      <div class="flex items-end justify-between gap-4">
        <h2 id="tools-title" class="m-0 text-2xl font-semibold text-foreground">工具目录</h2>
        <p v-if="toolCount" class="m-0 text-sm leading-6 text-muted-foreground">
          {{ toolCount }} 个入口，按类别排列。
        </p>
      </div>

      <div v-if="toolGroups.length" class="flex flex-col gap-8">
        <section v-for="group in toolGroups" :key="group.category">
          <div class="mb-3 flex items-baseline gap-2">
            <h3 class="m-0 text-base font-semibold text-foreground">{{ group.category }}</h3>
            <span class="text-xs text-muted-foreground">{{ group.items.length }}</span>
          </div>

          <ul class="m-0 grid list-none gap-3 p-0 sm:grid-cols-2 xl:grid-cols-3">
            <li v-for="tool in group.items" :key="tool.key" class="min-w-0">
              <RouterLink
                :to="tool.key"
                class="ui-focus group flex h-full min-h-28 min-w-0 flex-col gap-3 rounded-lg border border-solid border-border bg-card p-4 outline-none transition-colors duration-ui hover:border-primary/35 hover:bg-card"
              >
                <span class="flex items-start justify-between gap-3">
                  <span
                    class="flex size-8 flex-shrink-0 items-center justify-center rounded-md bg-secondary text-primary"
                    aria-hidden="true"
                  >
                    <component :is="iconMap[tool.icon || 'grid']" />
                  </span>
                  <span class="text-muted-foreground transition-transform duration-ui group-hover:translate-x-0.5" aria-hidden="true">
                    <component :is="iconMap.arrow" />
                  </span>
                </span>
                <span class="min-w-0">
                  <span class="block text-sm font-semibold text-foreground">{{ tool.title }}</span>
                  <span class="mt-1 block line-clamp-2 text-xs leading-5 text-muted-foreground">{{ tool.description }}</span>
                </span>
              </RouterLink>
            </li>
          </ul>
        </section>
      </div>

      <Empty
        v-else
        title="暂未开放工具"
        description="登录后可在「游客访问配置」中开放工具给访客"
      />
    </section>
  </main>
</template>
