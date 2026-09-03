<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { NCard, NButton, NImage, NSpace, NTag, NGrid, NGridItem, NIcon } from 'naive-ui'
import { getPublicProfile, getPublicProfileProjects } from '@/api/profile'
import type { Profile, ProfileProject } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { sanitizeHtml } from '@/utils/sanitize'
import { useProfileLinks } from '@/composables/useProfileLinks'
import HeroSection from '@/components/HeroSection.vue'
import PageHeader from '@/components/PageHeader.vue'
import SkeletonList from '@/components/SkeletonList.vue'
import StateError from '@/components/StateError.vue'

const profile = ref<Profile | null>(null)
const projects = ref<ProfileProject[]>([])
const loading = ref(true)
const loadError = ref(false)

// 社交链接统一由 useProfileLinks 解析，Hero 与联系方式区共享，禁止两份解析
const linkItems = useProfileLinks(profile)

const skills = computed(() =>
  profile.value?.skills
    ? profile.value.skills.split(',').map((s) => s.trim()).filter(Boolean)
    : [],
)

// 富文本经白名单 sanitize 后再注入，防存储型 XSS
const safeAbout = computed(() => (profile.value?.about ? sanitizeHtml(profile.value.about) : ''))

// 项目卡片主题色：brand/info 两色交替（跟随主题色），用于卡片左侧色条 + hover 边框
function projectAccent(idx: number): string {
  return idx % 2 === 0 ? 'var(--c-brand)' : 'var(--c-info)'
}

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
  <div class="about-page">
    <!-- 加载态 -->
    <div v-if="loading" class="about-loading">
      <SkeletonList :rows="3" height="120px" />
    </div>

    <!-- 错误态 -->
    <StateError v-else-if="loadError" @retry="load" />

    <template v-else>
      <!-- Hero：光斑复用 HeroSection，主体为头像横排布局 -->
      <NCard class="hero-card" :bordered="false">
        <HeroSection size="inner" :title="profile?.nickname || 'Stellar'">
          <template #body>
            <div class="hero">
              <div class="hero-avatar">
                <NImage
                  v-if="profile?.avatar"
                  :src="profile.avatar"
                  width="120"
                  height="120"
                  object-fit="cover"
                  round
                  preview-disabled
                />
                <div v-else class="avatar-placeholder">{{ (profile?.nickname || 'S').slice(0, 1) }}</div>
              </div>
              <div class="hero-text">
                <p v-if="profile?.title" class="hero-title">{{ profile.title }}</p>
                <p v-if="profile?.bio" class="hero-bio">{{ profile.bio }}</p>
                <NSpace v-if="linkItems.length" :size="8" class="hero-links">
                  <NButton
                    v-for="l in linkItems"
                    :key="l.key"
                    size="small"
                    secondary
                    tag="a"
                    :href="l.href"
                    :target="l.key === 'email' ? undefined : '_blank'"
                  >{{ l.label }}</NButton>
                </NSpace>
              </div>
            </div>
          </template>
        </HeroSection>
      </NCard>

      <!-- 信息区：Bento 2 列网格（关于 span-2 + 技能 span-1 + 联系 span-1） -->
      <NGrid v-if="safeAbout || skills.length || profile?.location || linkItems.length" :x-gap="16" :y-gap="16" :cols="4" responsive="screen" item-responsive class="about-grid">
        <NGridItem v-if="safeAbout" span="4 m:2 l:2">
          <NCard :bordered="false" class="about-text-card">
            <PageHeader title="关于我" />
            <div class="about-content" v-html="safeAbout"></div>
          </NCard>
        </NGridItem>
        <NGridItem v-if="skills.length" span="4 m:2 l:1">
          <NCard :bordered="false" class="about-text-card skills-card">
            <PageHeader title="技能栈" />
            <NSpace :size="8">
              <NTag v-for="t in skills" :key="t" size="medium" :bordered="false">{{ t }}</NTag>
            </NSpace>
          </NCard>
        </NGridItem>
        <NGridItem v-if="profile?.location || linkItems.length" span="4 m:4 l:1">
          <NCard :bordered="false" class="about-text-card contact-card">
            <PageHeader title="联系方式" />
            <div class="contact">
              <p v-if="profile?.location" class="contact-item">
                <NIcon size="15" class="contact-ico"><component :is="iconMap.location" /></NIcon>
                所在地：{{ profile.location }}
              </p>
              <NSpace v-if="linkItems.length" :size="8">
                <NButton
                  v-for="l in linkItems"
                  :key="l.key"
                  size="small"
                  secondary
                  tag="a"
                  :href="l.href"
                  :target="l.key === 'email' ? undefined : '_blank'"
                >{{ l.label }}</NButton>
              </NSpace>
            </div>
          </NCard>
        </NGridItem>
      </NGrid>

      <!-- 项目展示 -->
      <section v-if="projects.length" class="section">
        <PageHeader title="项目展示" />
        <NGrid :x-gap="16" :y-gap="16" :cols="2" responsive="screen" item-responsive>
          <NGridItem v-for="(p, idx) in projects" :key="p.id" span="2 m:1">
            <NCard :bordered="false" class="project-card" :style="{ '--project-accent': projectAccent(idx), animationDelay: idx * 40 + 'ms' }">
              <div class="project-body">
                <div class="project-head">
                  <h3 class="project-name">{{ p.name }}</h3>
                  <p v-if="p.description" class="project-desc">{{ p.description }}</p>
                </div>
                <NSpace v-if="p.siteUrl || p.sourceUrl" :size="8" class="project-actions">
                  <NButton v-if="p.siteUrl" size="small" type="primary" tag="a" :href="p.siteUrl" target="_blank">访问线上</NButton>
                  <NButton v-if="p.sourceUrl" size="small" secondary tag="a" :href="p.sourceUrl" target="_blank">查看源码</NButton>
                </NSpace>
              </div>
            </NCard>
          </NGridItem>
        </NGrid>
      </section>

      <!-- 全空兜底 -->
      <BrandEmpty
        v-if="!safeAbout && !skills.length && !projects.length && !linkItems.length && !profile?.location"
        title="资料暂未完善"
        description="登录后可在「个人主页」中维护对外展示的资料"
      />
    </template>
  </div>
</template>

<style scoped>
.about-page {
  display: flex;
  flex-direction: column;
  gap: var(--sp-5);
  width: 100%;
  max-width: 1200px;
  margin: 0 auto;
}

.about-loading {
  padding: var(--sp-4) 0;
}

.hero-card {
  --n-color: transparent;
  overflow: hidden;
  border: 1px solid var(--c-border);
  background: linear-gradient(
    135deg,
    color-mix(in srgb, var(--c-brand) 10%, var(--c-fill)),
    color-mix(in srgb, var(--c-info) 10%, var(--c-fill))
  );
}

.hero {
  display: flex;
  align-items: center;
  gap: var(--sp-5);
}

.hero-avatar {
  flex-shrink: 0;
}

.avatar-placeholder {
  width: 120px;
  height: 120px;
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: var(--fs-5xl);
  font-weight: 800;
  background: var(--c-fill-2);
}

.hero-text {
  min-width: 0;
}

.hero-title {
  font-size: var(--fs-xl);
  color: var(--c-text-2);
  margin: 0 0 var(--sp-2);
}

.hero-bio {
  font-size: var(--fs-md);
  color: var(--c-text-3);
  margin: 0 0 var(--sp-3);
}

.section {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
}

.about-grid {
  width: 100%;
}

.about-text-card {
  height: 100%;
  border-radius: var(--r-xl);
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

/* Bento 渐变主卡：联系方式突出 */
.about-text-card.contact-card {
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
}

.about-text-card.contact-card :deep(.page-header),
.about-text-card.contact-card :deep(.page-header .page-title) {
  color: rgba(255, 255, 255, 0.9);
}

.about-text-card.contact-card :deep(.page-header::before) {
  background: rgba(255, 255, 255, 0.6);
}

.about-text-card.contact-card .contact-item {
  color: rgba(255, 255, 255, 0.85);
}

.about-text-card.contact-card .contact-ico {
  color: rgba(255, 255, 255, 0.65);
}

.contact-item {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 0 0 var(--sp-3);
  font-size: var(--fs-md);
}

.contact-ico {
  display: flex;
  align-items: center;
  color: var(--c-text-3);
}

.project-card {
  height: 100%;
  overflow: hidden;
  border-radius: var(--r-xl);
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
  animation: list-in 0.3s ease both;
}

.project-card:hover {
  transform: translateY(-4px) scale(1.01);
  box-shadow: var(--sh-hover);
  border-color: var(--project-accent, var(--c-brand));
}

.project-card :deep(.n-card__content) {
  padding: 18px 20px;
}

.project-body {
  display: flex;
  flex-direction: column;
  flex: 1;
  gap: var(--sp-3);
  min-height: 120px;
}

.project-head {
  flex: 1;
}

.project-name {
  font-size: var(--fs-2xl);
  font-weight: 700;
  margin: 0 0 6px;
  line-height: var(--lh-snug);
}

.project-desc {
  margin: 0;
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  line-height: var(--lh-snug);
  display: -webkit-box;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.project-actions {
  flex-shrink: 0;
}

@media (prefers-reduced-motion: reduce) {
  .project-card {
    transition: none;
  }
  .project-card:hover {
    transform: none;
  }
}

@media (max-width: 768px) {
  .hero {
    flex-direction: column;
    text-align: center;
  }
  .hero-links {
    justify-content: center;
  }
}
</style>
