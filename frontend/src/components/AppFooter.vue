<script setup lang="ts">
// 全站统一页脚：版权 + 社交链接 + 技术栈徽章。游客态布局挂载，禁止页面内再写 footer。
import { computed, ref, onMounted } from 'vue'
import { getPublicProfile } from '@/api/profile'
import { useProfileLinks } from '@/composables/useProfileLinks'

const profile = ref<{ links?: string | null; nickname?: string | null } | null>(null)

const linkItems = useProfileLinks(profile)

const techStack = ['Vue 3', 'Vite', 'UnoCSS', 'Naive UI', 'Spring Boot 3', 'PostgreSQL', 'Redis', 'Sa-Token']

const year = computed(() => new Date().getFullYear())

onMounted(async () => {
  try {
    profile.value = await getPublicProfile()
  } catch {
    // 页脚为装饰区，profile 拉取失败静默降级为仅版权行
  }
})
</script>

<template>
  <footer class="app-footer">
    <div class="footer-line">
      <span class="footer-copyright">© {{ year }} {{ profile?.nickname || 'Stellar' }}</span>
      <span v-if="linkItems.length" class="footer-links">
        <a
          v-for="l in linkItems"
          :key="l.key"
          :href="l.href"
          target="_blank"
          rel="noopener"
          class="footer-link"
        >
          {{ l.label }}
        </a>
      </span>
    </div>
    <div class="footer-stack">
      <span v-for="t in techStack" :key="t" class="footer-chip">{{ t }}</span>
    </div>
  </footer>
</template>

<style scoped>
.app-footer {
  display: flex;
  flex-direction: column;
  gap: var(--sp-3);
  padding: var(--sp-5) 0 var(--sp-4);
  margin-top: auto;
  border-top: 1px solid var(--c-border);
}

.footer-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: var(--sp-3);
}

.footer-copyright {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
}

.footer-links {
  display: flex;
  gap: var(--sp-4);
}

.footer-link {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  transition: color 0.2s;
}

.footer-link:hover {
  color: var(--c-info);
}

.footer-stack {
  display: flex;
  flex-wrap: wrap;
  gap: var(--sp-2);
}

.footer-chip {
  font-size: var(--fs-xs);
  padding: 3px 10px;
  border-radius: 999px;
  background: var(--c-fill-2);
  color: var(--c-text-3);
}

@media (max-width: 768px) {
  .footer-line {
    flex-direction: column;
    align-items: flex-start;
  }
}
</style>
