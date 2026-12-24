<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getPublicProfile, getPublicProfileProjects } from '@/api/profile'
import type { Profile, ProfileProject } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { sanitizeHtml } from '@/utils/sanitize'
import { useProfileLinks, splitSkills } from '@/composables/useProfileLinks'
import ProfileLinkButtons from './ProfileLinkButtons.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import StateError from '@/components/StateError.vue'
import { buttonVariants } from '@/components/ui/button'
import Badge from '@/components/ui/badge/Badge.vue'
import Card from '@/components/ui/card/Card.vue'
import Empty from '@/components/ui/empty/Empty.vue'

const profile = ref<Profile | null>(null)
const projects = ref<ProfileProject[]>([])
const loading = ref(true)
const loadError = ref(false)

// 社交链接统一由 useProfileLinks 解析，Hero 与联系方式区共享，禁止两份解析
const linkItems = useProfileLinks(profile)

const skills = computed(() => splitSkills(profile.value?.skills))

// 富文本经白名单 sanitize 后再注入，防存储型 XSS
const safeAbout = computed(() => (profile.value?.about ? sanitizeHtml(profile.value.about) : ''))

async function load() {
  loading.value = true
  loadError.value = false
  try {
    const [p, list] = await Promise.all([getPublicProfile(), getPublicProfileProjects()])
    profile.value = p
    projects.value = list
  } catch {
    // 静默失败已废除：页面级展示错误占位并提供重试入口
    loadError.value = true
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <main class="mx-auto flex w-full max-w-5xl flex-col gap-10 pb-10">
    <div v-if="loading" class="about-loading">
      <SkeletonList :rows="3" height="120px" />
    </div>

    <StateError v-else-if="loadError" @retry="load" />

    <template v-else>
      <header class="grid gap-6 border-b border-border pb-9 md:grid-cols-[auto_minmax(0,1fr)] md:items-center">
        <div class="flex size-28 items-center justify-center overflow-hidden rounded-full bg-secondary text-3xl font-semibold text-secondary-foreground">
          <img
            v-if="profile?.avatar"
            :src="profile.avatar"
            :alt="`${profile?.nickname || 'Stellar'} 的头像`"
            class="size-full object-cover"
          />
          <span v-else>{{ (profile?.nickname || 'S').slice(0, 1) }}</span>
        </div>
        <div class="min-w-0">
          <p class="m-0 text-xs font-medium text-muted-foreground">关于我</p>
          <h1 class="m-0 mt-2 text-3xl font-semibold tracking-[-0.025em] text-foreground">{{ profile?.nickname || 'Stellar' }}</h1>
          <p v-if="profile?.title" class="mb-0 mt-2 text-base text-foreground">{{ profile.title }}</p>
          <p v-if="profile?.bio" class="mb-0 mt-3 max-w-2xl text-sm leading-7 text-muted-foreground">{{ profile.bio }}</p>
          <ProfileLinkButtons v-if="linkItems.length" class="mt-5" :links="linkItems" />
        </div>
      </header>

      <div v-if="safeAbout || skills.length || profile?.location || linkItems.length" class="grid gap-8 md:grid-cols-[minmax(0,1fr)_240px]">
        <section v-if="safeAbout" class="min-w-0">
          <h2 class="m-0 text-lg font-semibold text-foreground">关于我</h2>
          <div class="about-content mt-5 text-[15px] leading-8 text-foreground" v-html="safeAbout"></div>
        </section>
        <aside class="flex flex-col gap-7 md:pl-2">
          <section v-if="skills.length">
            <h2 class="m-0 text-sm font-semibold text-foreground">技能栈</h2>
            <div class="mt-3 flex flex-wrap gap-2">
              <Badge v-for="t in skills" :key="t" variant="secondary">{{ t }}</Badge>
            </div>
          </section>
          <section v-if="profile?.location || linkItems.length">
            <h2 class="m-0 text-sm font-semibold text-foreground">联系方式</h2>
            <p v-if="profile?.location" class="mb-0 mt-3 flex items-center gap-2 text-sm text-muted-foreground">
              <component :is="iconMap.location" class="size-4" aria-hidden="true" />
              所在地：{{ profile.location }}
            </p>
            <ProfileLinkButtons v-if="linkItems.length" class="mt-3" :links="linkItems" />
          </section>
        </aside>
      </div>

      <section v-if="projects.length">
        <h2 class="m-0 text-lg font-semibold text-foreground">项目展示</h2>
        <div class="mt-4 grid gap-4 md:grid-cols-2">
          <Card v-for="p in projects" :key="p.id" class="flex h-full flex-col p-5">
            <div class="flex flex-1 flex-col gap-3">
              <h3 class="m-0 text-base font-semibold text-foreground">{{ p.name }}</h3>
              <p v-if="p.description" class="m-0 line-clamp-3 text-sm leading-6 text-muted-foreground">{{ p.description }}</p>
            </div>
            <div v-if="p.siteUrl || p.sourceUrl" class="mt-5 flex flex-wrap gap-2">
              <a
                v-if="p.siteUrl"
                :class="buttonVariants({ size: 'sm' })"
                :href="p.siteUrl"
                target="_blank"
                rel="noopener noreferrer"
              >
                访问线上
              </a>
              <a
                v-if="p.sourceUrl"
                :class="buttonVariants({ variant: 'outline', size: 'sm' })"
                :href="p.sourceUrl"
                target="_blank"
                rel="noopener noreferrer"
              >
                查看源码
              </a>
            </div>
          </Card>
        </div>
      </section>

      <Empty
        v-if="!safeAbout && !skills.length && !projects.length && !linkItems.length && !profile?.location"
        title="资料暂未完善"
        description="登录后可在「个人主页」中维护对外展示的资料"
      />
    </template>
  </main>
</template>

<style scoped>
.about-loading {
  padding: var(--sp-4) 0;
}
.about-content {
  line-height: var(--lh-normal);
}

.about-content :deep(p) {
  margin: 0 0 var(--sp-3);
}

.about-content :deep(h3) {
  margin: var(--sp-4) 0 var(--sp-2);
}

</style>
