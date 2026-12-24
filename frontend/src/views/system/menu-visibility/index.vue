<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import { getMenuVisibilityList, batchUpdateMenuVisibility } from '@/api/menu-visibility'
import type { MenuVisibilityItem } from '@/types/api'
import { getRouteToolLeaves } from '@/composables/useRouteTools'
import { iconMap } from '@/utils/icons'

interface Row extends MenuVisibilityItem {
  parentName?: string
}

interface Group {
  name: string
  icon?: string
  items: Row[]
}

const loading = ref(false)
const loadError = ref(false)
const saving = ref(false)
const groups = ref<Group[]>([])
const notice = ref<{ text: string; tone: 'neutral' | 'error' } | null>(null)
let noticeTimer: number | null = null

function showNotice(text: string, tone: 'neutral' | 'error' = 'neutral') {
  notice.value = { text, tone }
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = null
    noticeTimer = null
  }, 2800)
}

/** 按二级菜单分组提取叶子路由（排除天然公开与 hidden），后台可开关 → 仅非天然公开入列 */
function buildGroups(): Group[] {
  const groupsMap = new Map<string, Group>()
  for (const t of getRouteToolLeaves()) {
    if (t.natural) continue
    const group = groupsMap.get(t.parentKey) ?? {
      name: t.parentName,
      icon: t.topIcon,
      items: [] as Row[],
    }
    group.items.push({
      routeKey: t.key,
      routeName: t.title,
      parentKey: t.parentKey || null,
      parentName: t.parentName,
      publicVisible: 0,
      sortOrder: 0,
    })
    groupsMap.set(t.parentKey, group)
  }
  return [...groupsMap.values()].filter((g) => g.items.length > 0)
}

async function loadData() {
  loading.value = true
  loadError.value = false
  try {
    const list = await getMenuVisibilityList()
    const configMap = new Map(list.map((v) => [v.routeKey, v]))
    groups.value = buildGroups().map((g) => ({
      ...g,
      items: g.items.map((r) => {
        const cfg = configMap.get(r.routeKey)
        return {
          ...r,
          publicVisible: cfg?.publicVisible ?? 0,
          sortOrder: cfg?.sortOrder ?? 0,
        }
      }),
    }))
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

const allPublic = computed(() =>
  groups.value.length > 0 && groups.value.every((g) => g.items.every((i) => i.publicVisible === 1)),
)
const publicCount = computed(() =>
  groups.value.reduce((count, group) => count + group.items.filter((item) => item.publicVisible === 1).length, 0),
)

function toggleAll() {
  if (saving.value) return
  const next = !allPublic.value
  groups.value.forEach((g) => g.items.forEach((i) => (i.publicVisible = next ? 1 : 0)))
}

function toggleGroup(group: Group) {
  if (saving.value) return
  const allOn = group.items.every((i) => i.publicVisible === 1)
  group.items.forEach((i) => (i.publicVisible = allOn ? 0 : 1))
}

async function handleSave() {
  if (saving.value) return
  saving.value = true
  try {
    const items = groups.value.flatMap((g) =>
      g.items.map((r) => ({
        routeKey: r.routeKey,
        routeName: r.routeName,
        parentKey: r.parentKey,
        publicVisible: r.publicVisible,
        sortOrder: r.sortOrder,
      })),
    )
    await batchUpdateMenuVisibility(items)
    showNotice('已保存，游客侧菜单将在下次加载时生效')
  } catch {
    showNotice('保存失败，请重试。', 'error')
  } finally {
    saving.value = false
  }
}

onMounted(loadData)
onBeforeUnmount(() => {
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
})
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="m-0 text-2xl font-semibold text-foreground">游客访问配置</h1>
        <p class="mb-0 mt-1 max-w-3xl text-sm text-muted-foreground">
          按一级菜单分组，勾选对游客公开的页面。天然公开的首页/聊天/图片等无需配置，不会出现在此列表。
          管理类页面不建议公开。
        </p>
      </div>
      <div class="flex flex-wrap gap-2">
        <Button variant="outline" :disabled="saving || loading || loadError || !groups.length" @click="toggleAll">
          {{ allPublic ? '全部关闭' : '全部公开' }}
        </Button>
        <Button :disabled="saving || loading || loadError || !groups.length" @click="handleSave">
          {{ saving ? '保存中…' : '保存配置' }}
        </Button>
      </div>
    </header>

    <div
      v-if="notice"
      role="status"
      class="rounded-md border border-solid px-3 py-2 text-sm"
      :class="notice.tone === 'error' ? 'border-destructive/30 bg-destructive/10 text-destructive' : 'border-border bg-muted text-foreground'"
    >
      {{ notice.text }}
    </div>

    <div v-if="loading" class="grid gap-5 md:grid-cols-2" aria-label="正在加载访问配置">
      <div v-for="index in 4" :key="index" class="rounded-lg border border-solid border-border bg-card p-4">
        <Skeleton class="mb-4 h-6 w-32" />
        <Skeleton v-for="row in 3" :key="row" class="mb-2 h-10 w-full last:mb-0" />
      </div>
    </div>
    <ErrorState v-else-if="loadError" @retry="loadData" />
    <Empty
      v-else-if="!groups.length"
      title="暂无可配置的页面"
      description="只有非天然公开的页面会出现在这里。"
    />

    <div v-else class="grid gap-5 md:grid-cols-2">
      <section
        v-for="group in groups"
        :key="group.name"
        class="flex min-w-0 flex-col overflow-hidden rounded-lg border border-solid border-border bg-card shadow-ui"
        :aria-labelledby="`visibility-${group.name}`"
      >
        <header class="flex items-center justify-between gap-3 border-b border-solid border-border px-4 py-3">
          <div class="flex min-w-0 items-center gap-2">
            <component :is="iconMap[group.icon || 'grid']" v-if="group.icon" class="size-4 shrink-0 text-muted-foreground" aria-hidden="true" />
            <h2 :id="`visibility-${group.name}`" class="m-0 truncate text-sm font-semibold text-foreground">{{ group.name }}</h2>
            <span class="shrink-0 text-xs text-muted-foreground">{{ group.items.length }} 项</span>
          </div>
          <Button
            size="sm"
            variant="ghost"
            :disabled="saving"
            @click="toggleGroup(group)"
          >
            {{ group.items.every((i) => i.publicVisible === 1) ? '全部关闭' : '全部公开' }}
          </Button>
        </header>

        <ul class="m-0 list-none divide-y divide-border p-0">
          <li v-for="row in group.items" :key="row.routeKey" class="flex items-center justify-between gap-3 px-4 py-3">
            <div class="flex min-w-0 flex-col gap-0.5">
              <span class="truncate text-sm font-medium text-foreground">{{ row.routeName }}</span>
              <span class="break-all text-xs text-muted-foreground">{{ row.routeKey }}</span>
            </div>
            <button
              type="button"
              role="switch"
              :aria-checked="row.publicVisible === 1"
              :aria-label="`对游客公开 ${row.routeName}`"
              :disabled="saving"
              class="ui-focus relative inline-flex h-5 w-9 shrink-0 cursor-pointer items-center rounded-full border border-solid border-transparent p-0 transition-colors duration-ui disabled:cursor-not-allowed disabled:opacity-50 motion-reduce:transition-none"
              :class="row.publicVisible === 1 ? 'bg-primary' : 'bg-muted-foreground/40'"
              @click="row.publicVisible = row.publicVisible === 1 ? 0 : 1"
            >
              <span
                class="pointer-events-none block size-4 rounded-full bg-background shadow-sm transition-transform duration-ui motion-reduce:transition-none"
                :class="row.publicVisible === 1 ? 'translate-x-4' : 'translate-x-0'"
              />
            </button>
          </li>
        </ul>
      </section>
      <p class="sr-only" aria-live="polite">已公开 {{ publicCount }} 项</p>
    </div>
  </div>
</template>
