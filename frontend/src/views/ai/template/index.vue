<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'
import { getAiTemplatePage, createAiTemplate, updateAiTemplate, deleteAiTemplate, resetAiTemplate } from '@/api/ai'
import type { AiTemplate, AiTemplateQuery } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'

const isMobile = useIsMobile()
const query = reactive<AiTemplateQuery>({ name: '', platform: '', pageNum: 1, pageSize: 10 })
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<AiTemplate[]>([])
const total = ref(0)

const platformLabels: Record<string, string> = { bilibili: 'B站', douyin: '抖音', xiaohongshu: '小红书', custom: '自定义' }
const platformOptions = Object.entries(platformLabels).map(([value, label]) => ({ value, label }))
const selectedPlatform = computed({
  get: () => query.platform || undefined,
  set: (value?: string) => { query.platform = value ?? '' },
})

async function loadData() {
  loading.value = true
  try {
    const res = await getAiTemplatePage(query)
    tableData.value = res.records
    total.value = res.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function handleSearch() { query.pageNum = 1; loadData() }
function handlePageChange(page: number) { query.pageNum = page; loadData() }

const editShow = ref(false)
const editing = ref<{ id: number | null; name: string; platform: string; prompt: string } | null>(null)
const formError = ref('')
const confirmOpen = ref(false)
const confirmTitle = ref('')
const confirmDescription = ref('')
const confirmAction = ref<(() => Promise<void>) | null>(null)

function askConfirm(title: string, description: string, action: () => Promise<void>) {
  confirmTitle.value = title
  confirmDescription.value = description
  confirmAction.value = action
  confirmOpen.value = true
}

async function executeConfirm() {
  const action = confirmAction.value
  confirmAction.value = null
  if (action) await action()
}

function startAdd() { editing.value = { id: null, name: '', platform: 'custom', prompt: '' }; formError.value = ''; editShow.value = true }
function startEdit(row: AiTemplate) { editing.value = { id: row.id, name: row.name, platform: row.platform, prompt: row.prompt }; formError.value = ''; editShow.value = true }

function validateForm() {
  if (!editing.value?.name.trim()) return '请输入模板名称'
  if (!editing.value.prompt.trim()) return '请输入提示词'
  return ''
}

async function handleSave() {
  if (!editing.value) return
  formError.value = validateForm()
  if (formError.value) return
  try {
    if (editing.value.id) await updateAiTemplate(editing.value.id, { name: editing.value.name, platform: editing.value.platform, prompt: editing.value.prompt })
    else await createAiTemplate({ name: editing.value.name, platform: editing.value.platform, prompt: editing.value.prompt })
    window.$message?.success('已保存')
    editShow.value = false
    loadData()
  } catch {
    // 接口拦截器负责即时错误反馈。
  }
}

async function handleDelete(id: number) {
  try { await deleteAiTemplate(id); window.$message?.success('已删除'); loadData() } catch { /* 拦截器负责提示 */ }
}
async function handleReset(id: number) {
  try { await resetAiTemplate(id); window.$message?.success('已恢复默认'); loadData() } catch { /* 拦截器负责提示 */ }
}

function confirmDelete(row: AiTemplate) {
  askConfirm('删除模板', `删除模板「${row.name}」？此操作不可恢复。`, () => handleDelete(row.id))
}

function confirmReset(row: AiTemplate) {
  askConfirm('恢复默认模板', `将「${row.name}」恢复为系统默认内容？`, () => handleReset(row.id))
}

onMounted(loadData)
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div>
        <h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">AI 模板管理</h1>
        <p class="m-0 mt-1 text-sm text-muted-foreground">维护文案创作使用的提示词模板。</p>
      </div>
      <Button @click="startAdd">新增模板</Button>
    </header>

    <Card class="p-4">
      <form class="flex flex-wrap items-center gap-2" @submit.prevent="handleSearch">
        <Input v-model="query.name" class="w-full sm:w-52" placeholder="模板名称" aria-label="模板名称" @keyup.enter="handleSearch" />
        <Select v-model="selectedPlatform" :options="platformOptions" clearable class="w-full sm:w-36" placeholder="全部平台" />
        <Button variant="outline" type="submit">搜索</Button>
      </form>
    </Card>

    <Card class="overflow-hidden">
      <ErrorState v-if="loadError" @retry="loadData" />
      <div v-else-if="loading" class="flex flex-col gap-3 p-4" aria-label="加载中">
        <div v-for="n in 5" :key="n" class="h-9 animate-pulse rounded-md bg-muted" />
      </div>
      <Empty v-else-if="tableData.length === 0" title="暂无模板" description="点击右上角「新增模板」创建文案模板">
        <Button size="sm" @click="startAdd">新增模板</Button>
      </Empty>
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto">
          <table class="w-full min-w-[760px] border-collapse text-left text-sm">
            <thead class="bg-muted/50 text-xs text-muted-foreground">
              <tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">名称</th><th class="px-4 py-3">平台</th><th class="px-4 py-3">提示词</th><th class="px-4 py-3">类型</th><th class="px-4 py-3">更新时间</th><th class="px-4 py-3 text-right">操作</th></tr>
            </thead>
            <tbody>
              <tr v-for="row in tableData" :key="row.id" class="border-t border-border">
                <td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td>
                <td class="px-4 py-3 font-medium">{{ row.name }}</td>
                <td class="px-4 py-3"><Badge variant="secondary">{{ platformLabels[row.platform] || row.platform }}</Badge></td>
                <td class="max-w-xs truncate px-4 py-3 text-xs text-muted-foreground" :title="row.prompt">{{ row.prompt }}</td>
                <td class="px-4 py-3"><Badge :variant="row.builtIn === 1 ? 'default' : 'outline'">{{ row.builtIn === 1 ? '内置' : '自定义' }}</Badge></td>
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.updateTime) }}</td>
                <td class="whitespace-nowrap px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" variant="ghost" @click="startEdit(row)">编辑</Button><Button v-if="row.builtIn === 1" size="sm" variant="ghost" @click="confirmReset(row)">恢复默认</Button><Button v-else size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="divide-y divide-border">
          <article v-for="row in tableData" :key="row.id" class="space-y-2 p-4">
            <div class="flex items-start justify-between gap-3"><div><h2 class="m-0 text-sm font-semibold">{{ row.name }}</h2><p class="m-0 mt-1 text-xs text-muted-foreground">{{ platformLabels[row.platform] || row.platform }} · {{ formatTime(row.updateTime) }}</p></div><Badge :variant="row.builtIn === 1 ? 'default' : 'outline'">{{ row.builtIn === 1 ? '内置' : '自定义' }}</Badge></div>
            <p class="m-0 line-clamp-2 text-sm text-muted-foreground">{{ row.prompt }}</p>
            <div class="flex gap-1"><Button size="sm" variant="outline" @click="startEdit(row)">编辑</Button><Button v-if="row.builtIn === 1" size="sm" variant="ghost" @click="confirmReset(row)">恢复默认</Button><Button v-else size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div>
          </article>
        </div>
        <div class="flex items-center justify-between border-t border-border px-4 py-3 text-sm">
          <span class="text-muted-foreground">共 {{ total }} 条</span>
          <div class="flex items-center gap-2"><Button size="sm" variant="outline" :disabled="query.pageNum <= 1" @click="handlePageChange(query.pageNum - 1)">上一页</Button><span class="text-xs text-muted-foreground">{{ query.pageNum }} / {{ Math.max(1, Math.ceil(total / query.pageSize)) }}</span><Button size="sm" variant="outline" :disabled="query.pageNum >= Math.ceil(total / query.pageSize)" @click="handlePageChange(query.pageNum + 1)">下一页</Button></div>
        </div>
      </div>
    </Card>

    <Dialog v-model:open="editShow" :title="editing?.id ? '编辑模板' : '新增模板'">
      <form v-if="editing" class="space-y-4" @submit.prevent="handleSave">
        <label class="block text-sm font-medium">名称<Input v-model="editing.name" class="mt-1.5" placeholder="模板名称" /></label>
        <label class="block text-sm font-medium">平台<Select v-model="editing.platform" :options="platformOptions" class="mt-1.5" /></label>
        <label class="block text-sm font-medium">提示词<Textarea v-model="editing.prompt" class="mt-1.5" rows="8" placeholder="输入提示词，用 {{topic}} 作为主题占位符" /></label>
        <p v-if="formError" class="m-0 text-sm text-destructive" role="alert">{{ formError }}</p>
        <div class="flex justify-end gap-2"><Button variant="outline" @click="editShow = false">取消</Button><Button type="submit">保存</Button></div>
      </form>
    </Dialog>
    <AiConfirmDialog
      v-model:open="confirmOpen"
      :title="confirmTitle"
      :description="confirmDescription"
      confirm-text="确认"
      destructive
      @confirm="executeConfirm"
    />
  </div>
</template>
