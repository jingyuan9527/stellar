<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Select from '@/components/ui/select/Select.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { createBookmarks } from '@/api/bookmarks'
import type { BookmarkBatchCreateResult, BookmarkCategory } from '@/types/api'

const props = defineProps<{
  show: boolean
  categories: BookmarkCategory[]
  defaultCategoryId?: number
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'created', result: BookmarkBatchCreateResult): void
}>()

const saving = ref(false)
const result = ref<BookmarkBatchCreateResult | null>(null)
const form = reactive({
  urls: '',
  categoryId: undefined as number | undefined,
  isPublic: 0,
  autoSummary: true,
})

const lineCount = computed(() => {
  if (!form.urls.trim()) return 0
  return form.urls.split(/\r?\n/).filter((line) => {
    const trimmed = line.trim()
    return trimmed && !trimmed.startsWith('#')
  }).length
})

const categoryOptions = computed(() => [
  { label: '未分类', value: '-1' },
  ...props.categories.map((c) => ({ label: c.name, value: String(c.id) })),
])

const categoryValue = computed({
  get: () => form.categoryId == null ? '' : String(form.categoryId),
  set: (value: string | undefined) => { form.categoryId = value ? Number(value) : undefined },
})

watch(() => props.show, (v) => {
  if (!v) return
  result.value = null
  Object.assign(form, {
    urls: '',
    categoryId: props.defaultCategoryId != null && props.defaultCategoryId !== -1 ? props.defaultCategoryId : undefined,
    isPublic: 0,
    autoSummary: true,
  })
})

async function submit() {
  if (!form.urls.trim()) {
    window.$message?.warning('请输入网址')
    return
  }
  if (lineCount.value > 50) {
    window.$message?.warning(`单批最多 50 条，当前 ${lineCount.value} 条`)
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
      window.$message?.success(`成功新增 ${res.inserted} 条，后台处理中`)
      emit('created', res)
    }
    if (res.failed.length > 0 && res.inserted > 0) {
      window.$message?.warning(`新增 ${res.inserted} 条，${res.failed.length} 条跳过`)
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Dialog :open="show" title="批量新增书签" class="max-w-2xl" @update:open="(v) => { if (v !== undefined) emit('update:show', v) }">
    <form class="grid gap-4" @submit.prevent="submit">
      <label class="grid gap-1.5 text-sm font-medium text-foreground">
        网址（一行一个）
        <Textarea v-model="form.urls" rows="8" placeholder="https://example.com&#10;&#10;# 空行与 # 开头的注释行会被跳过" />
        <span class="text-xs font-normal text-muted-foreground">已识别 {{ lineCount }} 条 / 上限 50；同批重复网址自动合并</span>
      </label>

      <div class="flex flex-wrap items-center gap-3">
        <Select v-model="categoryValue" :options="categoryOptions" placeholder="默认分类（未分类）" class="w-full sm:w-60" />
        <div class="flex gap-2">
          <Button size="sm" :variant="form.isPublic === 1 ? 'default' : 'outline'" @click="form.isPublic = 1">公开</Button>
          <Button size="sm" :variant="form.isPublic === 0 ? 'default' : 'outline'" @click="form.isPublic = 0">私有</Button>
        </div>
      </div>

      <label class="flex items-start gap-3 text-sm text-foreground">
        <input v-model="form.autoSummary" type="checkbox" class="mt-0.5 size-4 accent-primary" />
        <span>
          AI 简介自动生成
          <span class="mt-0.5 block text-xs text-muted-foreground">开启后逐条后台抓标题、检测链接并生成 AI 简介，可在卡片上看到进度</span>
        </span>
      </label>
    </form>

    <section v-if="result?.failed.length" class="rounded-md border border-solid border-warning/40 bg-warning/10 p-3 text-xs">
      <p class="m-0 font-medium text-warning">有 {{ result.failed.length }} 条未能新增：</p>
      <div v-for="(f, i) in result.failed" :key="i" class="mt-1 flex min-w-0 gap-2">
        <span class="min-w-0 flex-1 truncate text-muted-foreground" :title="f.line">{{ f.line }}</span>
        <span class="shrink-0 text-destructive">{{ f.reason }}</span>
      </div>
    </section>

    <template #footer>
      <Button variant="outline" @click="emit('update:show', false)">关闭</Button>
      <Button :disabled="saving" @click="submit">{{ saving ? '新增中…' : '新增' }}</Button>
    </template>
  </Dialog>
</template>
