<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import { useUIStore } from '../store/ui'
import { useCoverStore } from '../store/cover'
import { useCoverDraftsStore } from '../store/coverDrafts'

const uiStore = useUIStore()
const coverStore = useCoverStore()
const draftsStore = useCoverDraftsStore()

const show = computed({
  get: () => uiStore.modal === 'clear',
  set: (v) => (v ? uiStore.openModal('clear') : uiStore.closeModal()),
})

const options = [
  { label: '封面编辑状态', value: 'cover' },
  { label: '封面草稿', value: 'drafts' },
]

const ALL = options.map((o) => o.value)
const checked = ref<string[]>([...ALL])

watch(show, (v) => {
  if (v) checked.value = [...ALL]
})

function handleOk() {
  if (checked.value.includes('cover')) coverStore.reset()
  if (checked.value.includes('drafts')) draftsStore.clear()
  window.$message?.success('已清空选中数据')
  show.value = false
}
</script>

<template>
  <Dialog
    v-model:open="show"
    title="清空缓存"
    description="选择要清空的数据，默认全选。"
    class="max-w-md"
  >
    <fieldset class="flex flex-col gap-3">
      <legend class="sr-only">要清空的数据</legend>
      <label v-for="option in options" :key="option.value" class="flex cursor-pointer items-center gap-2 text-sm">
        <input v-model="checked" type="checkbox" :value="option.value" class="size-4 accent-primary" />
        {{ option.label }}
      </label>
    </fieldset>
    <Empty v-if="ALL.length === 0" title="无可清空数据" />
    <template #footer>
      <Button variant="outline" @click="show = false">取消</Button>
      <Button variant="destructive" :disabled="checked.length === 0" @click="handleOk">清空</Button>
    </template>
  </Dialog>
</template>
