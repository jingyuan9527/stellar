<script setup lang="ts">
// AI 智能分类弹窗：对勾选书签生成分类方案（建议→人工确认→执行）。
// 方案生成与执行 API 自持；执行成功后由父页清勾选并刷新。
import { ref, watch } from 'vue'
import { NButton, NModal, NSpace, NSpin, NTag, useMessage } from 'naive-ui'
import { bookmarkClassifySuggest, bookmarkClassifyApply } from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory, BookmarkClassifyPlan, BookmarkPlanAction } from '@/types/api'

const props = defineProps<{
  show: boolean
  /** 参与分类的书签 id（≤50 条，入口已拦截） */
  ids: number[]
  /** 当前页书签：方案预览里把书签 id 显示为标题 */
  bookmarks: Bookmark[]
  categories: BookmarkCategory[]
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'applied'): void
}>()

const message = useMessage()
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
    message.warning('方案无可执行动作')
    return
  }
  applying.value = true
  try {
    const res = await bookmarkClassifyApply(plan.value)
    const invalid = res.actions.filter((a) => a.status === 'invalid').length
    message.success(invalid > 0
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
  <n-modal
    :show="show"
    preset="card"
    title="AI 智能分类"
    style="width: min(92vw, 640px)"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <div v-if="loading" class="classify-loading">
      <n-spin size="large" />
      <span class="classify-loading-text">AI 正在分析 {{ ids.length }} 条书签并生成分类方案…</span>
    </div>
    <div v-else-if="plan" class="classify-plan">
      <div
        v-for="(a, i) in plan.actions"
        :key="i"
        class="plan-action"
        :class="{ 'plan-action-invalid': a.status === 'invalid' }"
      >
        <n-tag size="small" :bordered="false" :type="a.status === 'invalid' ? 'error' : 'primary'" class="plan-tag">
          {{ actionTypeLabels[a.type] || a.type }}
        </n-tag>
        <span class="plan-text">{{ actionSummary(a) }}</span>
        <span v-if="a.status === 'invalid'" class="plan-invalid">将被忽略（{{ a.reason }}）</span>
        <span v-if="actionPreview(a)" class="plan-preview">{{ actionPreview(a) }}</span>
      </div>
      <div class="plan-stats">共 {{ plan.bookmarkCount }} 条书签将移动分类</div>
    </div>
    <div v-else class="classify-empty">未能生成方案，请重新生成或稍后重试</div>
    <template #footer>
      <n-space justify="end">
        <n-button :disabled="loading" @click="emit('update:show', false)">取消</n-button>
        <n-button secondary :disabled="loading" :loading="loading" @click="runSuggest">重新生成</n-button>
        <n-button type="primary" :disabled="!plan || loading" :loading="applying" @click="submit">确认执行</n-button>
      </n-space>
    </template>
  </n-modal>
</template>

<style scoped>
.classify-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--sp-3);
  padding: 40px 0;
}
.classify-loading-text { font-size: var(--fs-sm); color: var(--c-text-2); }
.classify-plan { display: flex; flex-direction: column; gap: var(--sp-2); }
.classify-empty { text-align: center; color: var(--c-text-3); padding: 40px 0; font-size: var(--fs-sm); }
.plan-action {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: var(--sp-2);
  padding: var(--sp-2) var(--sp-3);
  background: var(--c-fill);
  border: 1px solid var(--c-border);
  border-radius: var(--r-md);
}
.plan-action-invalid { opacity: 0.7; }
.plan-tag { flex-shrink: 0; }
.plan-text { font-size: var(--fs-sm); color: var(--c-text-1); }
.plan-invalid { font-size: var(--fs-xs); color: var(--c-error, #d03050); }
.plan-preview {
  width: 100%;
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  padding-left: calc(var(--fs-sm) + var(--sp-2));
}
.plan-stats { font-size: var(--fs-xs); color: var(--c-text-3); margin-top: var(--sp-1); }
</style>
