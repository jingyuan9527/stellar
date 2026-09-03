<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { NInput, NIcon, NTag, NButton, NSelect, NPagination, NSpin } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import BrandEmpty from '@/components/BrandEmpty.vue'
import StateError from '@/components/StateError.vue'
import { getPublicBookmarks } from '@/api/bookmarks'
import type { Bookmark } from '@/types/api'
import { iconMap } from '@/utils/icons'
import { useIsMobile } from '@/composables/useBreakpoint'

const isMobile = useIsMobile()

const query = reactive({
  pageNum: 1,
  pageSize: 12,
  keyword: '',
  categoryId: undefined as number | undefined,
})
const list = ref<Bookmark[]>([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)

// 公开页分类 chips（从当前页数据聚合，简化：仅展示当前页出现的分类）
const categoryOptions = ref<SelectOption[]>([])

async function load() {
  loading.value = true
  loadError.value = false
  try {
    const res = await getPublicBookmarks({
      pageNum: query.pageNum,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      categoryId: query.categoryId,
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

onMounted(load)

// favicon 加载失败的书签 url 集合，命中则用首字母兜底
const faviconFailed = ref<Set<string>>(new Set())
function faviconUrl(url: string) {
  try {
    const host = new URL(url).hostname
    return `https://favicon.yandex.net/favicon/v2/${host}`
  } catch {
    return ''
  }
}
function onFaviconError(url: string) {
  faviconFailed.value.add(url)
}
</script>

<template>
  <div class="public-page">
    <div class="public-header">
      <h1 class="public-title">公开书签</h1>
      <p class="public-sub">站主收藏的公开书签，点击卡片直达原站</p>
    </div>

    <div class="toolbar">
      <n-input
        v-model:value="query.keyword"
        placeholder="搜索标题 / 网址 / 简介"
        clearable
        class="search-input"
        @update:value="onSearch"
        @clear="clearSearch"
      >
        <template #prefix>
          <n-icon><component :is="iconMap.search" /></n-icon>
        </template>
      </n-input>
    </div>

    <StateError v-if="loadError" description="书签加载失败，请稍后重试" @retry="load" />

    <BrandEmpty
      v-else-if="!loading && list.length === 0 && !query.keyword"
      title="暂无公开书签"
      description="站主还没有公开任何书签"
    />

    <BrandEmpty
      v-else-if="!loading && list.length === 0 && query.keyword"
      title="没有匹配的书签"
      description="换个关键词试试"
      show-action
      action-text="清空搜索"
      @action="clearSearch"
    />

    <div v-else-if="loading" class="grid-loading">
      <n-spin size="large" />
    </div>

    <template v-else>
      <div class="cards-grid">
        <a
          v-for="b in list"
          :key="b.id"
          class="bookmark-card"
          :href="b.url"
          target="_blank"
          rel="noopener noreferrer"
        >
          <div class="card-head">
            <img
              v-if="faviconUrl(b.url) && !faviconFailed.has(b.url)"
              :src="faviconUrl(b.url)"
              class="favicon"
              alt=""
              @error="onFaviconError(b.url)"
            />
            <div v-else class="favicon favicon-fallback">{{ (b.title || b.url).slice(0, 1) }}</div>
            <div class="card-title">{{ b.title || b.url }}</div>
          </div>
          <div class="card-summary">{{ b.summary || '暂无简介' }}</div>
          <div class="card-meta">
            <span class="card-url">{{ b.url }}</span>
            <n-tag v-if="b.categoryId" size="small" :bordered="false">{{ b.categoryName || '未分类' }}</n-tag>
          </div>
        </a>
      </div>

      <div class="pagination">
        <n-pagination
          :page="query.pageNum"
          :page-size="query.pageSize"
          :item-count="total"
          @update:page="onPageChange"
        />
      </div>
    </template>
  </div>
</template>

<style scoped>
.public-page {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.public-header { text-align: center; padding: var(--sp-4) 0; }
.public-title { font-size: var(--fs-4xl); font-weight: 700; margin: 0 0 var(--sp-2); }
.public-sub { font-size: var(--fs-md); color: var(--c-text-3); margin: 0; }

.toolbar { display: flex; justify-content: center; }
.search-input { width: 100%; max-width: 480px; }

.grid-loading { display: flex; justify-content: center; padding: 60px 0; }

.cards-grid {
  display: grid;
  grid-template-columns: repeat(1, minmax(0, 1fr));
  gap: var(--sp-4);
}

@media (min-width: 768px) {
  .cards-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 1025px) {
  .cards-grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

.bookmark-card {
  display: flex;
  flex-direction: column;
  gap: var(--sp-2);
  padding: var(--sp-4);
  border-radius: var(--r-xl);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  box-shadow: var(--sh-card);
  text-decoration: none;
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
  animation: list-in 0.5s ease both;
}
.bookmark-card:hover {
  transform: translateY(-4px) scale(1.01);
  box-shadow: var(--sh-hover);
  border-color: var(--c-brand);
}

.card-head { display: flex; align-items: center; gap: var(--sp-2); }
.favicon { width: 24px; height: 24px; border-radius: var(--r-xs); flex-shrink: 0; }
.favicon-fallback {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--c-fill-2);
  font-size: var(--fs-sm);
  color: var(--c-brand);
  font-weight: 600;
}
.card-title {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--c-text-1);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-summary {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  line-height: var(--lh-snug);
  min-height: 40px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.card-meta { display: flex; align-items: center; justify-content: space-between; gap: var(--sp-2); }
.card-url {
  flex: 1;
  min-width: 0;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pagination { display: flex; justify-content: center; padding: var(--sp-4) 0; }
</style>