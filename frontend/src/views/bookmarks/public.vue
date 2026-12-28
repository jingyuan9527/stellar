<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import BookmarkCard from './components/BookmarkCard.vue'
import { getPublicBookmarkCategories, getPublicBookmarks } from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { formatTime } from '@/utils/format'

type PublicSort = 'default' | 'oldest' | 'title'

const query = reactive<{
  pageNum: number
  pageSize: number
  keyword: string
  categoryId?: number
  sort: PublicSort
}>({ pageNum: 1, pageSize: 12, keyword: '', sort: 'default' })
const list = ref<Bookmark[]>([])
const categories = ref<BookmarkCategory[]>([])
const total = ref(0)
const grandTotal = ref(0)
const loading = ref(false)
const loadError = ref(false)

const sortOptions = [
  { label: '最近收藏', value: 'default' },
  { label: '最早收藏', value: 'oldest' },
  { label: '按标题', value: 'title' },
]
const sortModel = computed({
  get: () => query.sort as string,
  set: (value: string | undefined) => {
    if (value === 'default' || value === 'oldest' || value === 'title') {
      query.sort = value
    }
  },
})
const categoryChips = computed(() => [
  { id: undefined as number | undefined, label: '全部', count: grandTotal.value },
  ...categories.value.filter((item) => item.publicCount > 0).map((item) => ({
    id: item.id as number | undefined,
    label: item.name,
    count: item.publicCount,
  })),
])

async function load() {
  loading.value = true
  loadError.value = false
  try {
    const res = await getPublicBookmarks({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      categoryId: query.categoryId,
      sort: query.sort,
    })
    list.value = res.records
    total.value = res.total
    if (!query.keyword && query.categoryId == null && query.sort === 'default') {
      grandTotal.value = res.total
    }
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

async function loadCategories() {
  try {
    categories.value = await getPublicBookmarkCategories()
  } catch {
    categories.value = []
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

function selectCategory(id: number | undefined) {
  query.categoryId = id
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

function resetFilters() {
  query.keyword = ''
  query.categoryId = undefined
  query.sort = 'default'
  query.pageNum = 1
  load()
}

onMounted(() => {
  load()
  loadCategories()
})
onBeforeUnmount(() => clearTimeout(searchTimer))
</script>

<template>
  <main class="flex h-full min-h-0 flex-col overflow-hidden bg-background">
    <header class="shrink-0 border-b border-solid border-border bg-card/45">
      <div class="flex min-w-0 flex-wrap items-center gap-2 px-3 py-2.5 md:flex-nowrap md:px-4">
        <div class="flex shrink-0 items-baseline gap-2">
          <h1 class="m-0 text-base font-semibold tracking-[-0.02em] text-foreground">公开书签</h1>
          <span class="hidden text-xs tabular-nums text-muted-foreground sm:inline">{{ grandTotal }} 个收藏</span>
        </div>

        <div class="order-3 flex w-full min-w-0 items-center gap-1 overflow-x-auto [scrollbar-width:none] md:order-none md:w-auto md:flex-1 [&::-webkit-scrollbar]:hidden">
          <button
            v-for="item in categoryChips"
            :key="item.id ?? 'all'"
            type="button"
            class="ui-focus inline-flex h-7 shrink-0 items-center gap-1.5 rounded-md border border-solid border-transparent px-2.5 text-xs font-medium transition-colors duration-ui"
            :class="query.categoryId === item.id
              ? 'bg-accent text-accent-foreground'
              : 'text-muted-foreground hover:bg-muted hover:text-foreground'"
            :aria-pressed="query.categoryId === item.id"
            @click="selectCategory(item.id)"
          >
            {{ item.label }}
            <span class="font-mono text-[10px] opacity-60">{{ item.count }}</span>
          </button>
        </div>

        <div class="ml-auto flex w-full min-w-0 items-center gap-2 lg:w-auto">
          <div class="relative min-w-0 flex-1 lg:w-[270px] lg:flex-none">
            <component :is="iconMap.search" class="pointer-events-none absolute left-3 top-2.5 size-4 text-muted-foreground" aria-hidden="true" />
            <Input
              v-model="query.keyword"
              type="search"
              aria-label="搜索公开书签"
              placeholder="搜索标题、网址或简介"
              class="pl-9 pr-9"
              @input="onSearch"
              @keydown.esc="clearSearch"
            />
            <button
              v-if="query.keyword"
              type="button"
              class="ui-focus absolute right-1.5 top-1.5 flex size-6 items-center justify-center rounded-sm text-muted-foreground hover:bg-muted hover:text-foreground"
              aria-label="清空搜索"
              @click="clearSearch"
            >
              <component :is="iconMap.close" class="size-3.5" aria-hidden="true" />
            </button>
          </div>
          <Select
            v-model="sortModel"
            :options="sortOptions"
            class="w-[108px] shrink-0"
            trigger-label="排序方式"
            @update:model-value="() => { query.pageNum = 1; load() }"
          />
        </div>
      </div>
    </header>

    <section class="min-h-0 flex-1 overflow-y-auto p-3 ui-scrollbar md:p-4" aria-live="polite">
      <div v-if="loadError" class="grid h-full place-items-center">
        <ErrorState description="书签加载失败，请稍后重试" @retry="load" />
      </div>
      <div v-else-if="!loading && list.length === 0" class="grid h-full place-items-center">
        <Empty
          :title="query.keyword || query.categoryId != null ? '没有匹配的书签' : '暂无公开书签'"
          :description="query.keyword || query.categoryId != null ? '换个关键词或分类试试' : '站主还没有公开任何书签'"
        >
          <div class="flex flex-col items-center gap-3">
            <p class="m-0 font-medium text-foreground">{{ query.keyword || query.categoryId != null ? '没有匹配的书签' : '暂无公开书签' }}</p>
            <p class="m-0 text-sm text-muted-foreground">{{ query.keyword || query.categoryId != null ? '换个关键词或分类试试' : '站主还没有公开任何书签' }}</p>
            <Button v-if="query.keyword || query.categoryId != null" size="sm" variant="outline" @click="resetFilters">清空筛选</Button>
          </div>
        </Empty>
      </div>
      <div
        v-else-if="loading"
        class="grid grid-cols-[repeat(auto-fill,minmax(290px,1fr))] gap-3"
        aria-label="正在加载书签"
      >
        <div
          v-for="i in 8"
          :key="i"
          class="h-[164px] animate-pulse rounded-lg border border-solid border-border bg-muted motion-reduce:animate-none"
        />
      </div>
      <div v-else class="grid grid-cols-[repeat(auto-fill,minmax(290px,1fr))] gap-3">
        <BookmarkCard v-for="b in list" :key="b.id" :bookmark="b" as-link>
          <template v-if="b.isPinned === 1" #badge>
            <span class="flex size-6 shrink-0 items-center justify-center text-primary" title="置顶">
              <component :is="iconMap.pin" class="size-3.5" aria-hidden="true" />
            </span>
          </template>
          <template #meta>
            <span class="inline-flex h-5 shrink-0 items-center rounded-sm bg-muted px-1.5 text-[11px] font-medium text-muted-foreground">
              {{ b.categoryName || '未分类' }}
            </span>
            <span class="truncate text-[10px] tabular-nums text-muted-foreground">{{ formatTime(b.createTime).slice(0, 10) }}</span>
          </template>
          <template #actions>
            <span class="inline-flex items-center gap-0.5 text-[11px] font-semibold text-primary">
              打开
              <component :is="iconMap.open" class="size-3.5" aria-hidden="true" />
            </span>
          </template>
        </BookmarkCard>
      </div>
    </section>

    <div class="shrink-0 bg-card/60">
      <TablePagination
        :page="query.pageNum"
        :page-size="query.pageSize"
        :total="total"
        :page-sizes="[12, 24, 48]"
        @page-change="onPageChange"
        @size-change="onPageSizeChange"
      />
    </div>
  </main>
</template>
