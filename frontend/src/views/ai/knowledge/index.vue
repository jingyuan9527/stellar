<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import { listKnowledgeBases, createKnowledgeBase, updateKnowledgeBase, deleteKnowledgeBase, pageKnowledgeChunks, addKnowledgeDocument, uploadKnowledgeDocument, deleteKnowledgeChunk, rebuildKnowledgeBase, updateKnowledgeDocument, listKnowledgeSources } from '@/api/chat'
import { getAiModelsByType } from '@/api/ai'
import type { AiKnowledgeBase, AiKnowledgeChunk, AiModel } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'

const isMobile = useIsMobile()
const kbLoading = ref(false)
const kbError = ref(false)
const knowledgeBases = ref<AiKnowledgeBase[]>([])
const selectedKbId = ref<number | null>(null)
const selectedKb = ref<AiKnowledgeBase | null>(null)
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
const embeddingModels = ref<AiModel[]>([])
const embeddingOptions = () => embeddingModels.value.map((m) => ({ value: String(m.id), label: m.providerName ? `${m.model} (${m.providerName})` : m.model }))

async function loadEmbeddingModels() { try { embeddingModels.value = await getAiModelsByType('EMBEDDING') } catch { /* 拦截器负责提示 */ } }
async function loadKbs() {
  kbLoading.value = true
  try {
    knowledgeBases.value = await listKnowledgeBases()
    kbError.value = false
    if (selectedKbId.value) selectedKb.value = knowledgeBases.value.find((k) => k.id === selectedKbId.value) || null
  } catch { kbError.value = true } finally { kbLoading.value = false }
}
function selectKb(row: AiKnowledgeBase) { selectedKbId.value = row.id; selectedKb.value = row; chunkPagination.page = 1; loadChunks() }
async function handleRebuild(id: number) { try { await rebuildKnowledgeBase(id); window.$message?.success('索引重建完成'); await loadKbs() } catch { /* 拦截器负责提示 */ } }
async function handleDeleteKb(id: number) {
  try { await deleteKnowledgeBase(id); window.$message?.success('已删除'); if (selectedKbId.value === id) { selectedKbId.value = null; selectedKb.value = null; chunks.value = [] }; loadKbs() } catch { /* 拦截器负责提示 */ }
}

const kbEditShow = ref(false)
const kbEditing = ref<{ id: number | null; name: string; description: string; embeddingModelId: string } | null>(null)
const kbErrorText = ref('')
function startAddKb() { kbEditing.value = { id: null, name: '', description: '', embeddingModelId: embeddingModels.value.find((m) => m.isDefault === 1)?.id ? String(embeddingModels.value.find((m) => m.isDefault === 1)!.id) : '' }; kbErrorText.value = ''; kbEditShow.value = true }
function startEditKb(row: AiKnowledgeBase) { kbEditing.value = { id: row.id, name: row.name, description: row.description || '', embeddingModelId: row.embeddingModelId ? String(row.embeddingModelId) : '' }; kbErrorText.value = ''; kbEditShow.value = true }
async function handleSaveKb() {
  if (!kbEditing.value) return
  if (!kbEditing.value.name.trim()) { kbErrorText.value = '请输入知识库名称'; return }
  const data = { name: kbEditing.value.name, description: kbEditing.value.description, embeddingModelId: kbEditing.value.embeddingModelId ? Number(kbEditing.value.embeddingModelId) : null }
  try { if (kbEditing.value.id) await updateKnowledgeBase({ id: kbEditing.value.id, ...data }); else await createKnowledgeBase(data); window.$message?.success('已保存'); kbEditShow.value = false; loadKbs() } catch { /* 拦截器负责提示 */ }
}

const chunkLoading = ref(false)
const chunks = ref<AiKnowledgeChunk[]>([])
const chunkPagination = reactive({ page: 1, pageSize: 10, itemCount: 0 })
const chunkError = ref(false)
async function loadChunks() {
  if (!selectedKbId.value) return
  chunkLoading.value = true
  try { const res = await pageKnowledgeChunks(selectedKbId.value, { pageNum: chunkPagination.page, pageSize: chunkPagination.pageSize }); chunks.value = res.records; chunkPagination.itemCount = res.total; chunkError.value = false } catch { chunkError.value = true } finally { chunkLoading.value = false }
}
async function handleDeleteChunk(id: number) { try { await deleteKnowledgeChunk(id); window.$message?.success('已删除'); loadChunks(); loadKbs() } catch { /* 拦截器负责提示 */ } }

function confirmRebuild(row: AiKnowledgeBase) {
  askConfirm('重建索引', `重新向量化「${row.name}」的全部分块？`, () => handleRebuild(row.id))
}

function confirmDeleteKb(row: AiKnowledgeBase) {
  askConfirm('删除知识库', `删除知识库「${row.name}」及其全部分块？此操作不可恢复。`, () => handleDeleteKb(row.id))
}

function confirmDeleteChunk(row: AiKnowledgeChunk) {
  askConfirm('删除分块', `删除文档分块 #${row.chunkIndex}？此操作不可恢复。`, () => handleDeleteChunk(row.id))
}

const docShow = ref(false)
const docText = ref('')
const docSource = ref('')
const docAdding = ref(false)
const docError = ref('')
async function handleAddDoc() {
  if (!selectedKbId.value) return
  if (!docText.value.trim()) { docError.value = '请输入文档内容'; return }
  docAdding.value = true
  try { const count = await addKnowledgeDocument(selectedKbId.value, { text: docText.value, sourceName: docSource.value || undefined }); window.$message?.success(`已分块 ${count} 条`); docShow.value = false; docText.value = ''; docSource.value = ''; loadChunks(); loadKbs() } catch { /* 拦截器负责提示 */ } finally { docAdding.value = false }
}
async function handleUpload(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file || !selectedKbId.value) return
  try { const count = await uploadKnowledgeDocument(selectedKbId.value, file); window.$message?.success(`已分块 ${count} 条`); loadChunks(); loadKbs() } catch { /* 拦截器负责提示 */ } finally { input.value = '' }
}

const docUpdateShow = ref(false)
const docUpdateSources = ref<string[]>([])
const docUpdateSource = ref<string | undefined>(undefined)
const docUpdateText = ref('')
const docUpdating = ref(false)
const docUpdateError = ref('')
async function openUpdateDoc() {
  if (!selectedKbId.value) return
  try { docUpdateSources.value = await listKnowledgeSources(selectedKbId.value) } catch { /* 拦截器负责提示 */ }
  docUpdateSource.value = undefined; docUpdateText.value = ''; docUpdateError.value = ''; docUpdateShow.value = true
}
async function handleUpdateDoc() {
  if (!selectedKbId.value) return
  if (!docUpdateSource.value) { docUpdateError.value = '请选择要更新的文档来源'; return }
  if (!docUpdateText.value.trim()) { docUpdateError.value = '请输入新文档内容'; return }
  docUpdating.value = true
  try { const count = await updateKnowledgeDocument(selectedKbId.value, { text: docUpdateText.value, sourceName: docUpdateSource.value }); window.$message?.success(`已替换为 ${count} 条新分块`); docUpdateShow.value = false; loadChunks(); loadKbs() } catch { /* 拦截器负责提示 */ } finally { docUpdating.value = false }
}

onMounted(() => { loadEmbeddingModels(); loadKbs() })
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3"><div><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">知识库管理</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">维护知识库、文档分块与向量化模型。</p></div><Button @click="startAddKb">新增知识库</Button></header>
    <div v-if="embeddingModels.length === 0" class="rounded-md border border-warning/40 bg-warning/10 p-3 text-sm text-warning">暂无可用向量化模型，请先在模型配置中启用 Embedding 模型。</div>
    <Card class="overflow-hidden">
      <ErrorState v-if="kbError" @retry="loadKbs" />
      <div v-else-if="kbLoading" class="space-y-3 p-4"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="knowledgeBases.length === 0" title="暂无知识库" description="点击右上角「新增知识库」创建知识库" />
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto">
          <table class="w-full min-w-[760px] border-collapse text-left text-sm"><thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">名称</th><th class="px-4 py-3">描述</th><th class="px-4 py-3">分块数</th><th class="px-4 py-3">更新时间</th><th class="px-4 py-3 text-right">操作</th></tr></thead><tbody><tr v-for="row in knowledgeBases" :key="row.id" class="border-t border-border"><td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td><td class="px-4 py-3 font-medium">{{ row.name }}</td><td class="max-w-xs truncate px-4 py-3 text-muted-foreground" :title="row.description ?? undefined">{{ row.description || '-' }}</td><td class="px-4 py-3"><Badge variant="secondary">{{ row.chunkCount }}</Badge></td><td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.updateTime) }}</td><td class="px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" :variant="selectedKbId === row.id ? 'default' : 'outline'" @click="selectKb(row)">查看分块</Button><Button size="sm" variant="ghost" @click="startEditKb(row)">编辑</Button><Button size="sm" variant="ghost" @click="confirmRebuild(row)">重建索引</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteKb(row)">删除</Button></div></td></tr></tbody></table>
        </div>
        <div v-else class="divide-y divide-border"><article v-for="row in knowledgeBases" :key="row.id" class="space-y-3 p-5"><div class="flex items-center justify-between gap-2"><h2 class="m-0 text-base font-semibold">{{ row.name }}</h2><Badge variant="secondary">{{ row.chunkCount }} 分块</Badge></div><p class="m-0 text-sm leading-6 text-muted-foreground">{{ row.description || '暂无描述' }}</p><div class="flex flex-wrap gap-1"><Button size="sm" :variant="selectedKbId === row.id ? 'default' : 'outline'" @click="selectKb(row)">查看分块</Button><Button size="sm" variant="ghost" @click="startEditKb(row)">编辑</Button><Button size="sm" variant="ghost" @click="confirmRebuild(row)">重建索引</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteKb(row)">删除</Button></div></article></div>
      </div>
    </Card>

    <Card v-if="selectedKb" class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-border p-4"><div><h2 class="m-0 text-base font-semibold">分块管理：{{ selectedKb.name }}</h2><p class="m-0 mt-1 text-xs text-muted-foreground">共 {{ chunkPagination.itemCount }} 个分块</p></div><div class="flex flex-wrap gap-2"><Button size="sm" variant="outline" @click="openUpdateDoc">更新文档</Button><Button size="sm" variant="outline" @click="docShow = true">添加文档</Button><label class="inline-flex cursor-pointer items-center justify-center rounded-md border border-solid border-border px-3 py-1.5 text-xs font-medium hover:bg-muted"><input type="file" class="sr-only" accept=".txt,.md,text/plain,text/markdown" @change="handleUpload" />上传 txt/md</label><Button size="sm" variant="ghost" @click="loadChunks">刷新</Button></div></div>
      <ErrorState v-if="chunkError" @retry="loadChunks" />
      <div v-else-if="chunkLoading" class="space-y-3 p-4"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="chunks.length === 0" title="暂无分块" description="添加文档或上传 txt/md 后生成分块" />
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto"><table class="w-full min-w-[760px] border-collapse text-left text-sm"><thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">序号</th><th class="px-4 py-3">内容</th><th class="px-4 py-3">来源</th><th class="px-4 py-3">Token</th><th class="px-4 py-3 text-right">操作</th></tr></thead><tbody><tr v-for="row in chunks" :key="row.id" class="border-t border-border"><td class="px-4 py-3 text-muted-foreground">{{ row.chunkIndex }}</td><td class="max-w-lg px-4 py-3"><span class="line-clamp-2" :title="row.chunkText">{{ row.chunkText }}</span></td><td class="px-4 py-3 text-muted-foreground">{{ row.sourceName || '-' }}</td><td class="px-4 py-3 text-muted-foreground">{{ row.tokenCount }}</td><td class="px-4 py-3"><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteChunk(row)">删除</Button></td></tr></tbody></table></div>
        <div v-else class="divide-y divide-border"><article v-for="row in chunks" :key="row.id" class="space-y-2 p-4"><div class="flex justify-between gap-2 text-xs text-muted-foreground"><span>#{{ row.chunkIndex }}</span><span>{{ row.sourceName || '未命名来源' }}</span></div><p class="m-0 whitespace-pre-wrap text-sm">{{ row.chunkText }}</p><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteChunk(row)">删除</Button></article></div>
        <div class="flex items-center justify-end gap-2 border-t border-border p-3"><span class="text-xs text-muted-foreground">第 {{ chunkPagination.page }} 页</span><Button size="sm" variant="outline" :disabled="chunkPagination.page <= 1" @click="chunkPagination.page--; loadChunks()">上一页</Button><Button size="sm" variant="outline" :disabled="chunkPagination.page >= Math.ceil(chunkPagination.itemCount / chunkPagination.pageSize)" @click="chunkPagination.page++; loadChunks()">下一页</Button></div>
      </div>
    </Card>

    <Dialog v-model:open="kbEditShow" :title="kbEditing?.id ? '编辑知识库' : '新增知识库'">
      <form v-if="kbEditing" class="space-y-4" @submit.prevent="handleSaveKb"><label class="block text-sm font-medium">名称<Input v-model="kbEditing.name" class="mt-1.5" placeholder="知识库名称" /></label><label class="block text-sm font-medium">描述<Textarea v-model="kbEditing.description" class="mt-1.5" rows="3" /></label><label class="block text-sm font-medium">向量化模型<Select v-model="kbEditing.embeddingModelId" clearable :options="embeddingOptions()" class="mt-1.5" placeholder="默认用 EMBEDDING 类型默认模型" /></label><p v-if="kbErrorText" class="m-0 text-sm text-destructive" role="alert">{{ kbErrorText }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="kbEditShow = false">取消</Button><Button type="submit">保存</Button></div></form>
    </Dialog>

    <Dialog v-model:open="docShow" title="添加文档">
      <form class="space-y-4" @submit.prevent="handleAddDoc"><label class="block text-sm font-medium">来源名称<Input v-model="docSource" class="mt-1.5" placeholder="可选，如 文档名/章节" /></label><label class="block text-sm font-medium">文档内容<Textarea v-model="docText" class="mt-1.5" rows="8" /></label><p v-if="docError" class="m-0 text-sm text-destructive" role="alert">{{ docError }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="docShow = false">取消</Button><Button type="submit" :disabled="docAdding">{{ docAdding ? '入库中…' : '分块入库' }}</Button></div></form>
    </Dialog>

    <Dialog v-model:open="docUpdateShow" title="更新文档">
      <form class="space-y-4" @submit.prevent="handleUpdateDoc"><label class="block text-sm font-medium">来源名称<Select v-model="docUpdateSource" :options="docUpdateSources.map((source) => ({ label: source, value: source }))" class="mt-1.5" placeholder="选择要替换的文档来源" /></label><label class="block text-sm font-medium">新文档内容<Textarea v-model="docUpdateText" class="mt-1.5" rows="8" /></label><p v-if="docUpdateError" class="m-0 text-sm text-destructive" role="alert">{{ docUpdateError }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="docUpdateShow = false">取消</Button><Button type="submit" :disabled="docUpdating">{{ docUpdating ? '替换中…' : '替换分块' }}</Button></div></form>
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
