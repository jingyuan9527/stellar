<script setup lang="ts">
import { ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Input from '@/components/ui/input/Input.vue'
import { createBookmarkCategory, updateBookmarkCategory } from '@/api/bookmarks'
import type { BookmarkCategory } from '@/types/api'

const props = defineProps<{
  show: boolean
  editing: BookmarkCategory | null
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'saved'): void
}>()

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
      window.$message?.success('分类已更新')
    } else {
      await createBookmarkCategory(name.value.trim())
      window.$message?.success('分类已创建')
    }
    emit('update:show', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Dialog
    :open="show"
    :title="editing ? '编辑分类' : '新增分类'"
    class="max-w-md"
    @update:open="(v) => { if (v !== undefined) emit('update:show', v) }"
  >
    <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">
      分类名称
      <Input v-model="name" placeholder="分类名称" autofocus @keydown.enter="submit" />
    </label>
    <template #footer>
      <Button variant="outline" @click="emit('update:show', false)">取消</Button>
      <Button :disabled="saving || !name.trim()" @click="submit">{{ saving ? '保存中…' : '保存' }}</Button>
    </template>
  </Dialog>
</template>
