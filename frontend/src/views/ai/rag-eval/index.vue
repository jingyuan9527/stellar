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
import { pageRagEvalCases, createRagEvalCase, updateRagEvalCase, deleteRagEvalCase, runRagEval, getRagEvalRunResults, listRecentRagEvalRuns, pageRagFeedback, collectRagEvalDrafts, pageRagEvalDrafts, deleteRagEvalDraft, confirmRagEvalDrafts } from '@/api/rag'
import { listKnowledgeBases } from '@/api/chat'
import type { RagEvalCase, RagEvalCaseDraft, RagEvalResultRow, RagEvalRunVO, RagFeedbackVO, RagSource } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'

const isMobile = useIsMobile()
const loading = ref(false)
const loadError = ref(false)
const cases = ref<RagEvalCase[]>([])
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
const caseTotal = ref(0)
const casePagination = reactive({ page: 1, pageSize: 10, itemCount: 0 })
const kbOptions = ref<{ label: string; value: string }[]>([])
async function loadKbs() { try { const list = await listKnowledgeBases(); kbOptions.value = list.map((k) => ({ label: k.name, value: String(k.id) })) } catch { /* 拦截器负责提示 */ } }
async function loadCases() {
  loading.value = true
  try { const res = await pageRagEvalCases({ pageNum: casePagination.page, pageSize: casePagination.pageSize }); cases.value = res.records; casePagination.itemCount = res.total; caseTotal.value = res.total; loadError.value = false } catch { loadError.value = true } finally { loading.value = false }
}

const modalShow = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const formError = ref('')
const form = reactive({ query: '', kbId: '' as string, expectedSources: '', note: '' })
function rowToForm(row: RagEvalCase) {
  editingId.value = row.id; form.query = row.query; form.kbId = row.kbId ? String(row.kbId) : ''; form.note = row.note ?? ''
  let srcs: string[] = []
  try { srcs = JSON.parse(row.expectedSources || '[]') } catch { srcs = (row.expectedSources || '').split(',') }
  form.expectedSources = srcs.join('\n'); formError.value = ''; modalShow.value = true
}
function openCreate() { editingId.value = null; form.query = ''; form.kbId = ''; form.expectedSources = ''; form.note = ''; formError.value = ''; modalShow.value = true }
function parseSources(text: string) { return text.split(/[\n,，、]+/).map((s) => s.trim()).filter(Boolean) }
async function handleSaveCase() {
  formError.value = !form.query.trim() ? '请输入问题' : !form.expectedSources.trim() ? '请输入至少一个期望来源（如 memos:12）' : ''
  if (formError.value) return
  const expected = parseSources(form.expectedSources)
  if (!expected.length) { formError.value = '期望来源格式无效，请按每行一个 key 填写（如 memos:12）'; return }
  saving.value = true
  const data = { query: form.query.trim(), kbId: form.kbId ? Number(form.kbId) : null, expectedSources: expected, note: form.note || undefined }
  try { if (editingId.value) await updateRagEvalCase({ id: editingId.value, ...data }); else await createRagEvalCase(data); window.$message?.success('已保存'); modalShow.value = false; loadCases() } catch { /* 拦截器负责提示 */ } finally { saving.value = false }
}
async function handleDeleteCase(id: number) { try { await deleteRagEvalCase(id); window.$message?.success('已删除'); loadCases() } catch { /* 拦截器负责提示 */ } }
function expectedText(value: string) { return value.replace(/[\["\]]/g, '') }

const draftLoading = ref(false)
const drafts = ref<RagEvalCaseDraft[]>([])
const draftSelectedKeys = ref<number[]>([])
const collecting = ref(false)
const confirming = ref(false)
const draftPagination = reactive({ page: 1, pageSize: 10, itemCount: 0 })
const allDraftsSelected = computed(() => drafts.value.length > 0 && drafts.value.every((d) => draftSelectedKeys.value.includes(d.id)))
async function loadDrafts() { draftLoading.value = true; try { const res = await pageRagEvalDrafts({ pageNum: draftPagination.page, pageSize: draftPagination.pageSize }); drafts.value = res.records; draftPagination.itemCount = res.total } finally { draftLoading.value = false } }
function toggleDraft(id: number, checked: boolean) { draftSelectedKeys.value = checked ? [...new Set([...draftSelectedKeys.value, id])] : draftSelectedKeys.value.filter((x) => x !== id) }
function toggleAllDrafts() { draftSelectedKeys.value = allDraftsSelected.value ? [] : drafts.value.map((d) => d.id) }
async function handleCollect() { collecting.value = true; try { const added = await collectRagEvalDrafts(); window.$message?.success(added > 0 ? `已采集 ${added} 条候选用例` : '没有新的候选（点赞回答已全部采集过）'); loadDrafts() } finally { collecting.value = false } }
async function handleConfirmDrafts() { if (!draftSelectedKeys.value.length) return; confirming.value = true; try { const confirmed = await confirmRagEvalDrafts(draftSelectedKeys.value); window.$message?.success(`已入库 ${confirmed} 条，评估集已更新`); draftSelectedKeys.value = []; loadDrafts(); loadCases() } finally { confirming.value = false } }
async function handleDeleteDraft(id: number) { try { await deleteRagEvalDraft(id); window.$message?.success('已删除'); loadDrafts() } catch { /* 拦截器负责提示 */ } }

function confirmDeleteCase(row: RagEvalCase) {
  askConfirm('删除评估用例', `删除评估用例「${row.query}」？此操作不可恢复。`, () => handleDeleteCase(row.id))
}

function confirmDeleteDraft(row: RagEvalCaseDraft) {
  askConfirm('删除候选用例', `删除候选用例「${row.query}」？`, () => handleDeleteDraft(row.id))
}

const running = ref(false)
const fullMode = ref(false)
const runSummary = ref<RagEvalRunVO | null>(null)
const historyRuns = ref<string[]>([])
const selectedRunId = ref<string | undefined>(undefined)
const historyResults = ref<RagEvalResultRow[]>([])
const historyLoading = ref(false)
async function handleRun() { running.value = true; try { runSummary.value = await runRagEval(fullMode.value ? 'full' : 'retrieval'); window.$message?.success(`跑分完成（${runSummary.value.mode}）：通过 ${runSummary.value.passCount}/${runSummary.value.total}，平均召回 ${(runSummary.value.recallAvg * 100).toFixed(1)}%`); selectedRunId.value = runSummary.value.runId; loadHistoryRuns() } catch { /* 拦截器负责提示 */ } finally { running.value = false } }
async function loadHistoryRuns() { try { historyRuns.value = await listRecentRagEvalRuns(20); if (historyRuns.value.length > 0 && !selectedRunId.value) selectedRunId.value = historyRuns.value[0]; if (selectedRunId.value) loadRunResults(selectedRunId.value) } catch { /* 拦截器负责提示 */ } }
async function loadRunResults(runId: string) { historyLoading.value = true; try { historyResults.value = await getRagEvalRunResults(runId) } finally { historyLoading.value = false } }
function topHitsText(value: string | null) { try { const hits = (value ? JSON.parse(value) : []) as RagSource[]; return hits.length ? hits.map((x) => x.title || `${x.source}:${x.sourceKey}`).join(' / ') : '（无召回）' } catch { return value || '' } }

const fbLoading = ref(false)
const badCases = ref<RagFeedbackVO[]>([])
const fbPagination = reactive({ page: 1, pageSize: 10, itemCount: 0 })
async function loadFeedback() { fbLoading.value = true; try { const res = await pageRagFeedback({ value: -1, pageNum: fbPagination.page, pageSize: fbPagination.pageSize }); badCases.value = res.records; fbPagination.itemCount = res.total } finally { fbLoading.value = false } }

onMounted(() => { loadCases(); loadDrafts(); loadHistoryRuns(); loadFeedback(); loadKbs() })
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header class="flex flex-wrap items-end justify-between gap-3"><div><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">RAG 评估</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">用评估集守护检索质量，记录跑分并复盘不良反馈。</p></div><div class="flex flex-wrap items-center gap-2"><label class="flex items-center gap-2 text-sm text-muted-foreground"><input v-model="fullMode" type="checkbox" class="size-4 accent-primary" />完整管线</label><Button :disabled="running" @click="handleRun">{{ running ? '评估中…' : '运行评估' }}</Button><Button variant="outline" @click="openCreate">新增用例</Button></div></header>

    <Card class="overflow-hidden">
      <div class="border-b border-border p-4"><h2 class="m-0 text-base font-semibold">评估集（golden set）</h2><p class="m-0 mt-1 text-sm leading-6 text-muted-foreground">每条用例包含问题与期望来源 key（memos:noteId / kb:chunkId）。默认纯检索，秒级；勾选「完整管线」会调用 LLM，较慢但更接近线上行为。</p></div>
      <ErrorState v-if="loadError" @retry="loadCases" />
      <div v-else-if="loading" class="space-y-3 p-4"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="cases.length === 0" class="m-4" title="暂无评估用例" description="新增用例并跑分，守护检索质量防回归" />
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto"><table class="w-full min-w-[920px] border-collapse text-left text-sm"><thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">问题</th><th class="px-4 py-3">知识库</th><th class="px-4 py-3">期望来源</th><th class="px-4 py-3">备注</th><th class="px-4 py-3">创建时间</th><th class="px-4 py-3 text-right">操作</th></tr></thead><tbody><tr v-for="row in cases" :key="row.id" class="border-t border-border"><td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td><td class="max-w-xs px-4 py-3"><span class="line-clamp-2" :title="row.query">{{ row.query }}</span></td><td class="px-4 py-3"><Badge variant="secondary">{{ row.kbId ? `kb:${row.kbId}` : '仅备忘' }}</Badge></td><td class="max-w-44 truncate px-4 py-3"><Badge variant="success">{{ expectedText(row.expectedSources) }}</Badge></td><td class="max-w-40 truncate px-4 py-3 text-muted-foreground" :title="row.note ?? undefined">{{ row.note || '-' }}</td><td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td><td class="px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" variant="ghost" @click="rowToForm(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteCase(row)">删除</Button></div></td></tr></tbody></table></div>
        <div v-else class="divide-y divide-border"><article v-for="row in cases" :key="row.id" class="space-y-2 p-4"><h2 class="m-0 text-sm font-semibold">{{ row.query }}</h2><div class="flex flex-wrap gap-1.5"><Badge variant="secondary">{{ row.kbId ? `kb:${row.kbId}` : '仅备忘' }}</Badge><Badge variant="success">{{ expectedText(row.expectedSources) }}</Badge></div><p class="m-0 text-xs text-muted-foreground">{{ row.note || '暂无备注' }} · {{ formatTime(row.createTime) }}</p><div class="flex gap-1"><Button size="sm" variant="outline" @click="rowToForm(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteCase(row)">删除</Button></div></article></div>
        <div class="flex justify-end gap-2 border-t border-border p-3"><span class="self-center text-xs text-muted-foreground">第 {{ casePagination.page }} 页 · 共 {{ caseTotal }} 条</span><Button size="sm" variant="outline" :disabled="casePagination.page <= 1" @click="casePagination.page--; loadCases()">上一页</Button><Button size="sm" variant="outline" :disabled="casePagination.page >= Math.ceil(casePagination.itemCount / casePagination.pageSize)" @click="casePagination.page++; loadCases()">下一页</Button></div>
      </div>
    </Card>

    <Card class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-border p-4"><div><h2 class="m-0 text-base font-semibold">候选用例</h2><p class="m-0 mt-1 text-sm text-muted-foreground">从聊天点赞回答采集，勾选确认后转入评估集，重复采集自动去重。</p></div><div class="flex gap-2"><Button size="sm" variant="outline" :disabled="collecting" @click="handleCollect">{{ collecting ? '采集中…' : '一键采集' }}</Button><Button size="sm" :disabled="!draftSelectedKeys.length || confirming" @click="handleConfirmDrafts">{{ confirming ? '入库中…' : `确认入库${draftSelectedKeys.length ? `（${draftSelectedKeys.length}）` : ''}` }}</Button></div></div>
      <div v-if="draftLoading" class="space-y-3 p-4"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="drafts.length === 0" class="m-4" title="暂无候选用例" description="先去聊天里给满意的回答点「有用」，再回来一键采集" />
      <div v-else>
        <label class="flex items-center gap-2 border-b border-border px-4 py-2 text-xs text-muted-foreground"><input type="checkbox" class="size-4 accent-primary" :checked="allDraftsSelected" @change="toggleAllDrafts" />选择当前页全部候选用例</label>
        <div class="divide-y divide-border"><article v-for="row in drafts" :key="row.id" class="flex gap-3 p-4"><input type="checkbox" class="mt-1 size-4 shrink-0 accent-primary" :checked="draftSelectedKeys.includes(row.id)" @change="toggleDraft(row.id, ($event.target as HTMLInputElement).checked)" /><div class="min-w-0 flex-1 space-y-1.5"><h3 class="m-0 text-sm font-semibold">{{ row.query }}</h3><div class="flex flex-wrap gap-1.5"><Badge variant="secondary">{{ row.kbId ? `kb:${row.kbId}` : '待确认' }}</Badge><Badge variant="success">{{ expectedText(row.expectedSources) }}</Badge></div><p class="m-0 text-xs text-muted-foreground">{{ row.note || '暂无备注' }} · {{ formatTime(row.createTime) }}</p></div><Button size="sm" variant="ghost" class="self-start text-destructive" @click="confirmDeleteDraft(row)">删除</Button></article></div>
        <div class="flex justify-end gap-2 border-t border-border p-3"><Button size="sm" variant="outline" :disabled="draftPagination.page <= 1" @click="draftPagination.page--; loadDrafts()">上一页</Button><Button size="sm" variant="outline" :disabled="draftPagination.page >= Math.ceil(draftPagination.itemCount / draftPagination.pageSize)" @click="draftPagination.page++; loadDrafts()">下一页</Button></div>
      </div>
    </Card>

    <Card class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-border p-4"><div><h2 class="m-0 text-base font-semibold">跑分结果</h2><p class="m-0 mt-1 text-sm text-muted-foreground">按批次查看通过率、召回率与失败项。</p></div><Select v-model="selectedRunId" clearable class="w-56" placeholder="选择最近批次" :options="historyRuns.map((run) => ({ label: run, value: run }))" @update:model-value="(value) => { if (value) loadRunResults(value) }" /></div>
      <div v-if="runSummary" class="flex flex-wrap items-center gap-2 border-b border-border bg-muted/30 p-3 text-sm"><span class="text-muted-foreground">最新一次：</span><Badge variant="secondary">{{ runSummary.runId }}</Badge><Badge :variant="runSummary.mode === 'full' ? 'warning' : 'outline'">{{ runSummary.mode === 'full' ? '完整管线' : '纯检索' }}</Badge><Badge variant="success">通过 {{ runSummary.passCount }}/{{ runSummary.total }}</Badge><Badge variant="warning">平均召回 {{ (runSummary.recallAvg * 100).toFixed(1) }}%</Badge><Badge variant="destructive">失败 {{ runSummary.failCount }}</Badge></div>
      <div v-if="historyLoading" class="space-y-3 p-4"><div v-for="n in 3" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="historyResults.length === 0" class="m-4" title="暂无跑分结果" description="运行一次评估或选择一个历史批次查看结果" />
      <div v-else class="divide-y divide-border"><article v-for="row in historyResults" :key="row.id" class="space-y-2 p-4"><div class="flex flex-wrap items-center justify-between gap-2"><h3 class="m-0 text-sm font-semibold">{{ row.query }}</h3><div class="flex gap-1.5"><Badge :variant="row.mode === 'full' ? 'warning' : 'outline'">{{ row.mode === 'full' ? '完整管线' : '纯检索' }}</Badge><Badge :variant="row.pass === 1 ? 'success' : 'destructive'">{{ row.pass === 1 ? '命中' : '未命中' }}</Badge></div></div><p class="m-0 text-xs text-muted-foreground">召回率 {{ (row.recall * 100).toFixed(0) }}% · {{ formatTime(row.createTime) }}</p><p class="m-0 text-xs leading-5 text-muted-foreground">{{ topHitsText(row.topHits) }}</p></article></div>
    </Card>

    <Card class="overflow-hidden">
      <div class="border-b border-border p-4"><h2 class="m-0 text-base font-semibold">不良反馈</h2><p class="m-0 mt-1 text-sm text-muted-foreground">聊天里被点「没用」的回复，作为 bad case 复盘原料。</p></div>
      <div v-if="fbLoading" class="space-y-3 p-4"><div v-for="n in 3" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="badCases.length === 0" class="m-4" title="暂无不良反馈" description="聊天反馈点「没用」后会显示在这里" />
      <div v-else class="divide-y divide-border"><article v-for="row in badCases" :key="row.id" class="space-y-1.5 p-4"><p class="m-0 text-sm">{{ row.content || '(无文本)' }}</p><div class="flex flex-wrap gap-1.5"><Badge variant="secondary">消息 ID {{ row.messageId }}</Badge><Badge :variant="row.refs?.length ? 'default' : 'outline'">{{ row.refs?.length ? `${row.refs.length} 条 RAG 引用` : '无 RAG 引用' }}</Badge></div><p class="m-0 text-xs text-muted-foreground">{{ row.subjectType === 'account' ? '账号' : row.subjectId }} · {{ formatTime(row.createTime) }}</p></article></div>
      <div class="flex justify-end gap-2 border-t border-border p-3"><Button size="sm" variant="outline" :disabled="fbPagination.page <= 1" @click="fbPagination.page--; loadFeedback()">上一页</Button><Button size="sm" variant="outline" :disabled="fbPagination.page >= Math.ceil(fbPagination.itemCount / fbPagination.pageSize)" @click="fbPagination.page++; loadFeedback()">下一页</Button></div>
    </Card>

    <Dialog v-model:open="modalShow" :title="editingId ? '编辑评估用例' : '新增评估用例'">
      <form class="space-y-4" @submit.prevent="handleSaveCase"><label class="block text-sm font-medium">问题<Textarea v-model="form.query" class="mt-1.5" rows="3" placeholder="与线上相同的提问方式，如：上次记的图床方案是什么？" /></label><label class="block text-sm font-medium">知识库<Select v-model="form.kbId" clearable :options="kbOptions" class="mt-1.5" placeholder="不关联（仅备忘笔记源）" /></label><label class="block text-sm font-medium">期望来源<Textarea v-model="form.expectedSources" class="mt-1.5" rows="4" placeholder="每行一个来源 key：memos:12 / kb:3" /></label><label class="block text-sm font-medium">备注<Input v-model="form.note" class="mt-1.5" placeholder="为什么期望这些来源 / 问题背景" /></label><p v-if="formError" class="m-0 text-sm text-destructive" role="alert">{{ formError }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="modalShow = false">取消</Button><Button type="submit" :disabled="saving">{{ saving ? '保存中…' : '保存' }}</Button></div></form>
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
