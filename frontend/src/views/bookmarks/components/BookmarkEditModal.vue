<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { createBookmark, fetchBookmarkInfo, updateBookmark } from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory, BookmarkSave } from '@/types/api'
import { useSettingStore } from '@/store/setting'

const props = defineProps<{
  show: boolean
  editing: Bookmark | null
  categories: BookmarkCategory[]
  defaultCategoryId?: number
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'saved'): void
}>()

const settingStore = useSettingStore()
const saving = ref(false)
const urlError = ref('')
const fetchLoading = ref(false)
const fetchExists = ref(false)
const autoSummary = ref(true)
const form = reactive<BookmarkSave>({
  url: '',
  title: '',
  summary: '',
  note: '',
  categoryId: undefined,
  isPublic: 0,
  isSecret: 0,
  isPinned: 0,
})

const categoryOptions = computed(() => [
  { label: '未分类', value: '-1' },
  ...props.categories.map((c) => ({ label: c.name, value: String(c.id) })),
])

const categoryValue = computed({
  get: () => form.categoryId == null ? '' : String(form.categoryId),
  set: (value: string | undefined) => {
    form.categoryId = value ? Number(value) : undefined
  },
})

watch(() => props.show, (open) => {
  if (!open) return
  urlError.value = ''
  fetchExists.value = false
  if (props.editing) {
    const b = props.editing
    Object.assign(form, {
      url: b.url, title: b.title || '', summary: b.summary || '', note: b.note || '',
      categoryId: b.categoryId, isPublic: b.isPublic, isSecret: b.isSecret, isPinned: b.isPinned,
    })
    return
  }
  Object.assign(form, {
    url: '', title: '', summary: '', note: '',
    categoryId: props.defaultCategoryId != null && props.defaultCategoryId !== -1 ? props.defaultCategoryId : undefined,
    isPublic: 0, isSecret: 0, isPinned: 0,
  })
  autoSummary.value = true
})

async function onUrlBlur() {
  if (!form.url.trim()) return
  fetchLoading.value = true
  try {
    const info = await fetchBookmarkInfo(form.url.trim())
    if (!form.title) form.title = info.title || ''
    fetchExists.value = info.exists
  } catch {
    // 抓取失败不阻塞，标题留空可手动填。
  } finally {
    fetchLoading.value = false
  }
}

async function submit() {
  urlError.value = form.url.trim() ? '' : '请输入网址'
  if (urlError.value) return
  saving.value = true
  try {
    if (props.editing) {
      await updateBookmark(props.editing.id, { ...form })
      window.$message?.success('已保存')
    } else {
      await createBookmark({ ...form, skipAiSummary: !autoSummary.value })
      window.$message?.success('已添加')
    }
    emit('update:show', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}

function setVisibility(v: 'public' | 'private' | 'secret') {
  form.isSecret = v === 'secret' ? 1 : 0
  form.isPublic = v === 'public' ? 1 : 0
}
</script>

<template>
  <Dialog
    :open="show"
    :title="editing ? '编辑书签' : '新增书签'"
    class="max-w-xl"
    @update:open="(v) => { if (v !== undefined) emit('update:show', v) }"
  >
    <form class="grid gap-4" @submit.prevent="submit">
      <label class="grid gap-1.5 text-sm font-medium text-foreground">
        网址
        <Input v-model="form.url" placeholder="https://example.com" :aria-invalid="!!urlError" @blur="onUrlBlur" />
        <span v-if="urlError" class="text-xs font-normal text-destructive">{{ urlError }}</span>
        <span v-else-if="fetchLoading" class="text-xs font-normal text-muted-foreground">正在读取网址信息…</span>
      </label>

      <p v-if="fetchExists" class="m-0 rounded-md border border-solid border-warning/40 bg-warning/10 px-3 py-2 text-xs text-warning">
        该网址已收藏，保存可能被拒绝
      </p>

      <label class="grid gap-1.5 text-sm font-medium text-foreground">
        标题
        <Input v-model="form.title" placeholder="自动抓取，可手动修改" />
      </label>
      <label class="grid gap-1.5 text-sm font-medium text-foreground">
        AI 简介
        <Textarea v-model="form.summary" rows="2" placeholder="新增后自动生成，可手动编辑" />
      </label>

      <label v-if="!editing" class="flex items-start gap-3 text-sm text-foreground">
        <input v-model="autoSummary" type="checkbox" class="mt-0.5 size-4 accent-primary" />
        <span>
          AI 简介自动生成
          <span class="mt-0.5 block text-xs text-muted-foreground">开启后新增书签自动生成 AI 简介；关闭仅保存 URL 与手动填写内容</span>
        </span>
      </label>

      <label class="grid gap-1.5 text-sm font-medium text-foreground">
        备注
        <Textarea v-model="form.note" rows="2" placeholder="可选，支持搜索" />
      </label>
      <label class="grid gap-1.5 text-sm font-medium text-foreground">
        分类
        <Select v-model="categoryValue" :options="categoryOptions" placeholder="未分类" />
      </label>

      <fieldset class="m-0 border-0 p-0">
        <legend class="mb-1.5 text-sm font-medium text-foreground">可见性</legend>
        <div class="flex flex-wrap gap-2">
          <Button size="sm" :variant="form.isSecret === 0 && form.isPublic === 1 ? 'default' : 'outline'" @click="setVisibility('public')">公开</Button>
          <Button size="sm" :variant="form.isSecret === 0 && form.isPublic === 0 ? 'default' : 'outline'" @click="setVisibility('private')">私有</Button>
          <Button v-if="settingStore.secretEnabled" size="sm" :variant="form.isSecret === 1 ? 'default' : 'outline'" @click="setVisibility('secret')">密藏</Button>
        </div>
      </fieldset>

      <label class="flex items-center gap-3 text-sm text-foreground">
        <input type="checkbox" :checked="form.isPinned === 1" class="size-4 accent-primary" @change="form.isPinned = ($event.target as HTMLInputElement).checked ? 1 : 0" />
        置顶
      </label>
    </form>
    <template #footer>
      <Button variant="outline" @click="emit('update:show', false)">取消</Button>
      <Button :disabled="saving" @click="submit">{{ saving ? '保存中…' : '保存' }}</Button>
    </template>
  </Dialog>
</template>
