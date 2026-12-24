<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'
import { pageAllMemories, updateMemory, deleteMemory, summarizeSession, createMemory, pageAllChatSessions } from '@/api/chat'
import { getUserList } from '@/api/user'
import { formatTime } from '@/utils/format'
import type { AiMemory, AiChatSessionAdmin, SysUser } from '@/types/api'
import { useIsMobile } from '@/composables/useBreakpoint'

const isMobile = useIsMobile()
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<AiMemory[]>([])
const pagination = reactive({ page: 1, pageSize: 10, itemCount: 0 })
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

async function loadData() {
  loading.value = true
  try {
    const res = await pageAllMemories({ pageNum: pagination.page, pageSize: pagination.pageSize })
    tableData.value = res.records
    pagination.itemCount = res.total
    loadError.value = false
  } catch { loadError.value = true } finally { loading.value = false }
}

const editShow = ref(false)
const editing = ref<{ id: number; content: string } | null>(null)
const editError = ref('')
function startEdit(row: AiMemory) { editing.value = { id: row.id, content: row.content }; editError.value = ''; editShow.value = true }
async function handleSave() {
  if (!editing.value) return
  if (!editing.value.content.trim()) { editError.value = '请输入记忆内容'; return }
  try { await updateMemory(editing.value.id, editing.value.content); window.$message?.success('已保存'); editShow.value = false; loadData() } catch { /* 拦截器负责提示 */ }
}
async function handleDelete(id: number) {
  try { await deleteMemory(id); window.$message?.success('已删除'); loadData() } catch { /* 拦截器负责提示 */ }
}

function confirmDelete(row: AiMemory) {
  askConfirm('删除记忆', '删除这条长期记忆？此操作不可恢复。', () => handleDelete(row.id))
}

const addShow = ref(false)
const users = ref<SysUser[]>([])
const addUser = ref<string | undefined>(undefined)
const addContent = ref('')
const adding = ref(false)
const addError = ref('')
const userOptions = () => users.value.map((u) => ({ value: String(u.id), label: u.nickname ? `${u.username}（${u.nickname}）` : u.username }))
async function loadUsers() { try { users.value = await getUserList() } catch { /* 拦截器负责提示 */ } }
function startAdd() { addUser.value = undefined; addContent.value = ''; addError.value = ''; addShow.value = true; if (!users.value.length) loadUsers() }
async function handleAdd() {
  if (!addUser.value) { addError.value = '请选择用户'; return }
  if (!addContent.value.trim()) { addError.value = '请输入记忆内容'; return }
  adding.value = true
  try { await createMemory({ userId: Number(addUser.value), content: addContent.value }); window.$message?.success('已新增'); addShow.value = false; loadData() } catch { /* 拦截器负责提示 */ } finally { adding.value = false }
}

const summarizeShow = ref(false)
const sessionLoading = ref(false)
const sessionList = ref<AiChatSessionAdmin[]>([])
const summarizingId = ref<number | null>(null)
const sessionPagination = reactive({ page: 1, pageSize: 10, itemCount: 0 })
async function loadSessions() {
  sessionLoading.value = true
  try { const res = await pageAllChatSessions({ pageNum: sessionPagination.page, pageSize: sessionPagination.pageSize }); sessionList.value = res.records; sessionPagination.itemCount = res.total } catch { /* 拦截器负责提示 */ } finally { sessionLoading.value = false }
}
function openSummarize() { summarizeShow.value = true; sessionPagination.page = 1; loadSessions() }
async function handleSummarize(sessionId: number) {
  summarizingId.value = sessionId
  try { const count = await summarizeSession(sessionId); window.$message?.success(`整理完成，新增 ${count} 条记忆`); loadData() } catch { /* 拦截器负责提示 */ } finally { summarizingId.value = null }
}

onMounted(() => { loadData(); loadUsers() })
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3">
      <div><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">长期记忆管理</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">定时任务每日 3 点自动整理近 7 天会话；这里也可手动维护记忆。</p></div>
      <div class="flex flex-wrap gap-2"><Button @click="startAdd">新增记忆</Button><Button variant="outline" @click="openSummarize">手动整理会话</Button><Button variant="ghost" @click="loadData">刷新</Button></div>
    </header>
    <Card class="overflow-hidden">
      <ErrorState v-if="loadError" @retry="loadData" />
      <div v-else-if="loading" class="space-y-3 p-4"><div v-for="n in 5" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="tableData.length === 0" title="暂无长期记忆" description="可手动新增，或选择会话由 LLM 整理生成" />
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto">
          <table class="w-full min-w-[850px] border-collapse text-left text-sm">
            <thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">内容</th><th class="px-4 py-3">用户</th><th class="px-4 py-3">来源会话</th><th class="px-4 py-3">创建时间</th><th class="px-4 py-3 text-right">操作</th></tr></thead>
            <tbody><tr v-for="row in tableData" :key="row.id" class="border-t border-border"><td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td><td class="max-w-md px-4 py-3" :title="row.content"><span class="line-clamp-2">{{ row.content }}</span></td><td class="px-4 py-3">{{ row.username || row.userId }}</td><td class="px-4 py-3 text-muted-foreground">{{ row.sourceSessionId ?? '-' }}</td><td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td><td class="px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" variant="ghost" @click="startEdit(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></td></tr></tbody>
          </table>
        </div>
        <div v-else class="divide-y divide-border"><article v-for="row in tableData" :key="row.id" class="space-y-2 p-4"><p class="m-0 whitespace-pre-wrap text-sm">{{ row.content }}</p><p class="m-0 text-xs text-muted-foreground">{{ row.username || row.userId }} · {{ formatTime(row.createTime) }}</p><div class="flex gap-1"><Button size="sm" variant="outline" @click="startEdit(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></article></div>
        <TablePagination :page="pagination.page" :page-size="pagination.pageSize" :total="pagination.itemCount" @page-change="(page: number) => { pagination.page = page; loadData() }" @size-change="(size: number) => { pagination.pageSize = size; pagination.page = 1; loadData() }" />
      </div>
    </Card>

    <Dialog v-model:open="editShow" title="编辑记忆">
      <form v-if="editing" class="space-y-3" @submit.prevent="handleSave"><label class="block text-sm font-medium">内容<Textarea v-model="editing.content" class="mt-1.5" rows="8" /></label><p v-if="editError" class="m-0 text-sm text-destructive" role="alert">{{ editError }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="editShow = false">取消</Button><Button type="submit">保存</Button></div></form>
    </Dialog>

    <Dialog v-model:open="addShow" title="新增长期记忆">
      <form class="space-y-3" @submit.prevent="handleAdd"><label class="block text-sm font-medium">用户<Select v-model="addUser" :options="userOptions()" class="mt-1.5" placeholder="选择用户" /></label><label class="block text-sm font-medium">内容<Textarea v-model="addContent" class="mt-1.5" rows="8" placeholder="输入记忆内容（对话时注入该用户的 system prompt）" /></label><p v-if="addError" class="m-0 text-sm text-destructive" role="alert">{{ addError }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="addShow = false">取消</Button><Button type="submit" :disabled="adding">{{ adding ? '保存中…' : '保存' }}</Button></div></form>
    </Dialog>

    <Dialog v-model:open="summarizeShow" title="选择会话整理为记忆" class="max-w-3xl">
      <p class="m-0 text-sm text-muted-foreground">选择会话点击「整理」，将调用 LLM 提取对话中的持久事实，存为该用户的长期记忆。</p>
      <div v-if="sessionLoading" class="space-y-2"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="sessionList.length === 0" title="暂无可整理会话" description="用户发起对话后可在这里整理为记忆" />
      <div v-else class="max-h-72 overflow-auto rounded-md border border-solid border-border">
        <div v-for="session in sessionList" :key="session.id" class="flex items-center justify-between gap-3 border-b border-border p-3 last:border-b-0"><div class="min-w-0"><p class="m-0 truncate text-sm font-medium">{{ session.title }}</p><p class="m-0 text-xs text-muted-foreground">{{ session.username || session.subjectId }} · {{ formatTime(session.updateTime) }}</p></div><Button size="sm" :disabled="summarizingId === session.id" @click="handleSummarize(session.id)">{{ summarizingId === session.id ? '整理中…' : '整理' }}</Button></div>
      </div>
      <div class="flex justify-end gap-2"><Button size="sm" variant="outline" :disabled="sessionPagination.page <= 1" @click="sessionPagination.page--; loadSessions()">上一页</Button><Button size="sm" variant="outline" :disabled="sessionPagination.page >= Math.ceil(sessionPagination.itemCount / sessionPagination.pageSize)" @click="sessionPagination.page++; loadSessions()">下一页</Button></div>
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
