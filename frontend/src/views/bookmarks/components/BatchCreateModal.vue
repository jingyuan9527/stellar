<script setup lang="ts">
// 批量新增弹窗：多行 URL + 默认分类/可见性 + AI 简介开关，行数上限与注释行规则与后端一致。
import { computed, reactive, ref, watch } from 'vue'
import { NAlert, NButton, NForm, NFormItem, NInput, NModal, NSelect, NSpace, NSwitch, NEllipsis, useMessage } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { createBookmarks } from '@/api/bookmarks'
import type { BookmarkBatchCreateResult, BookmarkCategory } from '@/types/api'

const props = defineProps<{
  show: boolean
  categories: BookmarkCategory[]
  /** 新增时默认选中的分类（随当前左侧分类筛选） */
  defaultCategoryId?: number
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  /** 至少新增一条成功时触发，父页刷新列表与分类 */
  (e: 'created', result: BookmarkBatchCreateResult): void
}>()

const message = useMessage()
const saving = ref(false)
const result = ref<BookmarkBatchCreateResult | null>(null)
const form = reactive({
  urls: '',
  categoryId: undefined as number | undefined,
  isPublic: 0,
  autoSummary: true,
})

/** 识别行数：去空白，跳过空行与 # 注释行（与后端规则一致） */
const lineCount = computed(() => {
  if (!form.urls.trim()) return 0
  return form.urls.split(/\r?\n/).filter((l) => {
    const t = l.trim()
    return t && !t.startsWith('#')
  }).length
})

const categoryOptions = computed<SelectOption[]>(() => [
  { label: '未分类', value: -1 },
  ...props.categories.map((c) => ({ label: c.name, value: c.id })),
])

watch(() => props.show, (v) => {
  if (v) {
    result.value = null
    Object.assign(form, {
      urls: '',
      categoryId: props.defaultCategoryId != null && props.defaultCategoryId !== -1 ? props.defaultCategoryId : undefined,
      isPublic: 0,
      autoSummary: true,
    })
  }
})

async function submit() {
  if (!form.urls.trim()) {
    message.warning('请输入网址')
    return
  }
  if (lineCount.value > 50) {
    message.warning(`单批最多 50 条，当前 ${lineCount.value} 条`)
    return
  }
  saving.value = true
  try {
    const res = await createBookmarks({
      urls: form.urls,
      categoryId: form.categoryId,
      isPublic: form.isPublic,
      skipAiSummary: !form.autoSummary,
    })
    result.value = res
    if (res.inserted > 0) {
      message.success(`成功新增 ${res.inserted} 条，后台处理中`)
      emit('created', res)
    }
    if (res.failed.length > 0 && res.inserted > 0) {
      message.warning(`新增 ${res.inserted} 条，${res.failed.length} 条跳过`)
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <n-modal
    :show="show"
    preset="card"
    title="批量新增书签"
    style="width: min(92vw, 620px)"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <n-form label-placement="top">
      <n-form-item label="网址（一行一个）">
        <n-input
          v-model:value="form.urls"
          type="textarea"
          :rows="8"
          placeholder="https://example.com&#10;&#10;# 空行与 # 开头的注释行会被跳过"
          class="batch-input"
        />
        <div class="batch-hint">已识别 {{ lineCount }} 条 / 上限 50；同批重复网址自动合并</div>
      </n-form-item>
      <div class="batch-options">
        <n-select
          v-model:value="form.categoryId"
          :options="categoryOptions"
          placeholder="默认分类（未分类）"
          clearable
          class="batch-cat"
        />
        <n-space>
          <n-button
            size="small"
            :type="form.isPublic === 1 ? 'success' : 'default'"
            secondary
            @click="form.isPublic = 1"
          >公开</n-button>
          <n-button
            size="small"
            :type="form.isPublic === 0 ? 'info' : 'default'"
            secondary
            @click="form.isPublic = 0"
          >私有</n-button>
        </n-space>
      </div>
      <n-form-item label="AI 简介自动生成">
        <div class="ai-switch">
          <n-switch v-model:value="form.autoSummary" />
          <span class="ai-switch-tip">开启后逐条后台抓标题、检测链接并生成 AI 简介，可在卡片上看到进度</span>
        </div>
      </n-form-item>
    </n-form>
    <n-alert v-if="result?.failed.length" type="warning" :show-icon="false" class="batch-fail">
      <div class="batch-fail-title">有 {{ result.failed.length }} 条未能新增：</div>
      <div v-for="(f, i) in result.failed" :key="i" class="batch-fail-item">
        <n-ellipsis class="batch-fail-line" :tooltip="false">{{ f.line }}</n-ellipsis>
        <span class="batch-fail-reason">{{ f.reason }}</span>
      </div>
    </n-alert>
    <template #footer>
      <n-space justify="end">
        <n-button @click="emit('update:show', false)">关闭</n-button>
        <n-button type="primary" :loading="saving" @click="submit">新增</n-button>
      </n-space>
    </template>
  </n-modal>
</template>

<style scoped>
.ai-switch { display: flex; align-items: center; gap: var(--sp-2); }
.ai-switch-tip { font-size: var(--fs-xs); color: var(--c-text-3); }
.batch-input { width: 100%; }
.batch-hint { font-size: var(--fs-xs); color: var(--c-text-3); margin-top: var(--sp-1); }
.batch-options { display: flex; align-items: center; gap: var(--sp-3); margin-bottom: var(--sp-3); }
.batch-cat { width: 240px; }
.batch-fail { margin-bottom: var(--sp-2); }
.batch-fail-title { font-weight: 600; margin-bottom: var(--sp-1); }
.batch-fail-item {
  display: flex;
  align-items: center;
  gap: var(--sp-2);
  padding: 2px 0;
  font-size: var(--fs-xs);
}
.batch-fail-line { flex: 1; min-width: 0; color: var(--c-text-2); }
.batch-fail-reason { flex-shrink: 0; color: var(--c-error, #d03050); }

@media (max-width: 768px) {
  .batch-cat { width: 100%; }
  .batch-options { flex-wrap: wrap; }
}
</style>
