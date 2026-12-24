<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getPublicProfile } from '@/api/profile'
import { useProfileLinks } from '@/composables/useProfileLinks'

const profile = ref<{ links?: string | null; nickname?: string | null } | null>(null)
const linkItems = useProfileLinks(profile)
const year = computed(() => new Date().getFullYear())

onMounted(async () => {
  try {
    profile.value = await getPublicProfile()
  } catch {
    // 页脚为装饰区，profile 拉取失败静默降级为仅版权行。
  }
})
</script>

<template>
  <footer class="mt-auto flex flex-col gap-3 border-t border-solid border-border pt-5 text-xs text-muted-foreground sm:flex-row sm:items-center sm:justify-between">
    <span>© {{ year }} {{ profile?.nickname || 'Stellar' }}</span>
    <nav v-if="linkItems.length" class="flex flex-wrap gap-4" aria-label="社交链接">
      <a
        v-for="link in linkItems"
        :key="link.key"
        :href="link.href"
        target="_blank"
        rel="noopener"
        class="ui-focus rounded-sm no-underline transition-colors duration-ui hover:text-foreground"
      >
        {{ link.label }}
      </a>
    </nav>
  </footer>
</template>
