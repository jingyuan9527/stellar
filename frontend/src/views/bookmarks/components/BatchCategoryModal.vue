<script setup lang="ts">
// 批量改分类弹窗：选中目标分类后整批迁移，API 调用自持。
import { computed, ref, watch } from 'vue'
import { NButton, NModal, NSelect, NSpace, useMessage } from 'naive-ui'
import type { SelectOption } from 'naive-ui'
import { batchBookmarkCategory } from '@/api/bookmarks'
import type { BookmarkCategory } from '@/types/api'

const props = defineProps<{
  show: boolean
  /** 待迁移的书签 id 列表（父页勾选状态） */
  ids: number[]
  categories: BookmarkCategory[]
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'done'): void
}>()

const message = useMessage()
const value = ref<number | null>(null)
const submitting = ref(false)

const categoryOptions = computed<SelectOption[]>(() => [
  { label: '未分类', value: -1 },
  ...props.categories.map((c) => ({ label: c.name, value: c.id })),
])

watch(() => props.show, (v) => {
  if (v) value.value = null
})

async function submit() {
  submitting.value = true
  try {
    await batchBookmarkCategory([...props.ids], value.value)
    message.success('已批量改分类')
    emit('update:show', false)
    emit('done')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <n-modal
    :show="show"
    preset="card"
    title="批量改分类"
    style="width: min(92vw, 420px)"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <n-select v-model:value="value" :options="categoryOptions" placeholder="选择目标分类" clearable />
    <template #footer>
      <n-space justify="end">
        <n-button @click="emit('update:show', false)">取消</n-button>
        <n-button type="primary" :loading="submitting" @click="submit">确认</n-button>
      </n-space>
    </template>
  </n-modal>
</template>
