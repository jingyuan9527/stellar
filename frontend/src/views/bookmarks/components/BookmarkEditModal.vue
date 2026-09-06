<script setup lang="ts">
// 书签新增/编辑弹窗：URL 抓取回填 + 可见性三态 + AI 简介开关。
// 表单状态自持，保存成功后由父页刷新列表与分类（saved 事件）。
import { computed, reactive, ref } from 'vue'
import { NAlert, NButton, NForm, NFormItem, NInput, NModal, NSelect, NSpace, NSwitch, useMessage } from 'naive-ui'
import type { FormInst, FormRules, SelectOption } from 'naive-ui'
import { createBookmark, updateBookmark, fetchBookmarkInfo } from '@/api/bookmarks'
import type { Bookmark, BookmarkCategory, BookmarkSave } from '@/types/api'
import { useSettingStore } from '@/store/setting'

const props = defineProps<{
  show: boolean
  /** null=新增，非 null=编辑该条 */
  editing: Bookmark | null
  categories: BookmarkCategory[]
  /** 新增时默认选中的分类（随当前左侧分类筛选），编辑时忽略 */
  defaultCategoryId?: number
}>()

const emit = defineEmits<{
  (e: 'update:show', v: boolean): void
  (e: 'saved'): void
}>()

const message = useMessage()
const settingStore = useSettingStore()

const saving = ref(false)
const formRef = ref<FormInst | null>(null)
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
const formRules: FormRules = {
  url: [{ required: true, message: '请输入网址', trigger: 'blur' }],
}
const fetchLoading = ref(false)
const fetchExists = ref(false)
// 新增时是否自动生成 AI 简介（关闭则后端跳过，仅健康检测）
const autoSummary = ref(true)

const categoryOptions = computed<SelectOption[]>(() => [
  { label: '未分类', value: -1 },
  ...props.categories.map((c) => ({ label: c.name, value: c.id })),
])

function openCreate() {
  Object.assign(form, {
    url: '', title: '', summary: '', note: '',
    categoryId: props.defaultCategoryId != null && props.defaultCategoryId !== -1 ? props.defaultCategoryId : undefined,
    isPublic: 0, isSecret: 0, isPinned: 0,
  })
  autoSummary.value = true
  fetchExists.value = false
}

function openEdit(b: Bookmark) {
  Object.assign(form, {
    url: b.url,
    title: b.title || '',
    summary: b.summary || '',
    note: b.note || '',
    categoryId: b.categoryId,
    isPublic: b.isPublic,
    isSecret: b.isSecret,
    isPinned: b.isPinned,
  })
  fetchExists.value = false
}

/** 打开时按 editing 预填（父页只切 show 与 editing） */
function onAfterEnter() {
  if (props.editing) openEdit(props.editing)
  else openCreate()
}

async function onUrlBlur() {
  if (!form.url.trim()) return
  fetchLoading.value = true
  try {
    const info = await fetchBookmarkInfo(form.url.trim())
    if (!form.title) form.title = info.title || ''
    fetchExists.value = info.exists
  } catch {
    // 抓取失败不阻塞，标题留空可手动填
  } finally {
    fetchLoading.value = false
  }
}

async function submit() {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  saving.value = true
  try {
    if (props.editing) {
      await updateBookmark(props.editing.id, { ...form })
      message.success('已保存')
    } else {
      await createBookmark({ ...form, skipAiSummary: !autoSummary.value })
      message.success('已添加')
    }
    emit('update:show', false)
    emit('saved')
  } finally {
    saving.value = false
  }
}

/** 可见性三态：公开/私有/密藏（密藏强制私有，后端兜底） */
function setVisibility(v: 'public' | 'private' | 'secret') {
  form.isSecret = v === 'secret' ? 1 : 0
  form.isPublic = v === 'public' ? 1 : 0
}
</script>

<template>
  <n-modal
    :show="show"
    preset="card"
    :title="editing ? '编辑书签' : '新增书签'"
    style="width: min(92vw, 560px)"
    @update:show="(v: boolean) => emit('update:show', v)"
    @after-enter="onAfterEnter"
  >
    <n-form ref="formRef" :model="form" :rules="formRules" label-placement="top">
      <n-form-item label="网址" path="url">
        <n-input
          v-model:value="form.url"
          placeholder="https://example.com"
          :loading="fetchLoading"
          @blur="onUrlBlur"
        />
      </n-form-item>
      <n-alert v-if="fetchExists" type="warning" :show-icon="false" class="exists-tip">
        该网址已收藏，保存可能被拒绝
      </n-alert>
      <n-form-item label="标题">
        <n-input v-model:value="form.title" placeholder="自动抓取，可手动修改" />
      </n-form-item>
      <n-form-item label="AI 简介">
        <n-input v-model:value="form.summary" type="textarea" :rows="2" placeholder="新增后自动生成，可手动编辑" />
      </n-form-item>
      <n-form-item v-if="!editing" label="AI 简介自动生成">
        <div class="ai-switch">
          <n-switch v-model:value="autoSummary" />
          <span class="ai-switch-tip">开启后新增书签自动生成 AI 简介；关闭仅保存 URL 与手动填写内容</span>
        </div>
      </n-form-item>
      <n-form-item label="备注">
        <n-input v-model:value="form.note" type="textarea" :rows="2" placeholder="可选，支持搜索" />
      </n-form-item>
      <n-form-item label="分类">
        <n-select v-model:value="form.categoryId" :options="categoryOptions" placeholder="未分类" clearable />
      </n-form-item>
      <n-form-item label="可见性">
        <n-space>
          <n-button
            size="small"
            :type="form.isSecret === 0 && form.isPublic === 1 ? 'success' : 'default'"
            secondary
            @click="setVisibility('public')"
          >公开</n-button>
          <n-button
            size="small"
            :type="form.isSecret === 0 && form.isPublic === 0 ? 'info' : 'default'"
            secondary
            @click="setVisibility('private')"
          >私有</n-button>
          <n-button
            v-if="settingStore.secretEnabled"
            size="small"
            :type="form.isSecret === 1 ? 'warning' : 'default'"
            secondary
            @click="setVisibility('secret')"
          >密藏</n-button>
        </n-space>
      </n-form-item>
      <n-form-item label="置顶">
        <n-switch v-model:value="form.isPinned" :checked-value="1" :unchecked-value="0" />
      </n-form-item>
    </n-form>
    <template #footer>
      <n-space justify="end">
        <n-button @click="emit('update:show', false)">取消</n-button>
        <n-button type="primary" :loading="saving" @click="submit">保存</n-button>
      </n-space>
    </template>
  </n-modal>
</template>

<style scoped>
.exists-tip { margin-bottom: var(--sp-3); }
.ai-switch { display: flex; align-items: center; gap: var(--sp-2); }
.ai-switch-tip { font-size: var(--fs-xs); color: var(--c-text-3); }
</style>
