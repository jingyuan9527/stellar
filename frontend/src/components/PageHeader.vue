<script setup lang="ts">
// 全站统一区块标题：品牌 pill 标签式（bento 风格，替代左侧色条）。about 等多区块页复用，替代散落的 h2.section-title。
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
  display: flex;
  align-items: baseline;
  gap: var(--sp-3);
}

/* 标题前品牌方块标记（bento 图标 logo 同源），非色条 */
.page-header::before {
  content: '';
  flex-shrink: 0;
  align-self: center;
  width: 12px;
  height: 12px;
  border-radius: var(--r-sm);
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  box-shadow: var(--sh-card);
}
</style>
