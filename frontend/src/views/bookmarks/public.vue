<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import { getPublicBookmarks } from '@/api/bookmarks'
import type { Bookmark } from '@/types/api'
import { useBookmarkFavicon } from '@/utils/bookmarkFavicon'
import { iconMap } from '@/utils/icons'

const query = reactive({ pageNum: 1, pageSize: 12, keyword: '' })
const list = ref<Bookmark[]>([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)
const { faviconUrl, onFaviconError } = useBookmarkFavicon()

async function load() {
  loading.value = true
  loadError.value = false
  try {
    const res = await getPublicBookmarks({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
    })
    list.value = res.records
    total.value = res.total
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

let searchTimer: ReturnType<typeof setTimeout> | undefined
function onSearch() {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    query.pageNum = 1
    load()
  }, 300)
}

function clearSearch() {
  query.keyword = ''
  query.pageNum = 1
  load()
}

function onPageChange(page: number) {
  query.pageNum = page
  load()
}

function onPageSizeChange(pageSize: number) {
  query.pageSize = pageSize
  query.pageNum = 1
  load()
}

onMounted(load)
</script>

<template>
  <main class="mx-auto flex w-full max-w-6xl flex-col gap-7 pb-10">
    <header class="flex flex-col gap-3 border-b border-solid border-border pb-7 pt-4 sm:flex-row sm:items-end sm:justify-between">
      <div>
        <p class="m-0 text-xs font-medium uppercase tracking-[0.16em] text-primary/70">A public shelf</p>
        <h1 class="m-0 mt-2 text-4xl font-semibold tracking-[-0.045em] text-foreground">公开书签</h1>
        <p class="mb-0 mt-2 text-sm leading-7 text-muted-foreground">站主收藏的公开书签，点击卡片直达原站</p>
      </div>
      <label class="relative w-full sm:w-80">
        <span class="sr-only">搜索公开书签</span>
        <component :is="iconMap.search" class="pointer-events-none absolute left-3 top-2.5 size-4 text-muted-foreground" aria-hidden="true" />
        <Input v-model="query.keyword" type="search" placeholder="搜索标题 / 网址 / 简介" class="pl-9" @input="onSearch" @keydown.esc="clearSearch" />
      </label>
    </header>

    <ErrorState v-if="loadError" description="书签加载失败，请稍后重试" @retry="load" />
    <Empty v-else-if="!loading && list.length === 0 && !query.keyword" title="暂无公开书签" description="站主还没有公开任何书签" />
    <Empty v-else-if="!loading && list.length === 0 && query.keyword" title="没有匹配的书签" description="换个关键词试试">
      <div class="flex flex-col items-center gap-3">
        <p class="m-0 font-medium text-foreground">没有匹配的书签</p>
        <p class="m-0 text-sm text-muted-foreground">换个关键词试试</p>
        <Button size="sm" variant="outline" @click="clearSearch">清空搜索</Button>
      </div>
    </Empty>

    <div v-else-if="loading" class="grid grid-cols-1 gap-3 md:grid-cols-2 lg:grid-cols-3" aria-label="正在加载书签">
      <div v-for="i in 6" :key="i" class="h-44 animate-pulse rounded-lg border border-solid border-border bg-muted motion-reduce:animate-none" />
    </div>

    <template v-else>
      <div class="grid grid-cols-1 gap-3 md:grid-cols-2 lg:grid-cols-3">
        <a
          v-for="b in list"
          :key="b.id"
          class="group flex min-w-0 flex-col gap-3 rounded-xl border border-solid border-border bg-card p-5 text-inherit no-underline shadow-none transition-colors duration-ui hover:border-primary/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring"
          :href="b.url"
          target="_blank"
          rel="noopener noreferrer"
        >
          <div class="flex min-w-0 items-center gap-3">
            <img v-if="faviconUrl(b.url)" :src="faviconUrl(b.url)" class="size-7 shrink-0 rounded-sm" alt="" @error="onFaviconError(b.url)" />
            <span v-else class="flex size-7 shrink-0 items-center justify-center rounded-sm bg-secondary text-xs font-semibold text-muted-foreground" aria-hidden="true">
              {{ (b.title || b.url).slice(0, 1) }}
            </span>
            <span class="min-w-0 flex-1 truncate text-sm font-semibold text-foreground group-hover:text-primary">{{ b.title || b.url }}</span>
          </div>
          <p class="m-0 line-clamp-2 min-h-10 text-sm leading-5 text-muted-foreground">{{ b.summary || '暂无简介' }}</p>
          <div class="mt-auto flex min-w-0 items-center gap-2">
            <span class="min-w-0 flex-1 truncate text-xs text-muted-foreground">{{ b.url }}</span>
            <Badge v-if="b.categoryId" variant="secondary">{{ b.categoryName || '未分类' }}</Badge>
          </div>
        </a>
      </div>
      <div class="overflow-hidden rounded-lg border border-solid border-border bg-card">
        <TablePagination
          :page="query.pageNum"
          :page-size="query.pageSize"
          :total="total"
          :page-sizes="[12, 24, 48]"
          @page-change="onPageChange"
          @size-change="onPageSizeChange"
        />
      </div>
    </template>
  </main>
</template>
