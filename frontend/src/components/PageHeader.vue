<script setup lang="ts">
// 全站统一区块标题：左侧品牌色条 + 标题。about 等多区块页复用，替代散落的 h2.section-title。
defineProps<{ title: string }>()
</script>

<template>
  <h2 class="page-header">{{ title }}</h2>
</template>

<style scoped>
.page-header {
  margin: 0;
  font-size: var(--fs-3xl);
  font-weight: 700;
  color: var(--c-text-1);
  padding-left: var(--sp-3);
  border-left: 4px solid var(--c-brand);
}
</style>
