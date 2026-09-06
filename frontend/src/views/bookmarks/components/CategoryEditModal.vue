<script setup lang="ts">
// 分类新增/编辑弹窗：名称输入 + 保存，API 自持。
import { ref, watch } from 'vue'
import { NButton, NInput, NModal, NSpace, useMessage } from 'naive-ui'
import { createBookmarkCategory, updateBookmarkCategory } from '@/api/bookmarks'
import type { BookmarkCategory } from '@/types/api'

const props = defineProps<{
  show: boolean
  /** null=新增，非 null=编辑该分类 */
  editing: BookmarkCategory | null
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'saved'): void
}>()

const message = useMessage()
const name = ref('')
const saving = ref(false)

watch(() => props.show, (v) => {
  if (v) name.value = props.editing?.name ?? ''
})

async function submit() {
  if (!name.value.trim()) return
  saving.value = true
  try {
    if (props.editing) {
      await updateBookmarkCategory(props.editing.id, name.value.trim())
      message.success('分类已更新')
    } else {
      await createBookmarkCategory(name.value.trim())
      message.success('分类已创建')
    }
    emit('update:show', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <n-modal
    :show="show"
    preset="card"
    :title="editing ? '编辑分类' : '新增分类'"
    style="width: min(92vw, 420px)"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <n-input v-model:value="name" placeholder="分类名称" @keyup.enter="submit" />
    <template #footer>
      <n-space justify="end">
        <n-button @click="emit('update:show', false)">取消</n-button>
        <n-button type="primary" :loading="saving" @click="submit">保存</n-button>
      </n-space>
    </template>
  </n-modal>
</template>
