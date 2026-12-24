<script setup lang="ts">
import { onMounted, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'
import { listAllPersonas, createPersona, updatePersona, togglePersonaEnabled, deletePersona, resetPersona } from '@/api/chat'
import type { AiPersona } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'

const isMobile = useIsMobile()
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<AiPersona[]>([])

async function loadData() {
  loading.value = true
  try { tableData.value = await listAllPersonas(); loadError.value = false } catch { loadError.value = true } finally { loading.value = false }
}
async function handleToggle(row: AiPersona, enabled: number) {
  try { await togglePersonaEnabled(row.id, enabled); row.enabled = enabled } catch { /* 拦截器负责提示 */ }
}

const editShow = ref(false)
const editing = ref<{ id: number | null; name: string; systemPrompt: string; description: string; sortOrder: number; enabled: number } | null>(null)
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
function startAdd() { editing.value = { id: null, name: '', systemPrompt: '', description: '', sortOrder: 0, enabled: 1 }; formError.value = ''; editShow.value = true }
function startEdit(row: AiPersona) { editing.value = { id: row.id, name: row.name, systemPrompt: row.systemPrompt, description: row.description || '', sortOrder: row.sortOrder, enabled: row.enabled }; formError.value = ''; editShow.value = true }
function validate() { if (!editing.value?.name.trim()) return '请输入人设名称'; if (!editing.value.systemPrompt.trim()) return '请输入系统提示词'; return '' }
async function handleSave() {
  if (!editing.value) return
  formError.value = validate(); if (formError.value) return
  try {
    if (editing.value.id) await updatePersona({ id: editing.value.id, name: editing.value.name, systemPrompt: editing.value.systemPrompt, description: editing.value.description, sortOrder: editing.value.sortOrder, enabled: editing.value.enabled })
    else await createPersona({ name: editing.value.name, systemPrompt: editing.value.systemPrompt, description: editing.value.description, sortOrder: editing.value.sortOrder, enabled: editing.value.enabled })
    window.$message?.success('已保存'); editShow.value = false; loadData()
  } catch { /* 拦截器负责提示 */ }
}
async function handleDelete(id: number) { try { await deletePersona(id); window.$message?.success('已删除'); loadData() } catch { /* 拦截器负责提示 */ } }
async function handleReset(id: number) { try { await resetPersona(id); window.$message?.success('已恢复默认'); loadData() } catch { /* 拦截器负责提示 */ } }

function confirmDelete(row: AiPersona) {
  askConfirm('删除人设', `删除人设「${row.name}」？此操作不可恢复。`, () => handleDelete(row.id))
}

function confirmReset(row: AiPersona) {
  askConfirm('恢复默认人设', `将「${row.name}」恢复为默认内容？`, () => handleReset(row.id))
}

onMounted(loadData)
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3"><div><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">人设管理</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">维护对话角色及注入模型的系统提示词。</p></div><Button @click="startAdd">新增人设</Button></header>
    <Card class="overflow-hidden">
      <ErrorState v-if="loadError" @retry="loadData" />
      <div v-else-if="loading" class="space-y-3 p-4"><div v-for="n in 5" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="tableData.length === 0" title="暂无人设" description="点击右上角「新增人设」创建第一个角色"><Button size="sm" @click="startAdd">新增人设</Button></Empty>
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto">
          <table class="w-full min-w-[980px] border-collapse text-left text-sm">
            <thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">名称</th><th class="px-4 py-3">描述</th><th class="px-4 py-3">系统提示词</th><th class="px-4 py-3">类型</th><th class="px-4 py-3">启用</th><th class="px-4 py-3">排序</th><th class="px-4 py-3">更新时间</th><th class="px-4 py-3 text-right">操作</th></tr></thead>
            <tbody><tr v-for="row in tableData" :key="row.id" class="border-t border-border"><td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td><td class="px-4 py-3 font-medium">{{ row.name }}</td><td class="max-w-40 truncate px-4 py-3 text-muted-foreground" :title="row.description ?? undefined">{{ row.description || '-' }}</td><td class="max-w-64 truncate px-4 py-3 text-xs text-muted-foreground" :title="row.systemPrompt">{{ row.systemPrompt }}</td><td class="px-4 py-3"><Badge :variant="row.builtIn === 1 ? 'default' : 'outline'">{{ row.builtIn === 1 ? '内置' : '自定义' }}</Badge></td><td class="px-4 py-3"><input type="checkbox" class="size-4 accent-primary" :checked="row.enabled === 1" :aria-label="'启用 ' + row.name" @change="handleToggle(row, ($event.target as HTMLInputElement).checked ? 1 : 0)" /></td><td class="px-4 py-3 text-muted-foreground">{{ row.sortOrder }}</td><td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.updateTime) }}</td><td class="px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" variant="ghost" @click="startEdit(row)">编辑</Button><Button v-if="row.builtIn === 1" size="sm" variant="ghost" @click="confirmReset(row)">恢复默认</Button><Button v-else size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></td></tr></tbody>
          </table>
        </div>
      <div v-else class="divide-y divide-border"><article v-for="row in tableData" :key="row.id" class="space-y-2 p-4"><div class="flex items-start justify-between gap-2"><h2 class="m-0 text-sm font-semibold">{{ row.name }}</h2><Badge :variant="row.builtIn === 1 ? 'default' : 'outline'">{{ row.builtIn === 1 ? '内置' : '自定义' }}</Badge></div><p class="m-0 text-sm text-muted-foreground">{{ row.description || '暂无描述' }}</p><label class="flex items-center gap-2 text-xs text-muted-foreground"><input type="checkbox" class="size-4 accent-primary" :checked="row.enabled === 1" @change="handleToggle(row, ($event.target as HTMLInputElement).checked ? 1 : 0)" />启用</label><div class="flex gap-1"><Button size="sm" variant="outline" @click="startEdit(row)">编辑</Button><Button v-if="row.builtIn === 1" size="sm" variant="ghost" @click="confirmReset(row)">恢复默认</Button><Button v-else size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></article></div>
      </div>
    </Card>

    <Dialog v-model:open="editShow" :title="editing?.id ? '编辑人设' : '新增人设'">
      <form v-if="editing" class="space-y-4" @submit.prevent="handleSave">
        <label class="block text-sm font-medium">名称<Input v-model="editing.name" class="mt-1.5" placeholder="人设名称（如 程序员）" /></label>
        <label class="block text-sm font-medium">系统提示词<Textarea v-model="editing.systemPrompt" class="mt-1.5" rows="7" placeholder="注入 LLM 的 system prompt，定义人设风格与角色" /></label>
        <label class="block text-sm font-medium">描述<Input v-model="editing.description" class="mt-1.5" placeholder="人设说明（可选）" /></label>
        <div class="grid grid-cols-2 gap-3"><label class="block text-sm font-medium">排序<Input v-model="editing.sortOrder" class="mt-1.5" type="number" min="0" /></label><label class="flex items-center gap-2 self-end pb-2 text-sm font-medium"><input v-model="editing.enabled" type="checkbox" :checked="editing.enabled === 1" class="size-4 accent-primary" @change="editing.enabled = ($event.target as HTMLInputElement).checked ? 1 : 0" />启用</label></div>
        <p v-if="formError" class="m-0 text-sm text-destructive" role="alert">{{ formError }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="editShow = false">取消</Button><Button type="submit">保存</Button></div>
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
