<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Select from '@/components/ui/select/Select.vue'
import { batchBookmarkCategory } from '@/api/bookmarks'
import type { BookmarkCategory } from '@/types/api'

const props = defineProps<{
  show: boolean
  ids: number[]
  categories: BookmarkCategory[]
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'done'): void
}>()

const value = ref('')
const submitting = ref(false)

const categoryOptions = computed(() => [
  { label: '未分类', value: '-1' },
  ...props.categories.map((c) => ({ label: c.name, value: String(c.id) })),
])

watch(() => props.show, (v) => {
  if (v) value.value = ''
})

async function submit() {
  submitting.value = true
  try {
    await batchBookmarkCategory([...props.ids], value.value ? Number(value.value) : null)
    window.$message?.success('已批量改分类')
    emit('update:show', false)
    emit('done')
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <Dialog
    :open="show"
    title="批量改分类"
    :description="`为选中的 ${ids.length} 条书签选择目标分类。`"
    class="max-w-md"
    @update:open="(v) => { if (v !== undefined) emit('update:show', v) }"
  >
    <Select v-model="value" :options="categoryOptions" placeholder="选择目标分类" />
    <template #footer>
      <Button variant="outline" @click="emit('update:show', false)">取消</Button>
      <Button :disabled="submitting" @click="submit">{{ submitting ? '处理中…' : '确认' }}</Button>
    </template>
  </Dialog>
</template>
