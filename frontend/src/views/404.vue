<script setup lang="ts">
import Button from '@/components/ui/button/Button.vue'
import { useRouter } from 'vue-router'
import { iconMap } from '@/utils/icons'

const router = useRouter()
</script>

<template>
  <main class="flex min-h-[65vh] items-center justify-center p-4">
    <section class="flex w-full max-w-lg flex-col items-start gap-6 border-l border-solid border-primary/40 pl-6 sm:items-center sm:border-l-0 sm:border-t sm:pl-0 sm:pt-8 sm:text-center">
      <div class="flex items-baseline gap-3">
        <span class="text-6xl font-semibold tracking-[-0.06em] tabular-nums text-primary sm:text-7xl">404</span>
        <span class="text-sm font-medium text-muted-foreground">没有找到页面</span>
      </div>
      <div class="max-w-md">
        <h1 class="m-0 text-2xl font-semibold tracking-[-0.02em] text-foreground">这个地址还没有内容</h1>
        <p class="mb-0 mt-2 text-sm leading-6 text-muted-foreground">
          在 Stellar 个人知识沉淀池里，灵感与实验都被妥善收藏。你访问的页面可能已移动或被删除。
        </p>
      </div>
      <div class="flex flex-wrap gap-2">
        <Button @click="router.replace('/')">
          <component :is="iconMap.home" class="size-4" />
          返回首页
        </Button>
        <Button variant="ghost" @click="router.back()">返回上一页</Button>
      </div>
    </section>
  </main>
</template>
