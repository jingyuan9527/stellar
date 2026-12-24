<script setup lang="ts">
import { buttonVariants } from '@/components/ui/button'
import type { ProfileLink } from '@/composables/useProfileLinks'

withDefaults(defineProps<{ links: ProfileLink[]; size?: 'tiny' | 'small' | 'medium' }>(), {
  size: 'small',
})

const linkClass = (size: 'tiny' | 'small' | 'medium') => buttonVariants({
  variant: 'outline',
  size: size === 'medium' ? 'default' : 'sm',
})
</script>

<template>
  <div class="flex flex-wrap gap-2">
    <a
      v-for="link in links"
      :key="link.key"
      :class="linkClass(size)"
      :href="link.href"
      :target="link.key === 'email' ? undefined : '_blank'"
      :rel="link.key === 'email' ? undefined : 'noopener noreferrer'"
    >
      {{ link.label }}
    </a>
  </div>
</template>
