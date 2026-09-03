<script setup lang="ts">
// 全站统一 Hero：双光斑 + eyebrow/标题/副标题 + 默认插槽（技能标签、CTA 等）。
// home/about 共用；光斑样式单点维护，禁止页面再拷贝 .hero-glow。
withDefaults(defineProps<{
  eyebrow?: string
  title: string
  subtitle?: string
  /** full = 落地页大 Hero（自带渐变底），inner = 嵌入卡片内的紧凑版 */
  size?: 'full' | 'inner'
}>(), {
  size: 'full',
})
</script>

<template>
  <section class="hero" :class="size === 'full' ? 'hero-full' : 'hero-inner-card'">
    <div class="hero-glow hero-glow-a" />
    <div class="hero-glow hero-glow-b" />
    <div class="hero-body">
      <!-- #body 自定义整体布局（如关于页头像横排）；默认渲染 eyebrow/标题/副标题 -->
      <slot name="body">
        <p v-if="eyebrow" class="hero-eyebrow">{{ eyebrow }}</p>
        <h1 class="hero-title">{{ title }}</h1>
        <p v-if="subtitle" class="hero-subtitle">{{ subtitle }}</p>
        <slot />
      </slot>
    </div>
  </section>
</template>

<style scoped>
.hero {
  position: relative;
  overflow: hidden;
  border-radius: var(--r-2xl);
}

/* Bento Hero：渐变强调卡，文字白，光斑保留做景深 */
.hero-full {
  padding: 72px 32px 64px;
  background: linear-gradient(135deg, var(--c-grad-a), var(--c-grad-b));
  box-shadow: var(--sh-card);
  color: #fff;
}

.hero-inner-card {
  padding: var(--sp-6) var(--sp-5);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
}

.hero-glow {
  position: absolute;
  border-radius: 50%;
  pointer-events: none;
  filter: blur(48px);
  opacity: 0.5;
}

/* 渐变底上用白光斑，避免有色光斑糊掉对比 */
.hero-full .hero-glow-a {
  width: 360px;
  height: 360px;
  top: -140px;
  right: -100px;
  background: radial-gradient(circle, rgba(255, 255, 255, 0.18), transparent 70%);
}

.hero-full .hero-glow-b {
  width: 300px;
  height: 300px;
  bottom: -120px;
  left: -80px;
  background: radial-gradient(circle, rgba(255, 255, 255, 0.12), transparent 70%);
}

.hero-inner-card .hero-glow-a {
  width: 360px;
  height: 360px;
  top: -140px;
  right: -100px;
  background: radial-gradient(circle, color-mix(in srgb, var(--c-brand) 30%, transparent), transparent 70%);
}

.hero-inner-card .hero-glow-b {
  width: 300px;
  height: 300px;
  bottom: -120px;
  left: -80px;
  background: radial-gradient(circle, color-mix(in srgb, var(--c-info) 30%, transparent), transparent 70%);
}

.hero-body {
  position: relative;
  z-index: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
}

/* 渐变底上文字主/次色统一提白，保对比 */
.hero-full .hero-eyebrow {
  color: rgba(255, 255, 255, 0.85);
}

.hero-full .hero-subtitle {
  color: rgba(255, 255, 255, 0.75);
}

.hero-eyebrow {
  margin: 0 0 var(--sp-3);
  font-size: var(--fs-sm);
  font-weight: 600;
  letter-spacing: 2px;
  text-transform: uppercase;
  color: var(--c-brand);
  animation: fadeUp 0.6s ease both;
}

.hero-title {
  margin: 0 0 var(--sp-4);
  font-size: clamp(var(--fs-4xl), 6vw, 56px);
  font-weight: 800;
  letter-spacing: 1px;
  line-height: var(--lh-tight);
  animation: fadeUp 0.6s ease 0.1s both;
}

.hero-subtitle {
  margin: 0 0 var(--sp-4);
  font-size: var(--fs-2xl);
  color: var(--c-text-2);
  max-width: 520px;
  animation: fadeUp 0.6s ease 0.2s both;
}

@keyframes fadeUp {
  from {
    opacity: 0;
    transform: translateY(14px);
  }
  to {
    opacity: 1;
    transform: translateY(0);
  }
}

@media (prefers-reduced-motion: reduce) {
  .hero-eyebrow,
  .hero-title,
  .hero-subtitle {
    animation: none;
  }
}
</style>

<style>
/* 移动端尺寸随宿主页面，全局兜底一次 */
@media (max-width: 768px) {
  .hero-full {
    padding: 48px 20px 44px;
  }
  .hero-full .hero-title {
    font-size: clamp(30px, 8vw, 40px);
  }
}
</style>
