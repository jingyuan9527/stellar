<script setup lang="ts">
import { ref, watch } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import { bookmarkClassifyApply, bookmarkClassifySuggest } from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory, BookmarkClassifyPlan, BookmarkPlanAction } from '@/types/api'

const props = defineProps<{
  show: boolean
  ids: number[]
  bookmarks: Bookmark[]
  categories: BookmarkCategory[]
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'applied'): void
}>()

const loading = ref(false)
const applying = ref(false)
const plan = ref<BookmarkClassifyPlan | null>(null)

watch(() => props.show, (v) => {
  if (v) {
    plan.value = null
    runSuggest()
  }
})

async function runSuggest() {
  loading.value = true
  try {
    plan.value = await bookmarkClassifySuggest([...props.ids])
  } catch {
    plan.value = null
  } finally {
    loading.value = false
  }
}

async function submit() {
  if (!plan.value) return
  if (!plan.value.actions.some((a) => a.status !== 'invalid')) {
    window.$message?.warning('方案无可执行动作')
    return
  }
  applying.value = true
  try {
    const res = await bookmarkClassifyApply(plan.value)
    const invalid = res.actions.filter((a) => a.status === 'invalid').length
    window.$message?.success(invalid > 0
      ? `执行完成 ${res.executed} 个动作，${invalid} 个无效已跳过`
      : `执行完成 ${res.executed} 个动作`)
    emit('update:show', false)
    emit('applied')
  } finally {
    applying.value = false
  }
}

const actionTypeLabels: Record<string, string> = {
  create: '新建分类',
  assign: '归入分类',
  rename: '重命名',
  merge: '合并分类',
  delete: '删除分类',
}

function categoryName(id: number | null) {
  if (id == null) return '未分类'
  return props.categories.find((c) => c.id === id)?.name || '未分类'
}

function actionSummary(a: BookmarkPlanAction): string {
  switch (a.type) {
    case 'create':
      return `建立分类「${a.resolvedName || a.name}」` + (a.resolvedCategoryId != null ? '（已存在，复用）' : '')
    case 'assign':
      return `归入「${categoryName(a.categoryId ?? null)}」`
    case 'rename':
      return `「${categoryName(a.categoryId ?? null)}」改名为「${a.name}」`
    case 'merge':
      return `合并 ${(a.fromCategoryIds || []).map((id) => categoryName(id)).join('、')} → 「${categoryName(a.categoryId ?? null)}」`
    case 'delete':
      return `删除「${categoryName(a.categoryId ?? null)}」（书签归入未分类）`
    default:
      return a.type
  }
}

function actionPreview(a: BookmarkPlanAction): string {
  const ids = a.bookmarkIds || []
  if (ids.length === 0) return ''
  const shown = ids.slice(0, 3).map((id) => props.bookmarks.find((b) => b.id === id)?.title || `#${id}`)
  return shown.join('、') + (ids.length > 3 ? ` 等 ${ids.length} 条` : '')
}
</script>

<template>
  <Dialog
    :open="show"
    title="AI 智能分类"
    :description="`分析选中的 ${ids.length} 条书签，先审阅方案再执行。`"
    class="max-w-2xl"
    @update:open="(v) => { if (v !== undefined) emit('update:show', v) }"
  >
    <div v-if="loading" class="flex flex-col items-center gap-3 py-10 text-sm text-muted-foreground">
      <span class="size-6 animate-spin rounded-full border-2 border-solid border-border border-t-primary motion-reduce:animate-none" aria-hidden="true" />
      AI 正在分析书签并生成分类方案…
    </div>
    <div v-else-if="plan" class="flex flex-col gap-2">
      <div
        v-for="(a, i) in plan.actions"
        :key="i"
        class="flex flex-wrap items-center gap-2 rounded-md border border-solid border-border bg-muted/40 px-3 py-2"
        :class="{ 'opacity-70': a.status === 'invalid' }"
      >
        <Badge :variant="a.status === 'invalid' ? 'destructive' : 'secondary'">
          {{ actionTypeLabels[a.type] || a.type }}
        </Badge>
        <span class="text-sm text-foreground">{{ actionSummary(a) }}</span>
        <span v-if="a.status === 'invalid'" class="text-xs text-destructive">将被忽略（{{ a.reason }}）</span>
        <span v-if="actionPreview(a)" class="w-full pl-1 text-xs text-muted-foreground">
          {{ actionPreview(a) }}
        </span>
      </div>
      <p class="m-0 mt-1 text-xs text-muted-foreground">共 {{ plan.bookmarkCount }} 条书签将移动分类</p>
    </div>
    <div v-else class="py-10 text-center text-sm text-muted-foreground">未能生成方案，请重新生成或稍后重试</div>
    <template #footer>
      <Button variant="outline" :disabled="loading" @click="emit('update:show', false)">取消</Button>
      <Button variant="secondary" :disabled="loading" @click="runSuggest">{{ loading ? '生成中…' : '重新生成' }}</Button>
      <Button :disabled="!plan || loading || applying" @click="submit">{{ applying ? '执行中…' : '确认执行' }}</Button>
    </template>
  </Dialog>
</template>
