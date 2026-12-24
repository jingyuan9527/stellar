<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Select from '@/components/ui/select/Select.vue'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'
import { getAiProviderList, createAiProvider, updateAiProvider, deleteAiProvider, toggleAiProviderEnabled, previewAiProviderModels, saveAiProviderModels, clearAiProviderModels, testAiProviderConnection, getAiModelList, createAiModel, updateAiModel, deleteAiModel, toggleAiModelEnabled, setAiModelDefault, deleteAiModelsBatch, toggleAiModelsBatch } from '@/api/ai'
import type { AiProvider, AiModel } from '@/types/api'
import { useIsMobile } from '@/composables/useBreakpoint'

const isMobile = useIsMobile()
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
const modelTypeOptions = [{ value: 'TEXT', label: '文本对话' }, { value: 'IMAGE', label: '图片生成' }, { value: 'AUDIO', label: '语音合成' }, { value: 'EMBEDDING', label: '向量嵌入' }, { value: 'VIDEO', label: '视频生成' }]
function typeLabel(type: string) { return modelTypeOptions.find((option) => option.value === type)?.label ?? type }

const providers = ref<AiProvider[]>([])
const providerLoading = ref(false)
const providerError = ref(false)
const selectedProviderId = ref<number | null>(null)
const selectedProvider = ref<AiProvider | null>(null)
async function loadProviders() {
  providerLoading.value = true
  try {
    providers.value = await getAiProviderList()
    providerError.value = false
    if (selectedProviderId.value === null && providers.value.length > 0) { selectedProviderId.value = providers.value[0].id; selectedProvider.value = providers.value[0] }
    else selectedProvider.value = providers.value.find((p) => p.id === selectedProviderId.value) ?? null
    if (selectedProvider.value) loadModels(selectedProvider.value.id)
  } catch { providerError.value = true } finally { providerLoading.value = false }
}
function selectProvider(row: AiProvider) { selectedProviderId.value = row.id; selectedProvider.value = row; loadModels(row.id) }
async function handleToggleProvider(id: number, enabled: number) { try { await toggleAiProviderEnabled(id, enabled); window.$message?.success(enabled === 1 ? '已启用' : '已禁用'); loadProviders() } catch { /* 拦截器负责提示 */ } }
async function handleDeleteProvider(id: number) { try { await deleteAiProvider(id); window.$message?.success('已删除供应商及其下模型'); if (selectedProviderId.value === id) { selectedProviderId.value = null; selectedProvider.value = null; models.value = [] }; loadProviders() } catch { /* 拦截器负责提示 */ } }
async function handleTestProvider(id: number) { try { await testAiProviderConnection(id); window.$message?.success('连通正常') } catch { /* 拦截器负责提示 */ } }

const fetchShow = ref(false)
const fetchProvider = ref<AiProvider | null>(null)
const fetchLoading = ref(false)
const fetchSaving = ref(false)
const fetchModels = ref<string[]>([])
const fetchKeyword = ref('')
const fetchChecked = ref<string[]>([])
const fetchFiltered = computed(() => { const kw = fetchKeyword.value.trim().toLowerCase(); const list = !kw ? fetchModels.value : fetchModels.value.filter((m) => m.toLowerCase().includes(kw)); return list.map((model) => ({ model })) })
const allFetchSelected = computed(() => fetchFiltered.value.length > 0 && fetchFiltered.value.every((row) => fetchChecked.value.includes(row.model)))
function toggleFetch(model: string, checked: boolean) { fetchChecked.value = checked ? [...new Set([...fetchChecked.value, model])] : fetchChecked.value.filter((m) => m !== model) }
function toggleFetchAll() { const names = fetchFiltered.value.map((r) => r.model); fetchChecked.value = allFetchSelected.value ? fetchChecked.value.filter((m) => !names.includes(m)) : [...new Set([...fetchChecked.value, ...names])] }
async function openFetchModal(provider: AiProvider) { fetchProvider.value = provider; fetchKeyword.value = ''; fetchModels.value = []; fetchChecked.value = []; fetchShow.value = true; await loadPreviewModels(provider.id) }
async function loadPreviewModels(id: number) { fetchLoading.value = true; try { const list = await previewAiProviderModels(id); fetchModels.value = list; fetchChecked.value = [...list] } catch { /* 拦截器负责提示 */ } finally { fetchLoading.value = false } }
function handleFetchSelectAll() { fetchChecked.value = fetchFiltered.value.map((r) => r.model) }
function handleFetchSelectNone() { fetchChecked.value = [] }
async function handleConfirmFetch() { if (!fetchProvider.value) return; fetchSaving.value = true; try { await saveAiProviderModels(fetchProvider.value.id, fetchChecked.value); window.$message?.success(`已保存 ${fetchChecked.value.length} 个模型（覆盖旧配置）`); fetchShow.value = false; const provider = providers.value.find((p) => p.id === fetchProvider.value!.id); if (provider) selectProvider(provider); else loadProviders() } catch { /* 拦截器负责提示 */ } finally { fetchSaving.value = false } }

const providerEditShow = ref(false)
const providerEditing = ref<{ id: number | null; name: string; endpoint: string; apiKey: string } | null>(null)
const providerErrorText = ref('')
function startAddProvider() { providerEditing.value = { id: null, name: '', endpoint: '', apiKey: '' }; providerErrorText.value = ''; providerEditShow.value = true }
function startEditProvider(row: AiProvider) { providerEditing.value = { id: row.id, name: row.name, endpoint: row.endpoint, apiKey: '' }; providerErrorText.value = ''; providerEditShow.value = true }
function validateProvider() { if (!providerEditing.value?.name.trim()) return '请输入供应商名称'; if (!providerEditing.value.endpoint.trim()) return '请输入接口地址'; if (!/^https?:\/\//.test(providerEditing.value.endpoint)) return '接口地址需以 http(s):// 开头'; return '' }
async function handleSaveProvider() { if (!providerEditing.value) return; providerErrorText.value = validateProvider(); if (providerErrorText.value) return; const payload = { name: providerEditing.value.name.trim(), endpoint: providerEditing.value.endpoint.trim(), apiKey: providerEditing.value.apiKey.trim() || undefined }; try { if (providerEditing.value.id) await updateAiProvider({ id: providerEditing.value.id, ...payload }); else await createAiProvider(payload); window.$message?.success('已保存'); providerEditShow.value = false; loadProviders() } catch { /* 拦截器负责提示 */ } }

const models = ref<AiModel[]>([])
const modelLoading = ref(false)
const modelError = ref(false)
async function loadModels(providerId: number) { modelLoading.value = true; try { models.value = await getAiModelList(providerId); modelError.value = false } catch { modelError.value = true } finally { modelLoading.value = false } }
async function handleToggleModel(id: number, enabled: number) { try { await toggleAiModelEnabled(id, enabled); window.$message?.success(enabled === 1 ? '已启用' : '已禁用'); if (selectedProviderId.value) loadModels(selectedProviderId.value) } catch { /* 拦截器负责提示 */ } }
async function handleSetDefault(id: number) { try { await setAiModelDefault(id); window.$message?.success('已设为默认'); if (selectedProviderId.value) loadModels(selectedProviderId.value) } catch { /* 拦截器负责提示 */ } }
async function handleDeleteModel(id: number) { try { await deleteAiModel(id); window.$message?.success('已删除'); if (selectedProviderId.value) loadModels(selectedProviderId.value) } catch { /* 拦截器负责提示 */ } }
const checkedModelIds = ref<number[]>([])
const allModelsSelected = computed(() => models.value.length > 0 && models.value.every((m) => checkedModelIds.value.includes(m.id)))
function toggleModel(id: number, checked: boolean) { checkedModelIds.value = checked ? [...new Set([...checkedModelIds.value, id])] : checkedModelIds.value.filter((x) => x !== id) }
function toggleAllModels() { checkedModelIds.value = allModelsSelected.value ? [] : models.value.map((m) => m.id) }
async function handleBatchToggleModel(enabled: number) { if (!checkedModelIds.value.length) return; try { await toggleAiModelsBatch(checkedModelIds.value, enabled); window.$message?.success(`已批量${enabled === 1 ? '启用' : '停用'} ${checkedModelIds.value.length} 个模型`); checkedModelIds.value = []; if (selectedProviderId.value) loadModels(selectedProviderId.value) } catch { /* 拦截器负责提示 */ } }
async function handleBatchDeleteModels() { if (!checkedModelIds.value.length) return; try { await deleteAiModelsBatch(checkedModelIds.value); window.$message?.success(`已批量删除 ${checkedModelIds.value.length} 个模型`); checkedModelIds.value = []; if (selectedProviderId.value) loadModels(selectedProviderId.value) } catch { /* 拦截器负责提示 */ } }
async function handleClearModels() { if (!selectedProviderId.value) return; try { await clearAiProviderModels(selectedProviderId.value); window.$message?.success('已清空该供应商全部模型'); checkedModelIds.value = []; loadModels(selectedProviderId.value); loadProviders() } catch { /* 拦截器负责提示 */ } }

function confirmDeleteProvider(row: AiProvider) {
  askConfirm('删除供应商', `删除供应商「${row.name}」将同时删除其下所有模型，确认继续？`, () => handleDeleteProvider(row.id))
}

function confirmDeleteModel(row: AiModel) {
  askConfirm('删除模型', `删除模型「${row.model}」？此操作不可恢复。`, () => handleDeleteModel(row.id))
}

function confirmBatchDeleteModels() {
  askConfirm('批量删除模型', `删除选中的 ${checkedModelIds.value.length} 个模型？此操作不可恢复。`, handleBatchDeleteModels)
}

function confirmClearModels() {
  if (!selectedProvider.value) return
  askConfirm('清空模型', `清空供应商「${selectedProvider.value.name}」下的全部模型？此操作不可恢复。`, handleClearModels)
}

const modelEditShow = ref(false)
const modelEditing = ref<{ id: number | null; providerId: number | null; model: string; modelType: string; isDefault: number } | null>(null)
const modelErrorText = ref('')
function startAddModel() { if (!selectedProviderId.value) { window.$message?.warning('请先选择供应商'); return }; modelEditing.value = { id: null, providerId: selectedProviderId.value, model: '', modelType: 'TEXT', isDefault: 0 }; modelErrorText.value = ''; modelEditShow.value = true }
function startEditModel(row: AiModel) { modelEditing.value = { id: row.id, providerId: row.providerId, model: row.model, modelType: row.modelType, isDefault: row.isDefault }; modelErrorText.value = ''; modelEditShow.value = true }
async function handleSaveModel() { if (!modelEditing.value) return; if (!modelEditing.value.model.trim()) { modelErrorText.value = '请输入模型名'; return }; const payload = { providerId: modelEditing.value.providerId ?? undefined, model: modelEditing.value.model.trim(), modelType: modelEditing.value.modelType, isDefault: modelEditing.value.isDefault }; try { if (modelEditing.value.id) await updateAiModel({ id: modelEditing.value.id, ...payload }); else await createAiModel({ providerId: selectedProviderId.value!, model: payload.model, modelType: payload.modelType, isDefault: payload.isDefault }); window.$message?.success('已保存'); modelEditShow.value = false; if (selectedProviderId.value) loadModels(selectedProviderId.value) } catch { /* 拦截器负责提示 */ } }

onMounted(loadProviders)
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">模型配置</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">管理 OpenAI 兼容供应商及其模型；API Key 保存于数据库并在返回前端时脱敏。</p></header>

    <Card class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-border p-4"><h2 class="m-0 text-base font-semibold">AI 供应商</h2><Button size="sm" @click="startAddProvider">新增供应商</Button></div>
      <ErrorState v-if="providerError" @retry="loadProviders" />
      <div v-else-if="providerLoading" class="space-y-3 p-4"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="providers.length === 0" class="m-4" title="暂无供应商" description="点击「新增供应商」配置 OpenAI 兼容接口" />
      <div v-else-if="!isMobile" class="overflow-x-auto"><table class="w-full min-w-[980px] border-collapse text-left text-sm"><thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">名称</th><th class="px-4 py-3">接口地址</th><th class="px-4 py-3">API Key</th><th class="px-4 py-3">启用</th><th class="px-4 py-3 text-right">操作</th></tr></thead><tbody><tr v-for="row in providers" :key="row.id" class="border-t border-border"><td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td><td class="px-4 py-3 font-medium">{{ row.name }}</td><td class="max-w-xs truncate px-4 py-3 text-muted-foreground" :title="row.endpoint">{{ row.endpoint }}</td><td class="px-4 py-3 text-muted-foreground">{{ row.apiKey || '—' }}</td><td class="px-4 py-3"><input type="checkbox" class="size-4 accent-primary" :checked="row.enabled === 1" :aria-label="'启用 ' + row.name" @change="handleToggleProvider(row.id, ($event.target as HTMLInputElement).checked ? 1 : 0)" /></td><td class="px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" :variant="row.id === selectedProviderId ? 'default' : 'outline'" @click="selectProvider(row)">模型</Button><Button size="sm" variant="ghost" @click="openFetchModal(row)">拉取</Button><Button size="sm" variant="ghost" @click="handleTestProvider(row.id)">测试</Button><Button size="sm" variant="ghost" @click="startEditProvider(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteProvider(row)">删除</Button></div></td></tr></tbody></table></div>
      <div v-else class="divide-y divide-border"><article v-for="row in providers" :key="row.id" class="space-y-2 p-4"><div class="flex items-start justify-between gap-2"><h3 class="m-0 text-sm font-semibold">{{ row.name }}</h3><label class="flex items-center gap-1 text-xs text-muted-foreground"><input type="checkbox" class="size-4 accent-primary" :checked="row.enabled === 1" @change="handleToggleProvider(row.id, ($event.target as HTMLInputElement).checked ? 1 : 0)" />启用</label></div><p class="m-0 break-all text-xs text-muted-foreground">{{ row.endpoint }}</p><div class="flex flex-wrap gap-1"><Button size="sm" :variant="row.id === selectedProviderId ? 'default' : 'outline'" @click="selectProvider(row)">模型</Button><Button size="sm" variant="ghost" @click="openFetchModal(row)">拉取</Button><Button size="sm" variant="ghost" @click="handleTestProvider(row.id)">测试</Button><Button size="sm" variant="ghost" @click="startEditProvider(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteProvider(row)">删除</Button></div></article></div>
    </Card>

    <Card class="overflow-hidden">
      <div class="flex flex-wrap items-center justify-between gap-3 border-b border-border p-4"><div><h2 class="m-0 text-base font-semibold">模型管理{{ selectedProvider ? ` · ${selectedProvider.name}` : '' }}</h2><p class="m-0 mt-1 text-sm text-muted-foreground">{{ selectedProvider ? '配置该供应商下可用模型及默认项。' : '先在上方选择一个供应商。' }}</p></div><div class="flex flex-wrap gap-2"><Button size="sm" variant="outline" :disabled="!selectedProvider" @click="confirmClearModels">清空</Button><Button size="sm" :disabled="!selectedProvider" @click="startAddModel">新增模型</Button></div></div>
      <div v-if="selectedProvider && checkedModelIds.length" class="flex flex-wrap items-center gap-2 border-b border-border bg-muted/30 p-3"><Badge variant="secondary">已选 {{ checkedModelIds.length }} 项</Badge><Button size="sm" variant="outline" @click="handleBatchToggleModel(1)">批量启用</Button><Button size="sm" variant="outline" @click="handleBatchToggleModel(0)">批量停用</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmBatchDeleteModels">批量删除</Button></div>
      <ErrorState v-if="modelError" @retry="selectedProvider && loadModels(selectedProvider.id)" />
      <div v-else-if="modelLoading" class="space-y-3 p-4"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="!selectedProvider" class="m-4" title="请选择供应商" description="选择一个供应商后查看其模型" />
      <Empty v-else-if="models.length === 0" class="m-4" title="暂无模型" description="可手动新增，或通过「拉取」从供应商获取模型" />
      <div v-else>
        <label class="flex items-center gap-2 border-b border-border px-4 py-2 text-xs text-muted-foreground"><input type="checkbox" class="size-4 accent-primary" :checked="allModelsSelected" @change="toggleAllModels" />选择当前供应商全部模型</label>
        <div class="divide-y divide-border"><article v-for="row in models" :key="row.id" class="flex items-start gap-3 p-4"><input type="checkbox" class="mt-1 size-4 shrink-0 accent-primary" :checked="checkedModelIds.includes(row.id)" @change="toggleModel(row.id, ($event.target as HTMLInputElement).checked)" /><div class="min-w-0 flex-1 space-y-1.5"><div class="flex flex-wrap items-center gap-2"><h3 class="m-0 text-sm font-semibold">{{ row.model }}</h3><Badge variant="outline">{{ typeLabel(row.modelType) }}</Badge><Badge v-if="row.isDefault === 1" variant="default">默认</Badge></div><label class="flex w-fit items-center gap-2 text-xs text-muted-foreground"><input type="checkbox" class="size-4 accent-primary" :checked="row.enabled === 1" @change="handleToggleModel(row.id, ($event.target as HTMLInputElement).checked ? 1 : 0)" />启用</label></div><div class="flex shrink-0 flex-wrap justify-end gap-1"><Button v-if="row.isDefault !== 1" size="sm" variant="ghost" @click="handleSetDefault(row.id)">设默认</Button><Button size="sm" variant="ghost" @click="startEditModel(row)">编辑</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDeleteModel(row)">删除</Button></div></article></div>
      </div>
    </Card>

    <Dialog v-model:open="providerEditShow" :title="providerEditing?.id ? '编辑供应商' : '新增供应商'">
      <form v-if="providerEditing" class="space-y-4" @submit.prevent="handleSaveProvider"><label class="block text-sm font-medium">名称<Input v-model="providerEditing.name" class="mt-1.5" placeholder="如 OpenAI / 通义千问" /></label><label class="block text-sm font-medium">接口地址<Input v-model="providerEditing.endpoint" class="mt-1.5" placeholder="https://api.openai.com" /></label><label class="block text-sm font-medium">API Key<Input v-model="providerEditing.apiKey" class="mt-1.5" type="password" autocomplete="off" :placeholder="providerEditing.id ? '留空保持不变' : '输入 API Key'" /></label><p v-if="providerErrorText" class="m-0 text-sm text-destructive" role="alert">{{ providerErrorText }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="providerEditShow = false">取消</Button><Button type="submit">保存</Button></div></form>
    </Dialog>

    <Dialog v-model:open="modelEditShow" :title="modelEditing?.id ? '编辑模型' : '新增模型'">
      <form v-if="modelEditing" class="space-y-4" @submit.prevent="handleSaveModel"><label class="block text-sm font-medium">模型名<Input v-model="modelEditing.model" class="mt-1.5" placeholder="如 gpt-4o-mini" /></label><label class="block text-sm font-medium">类型<Select v-model="modelEditing.modelType" :options="modelTypeOptions" class="mt-1.5" /></label><label class="flex items-center gap-2 text-sm font-medium"><input type="checkbox" class="size-4 accent-primary" :checked="modelEditing.isDefault === 1" @change="modelEditing.isDefault = ($event.target as HTMLInputElement).checked ? 1 : 0" />设为该类型默认</label><p v-if="modelErrorText" class="m-0 text-sm text-destructive" role="alert">{{ modelErrorText }}</p><div class="flex justify-end gap-2"><Button variant="outline" @click="modelEditShow = false">取消</Button><Button type="submit">保存</Button></div></form>
    </Dialog>

    <Dialog v-model:open="fetchShow" :title="`拉取模型${fetchProvider ? ` · ${fetchProvider.name}` : ''}`" class="max-w-2xl">
      <p v-if="fetchProvider && !fetchProvider.endpoint" class="m-0 text-sm text-warning">该供应商尚未配置接口地址。</p>
      <Input v-model="fetchKeyword" placeholder="筛选模型名" />
      <div v-if="fetchLoading" class="space-y-2"><div v-for="n in 4" :key="n" class="h-10 animate-pulse rounded bg-muted" /></div>
      <Empty v-else-if="fetchFiltered.length === 0" title="没有匹配模型" description="修改筛选条件或稍后重试" />
      <div v-else class="max-h-80 overflow-auto rounded-md border border-solid border-border"><label class="flex items-center gap-2 border-b border-border bg-muted/30 px-3 py-2 text-xs text-muted-foreground"><input type="checkbox" class="size-4 accent-primary" :checked="allFetchSelected" @change="toggleFetchAll" />选择当前筛选结果全部模型</label><label v-for="row in fetchFiltered" :key="row.model" class="flex cursor-pointer items-center gap-2 border-b border-border px-3 py-2 text-sm last:border-b-0"><input type="checkbox" class="size-4 accent-primary" :checked="fetchChecked.includes(row.model)" @change="toggleFetch(row.model, ($event.target as HTMLInputElement).checked)" /><span class="min-w-0 truncate">{{ row.model }}</span></label></div>
      <div class="flex flex-wrap items-center justify-between gap-2 text-xs text-muted-foreground"><span>远端共 {{ fetchModels.length }} 个 · 已选 {{ fetchChecked.length }} 个</span><div class="flex gap-1"><Button size="sm" variant="ghost" :disabled="!fetchFiltered.length" @click="handleFetchSelectAll">全选</Button><Button size="sm" variant="ghost" :disabled="!fetchChecked.length" @click="handleFetchSelectNone">清空选择</Button></div></div>
      <div class="flex justify-end gap-2"><Button variant="outline" @click="fetchShow = false">取消</Button><Button :disabled="fetchSaving" @click="handleConfirmFetch">{{ fetchSaving ? '保存中…' : '确认保存' }}</Button></div>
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
