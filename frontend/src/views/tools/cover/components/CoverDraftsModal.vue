<script setup lang="ts">
import { computed, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import Input from '@/components/ui/input/Input.vue'
import { useUIStore } from '../store/ui'
import { useCoverDraftsStore } from '../store/coverDrafts'
import { useCoverStore } from '../store/cover'
import { formatTime } from '@/utils/format'

const uiStore = useUIStore()
const draftsStore = useCoverDraftsStore()
const coverStore = useCoverStore()

const show = computed({
  get: () => uiStore.modal === 'drafts',
  set: (v) => (v ? uiStore.openModal('drafts') : uiStore.closeModal()),
})

const name = ref('')
const pendingDeleteId = ref<string | null>(null)
const pendingDeleteName = computed(
  () => draftsStore.drafts.find((draft) => draft.id === pendingDeleteId.value)?.name ?? '',
)

function handleSave() {
  const state = { ...coverStore.state, backgroundImage: '' }
  const finalName = name.value.trim() || `草稿 ${new Date().toLocaleString()}`
  draftsStore.saveDraft(finalName, state)
  name.value = ''
  window.$message?.success('已保存为草稿')
}

function handleLoad(id: string) {
  const d = draftsStore.drafts.find((x) => x.id === id)
  if (!d) return
  coverStore.update({ ...d.state, backgroundImage: '' })
  window.$message?.success('已加载草稿')
  uiStore.closeModal()
}

function handleRename(id: string, oldName: string) {
  const newName = window.prompt('重命名草稿', oldName)
  if (newName && newName.trim()) {
    draftsStore.renameDraft(id, newName.trim())
    window.$message?.success('已重命名')
  }
}

function requestDelete(id: string) {
  pendingDeleteId.value = id
}

function confirmDelete() {
  if (!pendingDeleteId.value) return
  draftsStore.deleteDraft(pendingDeleteId.value)
  pendingDeleteId.value = null
  window.$message?.success('已删除草稿')
}
</script>

<template>
  <Dialog
    v-model:open="show"
    title="封面草稿"
    description="保存当前封面为草稿，或加载已有草稿继续编辑。"
    class="max-w-xl"
  >
    <div class="flex flex-col gap-3 sm:flex-row">
      <Input v-model="name" placeholder="草稿名称" aria-label="草稿名称" @keyup.enter="handleSave" />
      <Button class="shrink-0" @click="handleSave">保存当前为草稿</Button>
    </div>
    <div v-if="draftsStore.drafts.length" class="max-h-80 overflow-y-auto rounded-md border border-solid border-border">
      <article
        v-for="d in draftsStore.drafts"
        :key="d.id"
        class="flex flex-col gap-3 border-b border-solid border-border p-3 last:border-b-0 sm:flex-row sm:items-center sm:justify-between"
      >
        <div class="min-w-0">
          <h3 class="truncate text-sm font-medium">{{ d.name }}</h3>
          <p class="mt-1 text-xs text-muted-foreground">{{ formatTime(d.savedAt) }}</p>
        </div>
        <div class="flex shrink-0 gap-1.5">
          <Button size="sm" @click="handleLoad(d.id)">加载</Button>
          <Button size="sm" variant="outline" @click="handleRename(d.id, d.name)">重命名</Button>
          <Button size="sm" variant="destructive" @click="requestDelete(d.id)">删除</Button>
        </div>
      </article>
    </div>
    <Empty v-else title="暂无草稿" description="设置一个名称，保存当前封面为第一条草稿。" />

    <template #footer>
      <Button variant="outline" @click="show = false">关闭</Button>
    </template>
  </Dialog>

  <Dialog
    :open="pendingDeleteId !== null"
    title="删除这份草稿？"
    :description="`「${pendingDeleteName}」将从本机草稿中移除，无法恢复。`"
    @update:open="(open) => { if (!open) pendingDeleteId = null }"
  >
    <template #footer>
      <Button variant="outline" @click="pendingDeleteId = null">取消</Button>
      <Button variant="destructive" @click="confirmDelete">删除草稿</Button>
    </template>
  </Dialog>
</template>
