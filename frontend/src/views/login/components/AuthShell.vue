<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { iconMap } from '@/utils/icons'

defineProps<{
  title: string
  description: string
}>()
</script>

<template>
  <div class="min-h-dvh bg-background text-foreground">
    <div class="mx-auto grid min-h-dvh max-w-6xl lg:grid-cols-[minmax(0,0.95fr)_minmax(28rem,1.05fr)]">
      <aside class="hidden border-r border-solid border-border/80 px-12 py-12 lg:flex lg:flex-col lg:justify-between">
        <RouterLink
          to="/home"
          class="ui-focus inline-flex w-fit items-center gap-3 rounded-md text-foreground"
          aria-label="Stellar 首页"
        >
          <span
            class="flex size-9 items-center justify-center rounded-lg bg-primary text-primary-foreground"
            aria-hidden="true"
          >
            <component :is="iconMap.grid" />
          </span>
          <span class="text-lg font-semibold">Stellar</span>
        </RouterLink>

        <div class="max-w-md">
          <p class="m-0 text-xs font-medium text-primary">Stellar · 个人工作台</p>
          <p class="m-0 mt-4 text-3xl font-semibold leading-[1.18] tracking-[-0.025em]">
            给还没成形的想法，<br/>一点时间。
          </p>
          <p class="mb-0 mt-5 max-w-sm text-sm leading-7 text-muted-foreground">
            记录、创作、回看。让每天的一点点变化，最后长成自己的样子。
          </p>
        </div>

        <p class="m-0 text-xs text-muted-foreground">知识 · 工具 · 实验</p>
      </aside>

      <main class="flex min-w-0 items-center bg-card/40 px-5 py-10 sm:px-10 lg:px-16">
        <div class="mx-auto w-full max-w-sm">
          <RouterLink
            to="/home"
            class="ui-focus mb-10 inline-flex items-center gap-2 rounded-md text-sm font-semibold text-foreground lg:hidden"
            aria-label="Stellar 首页"
          >
            <span
              class="flex size-8 items-center justify-center rounded-lg bg-primary text-primary-foreground"
              aria-hidden="true"
            >
              <component :is="iconMap.grid" />
            </span>
            Stellar
          </RouterLink>

          <header class="mb-9">
            <p class="m-0 text-xs font-medium text-primary">欢迎使用 Stellar</p>
            <h1 class="m-0 mt-2 text-3xl font-semibold tracking-[-0.025em]">{{ title }}</h1>
            <p class="mb-0 mt-3 text-sm leading-7 text-muted-foreground">{{ description }}</p>
          </header>

          <slot />
          <slot name="footer" />
        </div>
      </main>
    </div>
  </div>
</template>
