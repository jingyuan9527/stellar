<script setup lang="ts">
// about 页 Hero 与联系方式卡共用的社交链接按钮组（避免两份相同 v-for）
import { NSpace, NButton } from 'naive-ui'
import type { ProfileLink } from '@/composables/useProfileLinks'

withDefaults(defineProps<{ links: ProfileLink[]; size?: 'tiny' | 'small' | 'medium' }>(), {
  size: 'small',
})
</script>

<template>
  <NSpace :size="8">
    <NButton
      v-for="l in links"
      :key="l.key"
      :size="size"
      secondary
      tag="a"
      :href="l.href"
      :target="l.key === 'email' ? undefined : '_blank'"
    >{{ l.label }}</NButton>
  </NSpace>
</template>
