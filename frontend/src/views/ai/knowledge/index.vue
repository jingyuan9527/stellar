<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NCard, NSpace, NButton, NDataTable, NTag, NModal, NForm, NFormItem,
  NInput, NSelect, NUpload, NPopconfirm, NAlert, NDropdown, NIcon, useMessage,
} from 'naive-ui'
import type { DataTableColumns, UploadCustomRequestOptions, FormInst, FormRules } from 'naive-ui'
import {
  listKnowledgeBases, createKnowledgeBase, updateKnowledgeBase, deleteKnowledgeBase,
  pageKnowledgeChunks, addKnowledgeDocument, uploadKnowledgeDocument,
  deleteKnowledgeChunk, rebuildKnowledgeBase, updateKnowledgeDocument, listKnowledgeSources,
} from '@/api/chat'
import { formatTime } from '@/utils/format'
import { getAiModelsByType } from '@/api/ai'
import type { AiKnowledgeBase, AiKnowledgeChunk, AiModel } from '@/types/api'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useResponsiveColumns } from '@/composables/useResponsiveColumns'
import { iconMap } from '@/utils/icons'

const message = useMessage()
const isMobile = useIsMobile()

// ===== 知识库列表 =====
const kbLoading = ref(false)
const kbError = ref(false)
const knowledgeBases = ref<AiKnowledgeBase[]>([])
const selectedKbId = ref<number | null>(null)
const selectedKb = ref<AiKnowledgeBase | null>(null)

// 向量化模型
const embeddingModels = ref<AiModel[]>([])
const embeddingOptions = () => embeddingModels.value.map((m) => ({
  value: m.id,
  label: m.providerName ? `${m.model} (${m.providerName})` : m.model,
}))



const allKbColumns: DataTableColumns<AiKnowledgeBase> = [
  { title: 'ID', key: 'id', width: 70 },
  { title: '名称', key: 'name', width: 160 },
  { title: '描述', key: 'description', ellipsis: { tooltip: true } },
  {
    title: '分块数', key: 'chunkCount', width: 90,
    render: (row) => h(NTag, { size: 'small', bordered: false }, { default: () => row.chunkCount }),
  },
  { title: '更新时间', key: 'updateTime', width: 160, render: (row) => formatTime(row.updateTime) },
  {
    // 主操作「查看分块」平铺，其余收进「更多」下拉；删除项 error 红字区分并走二次确认
    title: '操作', key: 'actions', width: 200, fixed: 'right',
    render: (row) => h(NSpace, { size: 'small' }, {
      default: () => [
        h(NButton, {
          size: 'small',
          type: selectedKbId.value === row.id ? 'primary' : 'default',
          onClick: () => selectKb(row),
        }, { default: () => '查看分块' }),
        h(NDropdown, {
          options: kbActionOptions,
          trigger: 'click',
          onSelect: (key: string) => handleKbAction(key, row),
        }, {
          default: () => h(NButton, { size: 'small' }, {
            default: () => '更多',
            icon: () => h(NIcon, null, { default: () => h(iconMap.ellipsis) }),
          }),
        }),
      ],
    }),
  },
]

const kbActionOptions = [
  { label: '编辑', key: 'edit' },
  { label: '重建索引', key: 'rebuild' },
  { label: '删除', key: 'delete', props: { style: { color: 'var(--c-error)' } as never } },
]

function handleKbAction(key: string, row: AiKnowledgeBase) {
  if (key === 'edit') {
    startEditKb(row)
    return
  }
  if (key === 'rebuild') {
    window.$dialog?.warning({
      title: '重建索引',
      content: `重新向量化「${row.name}」的全部分块？`,
      positiveText: '重建',
      negativeText: '取消',
      onPositiveClick: () => handleRebuild(row.id),
    })
    return
  }
  if (key === 'delete') {
    window.$dialog?.error({
      title: '删除知识库',
      content: `删除知识库「${row.name}」及其全部分块？此操作不可恢复。`,
      positiveText: '删除',
      negativeText: '取消',
      onPositiveClick: () => handleDeleteKb(row.id),
    })
  }
}

const kbColumns = useResponsiveColumns(allKbColumns, new Set(['id', 'updateTime']), isMobile)

async function loadKbs() {
  kbLoading.value = true
  try {
    knowledgeBases.value = await listKnowledgeBases()
    kbError.value = false
    if (selectedKbId.value) {
      selectedKb.value = knowledgeBases.value.find((k) => k.id === selectedKbId.value) || null
    }
  } catch {
    // 页面级错误占位 + 重试，替代静默失败
    kbError.value = true
  } finally {
    kbLoading.value = false
  }
}

async function loadEmbeddingModels() {
  try {
    embeddingModels.value = await getAiModelsByType('EMBEDDING')
  } catch {
    // 错误已由拦截器提示
  }
}

function selectKb(row: AiKnowledgeBase) {
  selectedKbId.value = row.id
  selectedKb.value = row
  chunkPagination.page = 1
  loadChunks()
}

async function handleRebuild(id: number) {
  try {
    await rebuildKnowledgeBase(id)
    message.success('索引重建完成')
    await loadKbs()
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleDeleteKb(id: number) {
  try {
    await deleteKnowledgeBase(id)
    message.success('已删除')
    if (selectedKbId.value === id) {
      selectedKbId.value = null
      selectedKb.value = null
      chunks.value = []
    }
    loadKbs()
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== KB 编辑 =====
const kbEditShow = ref(false)
const kbFormRef = ref<FormInst | null>(null)
const kbEditing = ref<{
  id: number | null; name: string; description: string; embeddingModelId: number | null
} | null>(null)

const kbRules: FormRules = {
  name: [{ required: true, message: '请输入知识库名称', trigger: ['blur', 'input'] }],
}

function startAddKb() {
  kbEditing.value = {
    id: null, name: '', description: '',
    embeddingModelId: embeddingModels.value.find((m) => m.isDefault === 1)?.id || null,
  }
  kbEditShow.value = true
}

function startEditKb(row: AiKnowledgeBase) {
  kbEditing.value = {
    id: row.id, name: row.name,
    description: row.description || '',
    embeddingModelId: row.embeddingModelId,
  }
  kbEditShow.value = true
}

async function handleSaveKb() {
  if (!kbEditing.value) return
  try {
    await kbFormRef.value?.validate()
  } catch {
    return
  }
  try {
    if (kbEditing.value.id) {
      await updateKnowledgeBase({
        id: kbEditing.value.id,
        name: kbEditing.value.name,
        description: kbEditing.value.description,
        embeddingModelId: kbEditing.value.embeddingModelId,
      })
    } else {
      await createKnowledgeBase({
        name: kbEditing.value.name,
        description: kbEditing.value.description,
        embeddingModelId: kbEditing.value.embeddingModelId,
      })
    }
    message.success('已保存')
    kbEditShow.value = false
    loadKbs()
  } catch {
    // 接口错误已由拦截器提示，保留弹窗供修正重试
  }
}

// ===== 分块 =====
const chunkLoading = ref(false)
const chunks = ref<AiKnowledgeChunk[]>([])
const chunkTotal = ref(0)
const chunkPagination = reactive({
  page: 1,
  pageSize: 10,
  itemCount: 0,
  onChange: (page: number) => { chunkPagination.page = page; loadChunks() },
})

const allChunkColumns: DataTableColumns<AiKnowledgeChunk> = [
  { title: '序号', key: 'chunkIndex', width: 70 },
  { title: '内容', key: 'chunkText', ellipsis: { tooltip: true } },
  { title: '来源', key: 'sourceName', width: 140, render: (row) => row.sourceName || '-' },
  { title: 'Token', key: 'tokenCount', width: 80 },
  {
    title: '操作', key: 'actions', width: 90, fixed: 'right',
    render: (row) => h(NPopconfirm, { onPositiveClick: () => handleDeleteChunk(row.id) }, {
      trigger: () => h(NButton, { size: 'small', type: 'error' }, { default: () => '删除' }),
      default: () => '删除该分块？',
    }),
  },
]

const mobileHiddenChunkKeys = new Set(['tokenCount'])
const chunkColumns = useResponsiveColumns(allChunkColumns, mobileHiddenChunkKeys, isMobile)

const chunkError = ref(false)

async function loadChunks() {
  if (!selectedKbId.value) return
  chunkLoading.value = true
  try {
    const res = await pageKnowledgeChunks(selectedKbId.value, {
      pageNum: chunkPagination.page,
      pageSize: chunkPagination.pageSize,
    })
    chunks.value = res.records
    chunkPagination.itemCount = res.total
    chunkError.value = false
  } catch {
    // 页面级错误占位 + 重试，替代静默失败
    chunkError.value = true
  } finally {
    chunkLoading.value = false
  }
}

async function handleDeleteChunk(id: number) {
  try {
    await deleteKnowledgeChunk(id)
    message.success('已删除')
    loadChunks()
    loadKbs()
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 添加文档 =====
const docShow = ref(false)
const docFormRef = ref<FormInst | null>(null)
const docText = ref('')
const docSource = ref('')
const docAdding = ref(false)

const docRules: FormRules = {
  text: [{ required: true, whitespace: true, message: '请输入文档内容', trigger: ['blur', 'input'] }],
}

async function handleAddDoc() {
  if (!selectedKbId.value) return
  try {
    await docFormRef.value?.validate()
  } catch {
    return
  }
  docAdding.value = true
  try {
    const count = await addKnowledgeDocument(selectedKbId.value, {
      text: docText.value,
      sourceName: docSource.value || undefined,
    })
    message.success(`已分块 ${count} 条`)
    docShow.value = false
    docText.value = ''
    docSource.value = ''
    loadChunks()
    loadKbs()
  } catch {
    // 接口错误已由拦截器提示，保留弹窗供修正重试
  } finally {
    docAdding.value = false
  }
}

async function handleUpload({ file }: UploadCustomRequestOptions) {
  if (!selectedKbId.value || !file.file) return
  try {
    const count = await uploadKnowledgeDocument(selectedKbId.value, file.file as File)
    message.success(`已分块 ${count} 条`)
    loadChunks()
    loadKbs()
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 更新文档 =====
const docUpdateShow = ref(false)
const docUpdateFormRef = ref<FormInst | null>(null)
const docUpdateSources = ref<string[]>([])
const docUpdateSource = ref<string | null>(null)
const docUpdateText = ref('')
const docUpdating = ref(false)

const docUpdateRules: FormRules = {
  source: [{ required: true, message: '请选择要更新的文档来源', trigger: ['blur', 'change'] }],
  text: [{ required: true, whitespace: true, message: '请输入新文档内容', trigger: ['blur', 'input'] }],
}

async function openUpdateDoc() {
  if (!selectedKbId.value) return
  try {
    docUpdateSources.value = await listKnowledgeSources(selectedKbId.value)
  } catch {
    // 错误已由拦截器提示
  }
  docUpdateSource.value = null
  docUpdateText.value = ''
  docUpdateShow.value = true
}

async function handleUpdateDoc() {
  if (!selectedKbId.value) return
  try {
    await docUpdateFormRef.value?.validate()
  } catch {
    return
  }
  if (!docUpdateSource.value) return
  docUpdating.value = true
  try {
    const count = await updateKnowledgeDocument(selectedKbId.value, {
      text: docUpdateText.value,
      sourceName: docUpdateSource.value,
    })
    message.success(`已替换为 ${count} 条新分块`)
    docUpdateShow.value = false
    loadChunks()
    loadKbs()
  } catch {
    // 接口错误已由拦截器提示，保留弹窗供修正重试
  } finally {
    docUpdating.value = false
  }
}

onMounted(() => {
  loadEmbeddingModels()
  loadKbs()
})
</script>

<template>
  <div class="knowledge-page">
    <NCard title="知识库管理" :bordered="false">
      <template #header-extra>
        <NButton type="primary" @click="startAddKb">新增知识库</NButton>
      </template>
      <NAlert v-if="embeddingModels.length === 0" type="warning" :bordered="false" style="margin-bottom: 12px">
        未配置 EMBEDDING 类型模型，请在 AI创作 → AI管理 → AI 配置 中添加并向量化。无配置时文档可分块入库但无法语义检索。
      </NAlert>
      <StateError v-if="kbError" @retry="loadKbs" />
      <NDataTable
        v-else
        :columns="kbColumns"
        :data="knowledgeBases"
        :loading="kbLoading"
        :row-key="(row: AiKnowledgeBase) => row.id"
        :pagination="false"
        :scroll-x="1100"
        :bordered="false"
      >
        <template #empty>
          <BrandEmpty
            size="small"
            title="还没有知识库"
            description="点击右上角「新增知识库」创建第一个知识库"
            show-action
            action-text="新增知识库"
            @action="startAddKb"
          />
        </template>
      </NDataTable>
    </NCard>

    <NCard v-if="selectedKb" :title="`分块管理：${selectedKb.name}`" :bordered="false">
      <template #header-extra>
        <NSpace>
          <NButton @click="openUpdateDoc">更新文档</NButton>
          <NButton @click="docShow = true">添加文档</NButton>
          <NUpload
            :show-file-list="false"
            :custom-request="handleUpload"
            accept=".txt,.md,.markdown"
          >
            <NButton>上传 txt/md</NButton>
          </NUpload>
        </NSpace>
      </template>
      <StateError v-if="chunkError" @retry="loadChunks" />
      <NDataTable
        v-else
        :columns="chunkColumns"
        :data="chunks"
        :loading="chunkLoading"
        :row-key="(row: AiKnowledgeChunk) => row.id"
        :pagination="chunkPagination"
        :scroll-x="700"
        remote
        :bordered="false"
      >
        <template #empty>
          <BrandEmpty size="small" title="暂无分块" description="通过「添加文档」或上传 txt/md 生成知识分块" />
        </template>
      </NDataTable>
    </NCard>

    <NModal
      v-model:show="kbEditShow"
      preset="card"
      :title="kbEditing?.id ? '编辑知识库' : '新增知识库'"
      :style="{ width: 'var(--modal-md)', maxWidth: '90vw' }"
    >
      <NForm v-if="kbEditing" ref="kbFormRef" :model="kbEditing" :rules="kbRules" label-placement="left" label-width="90">
        <NFormItem label="名称" path="name">
          <NInput v-model:value="kbEditing.name" placeholder="知识库名称" />
        </NFormItem>
        <NFormItem label="描述" path="description">
          <NInput v-model:value="kbEditing.description" type="textarea" :autosize="{ minRows: 2, maxRows: 4 }" />
        </NFormItem>
        <NFormItem label="向量化模型" path="embeddingModelId">
          <NSelect
            v-model:value="kbEditing.embeddingModelId"
            :options="embeddingOptions()"
            placeholder="默认用 EMBEDDING 类型默认模型"
            clearable
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="kbEditShow = false">取消</NButton>
          <NButton type="primary" @click="handleSaveKb">保存</NButton>
        </NSpace>
      </template>
    </NModal>

    <NModal
      v-model:show="docUpdateShow"
      preset="card"
      title="更新文档"
      :style="{ width: 'var(--modal-lg)', maxWidth: '90vw' }"
    >
      <NForm ref="docUpdateFormRef" :model="{ source: docUpdateSource, text: docUpdateText }" :rules="docUpdateRules" label-placement="left" label-width="90">
        <NFormItem label="来源名称" path="source">
          <NSelect
            v-model:value="docUpdateSource"
            :options="docUpdateSources.map((s) => ({ label: s, value: s }))"
            filterable
            placeholder="选择要替换的文档来源（替换其全部分块）"
          />
        </NFormItem>
        <NFormItem label="新文档内容" path="text">
          <NInput
            v-model:value="docUpdateText"
            type="textarea"
            :autosize="{ minRows: 10, maxRows: 20 }"
            placeholder="粘贴新内容，将删除该来源旧分块并重新分块 + 向量化"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="docUpdateShow = false">取消</NButton>
          <NButton type="primary" :loading="docUpdating" @click="handleUpdateDoc">替换分块</NButton>
        </NSpace>
      </template>
    </NModal>

    <NModal
      v-model:show="docShow"
      preset="card"
      title="添加文档"
      :style="{ width: 'var(--modal-lg)', maxWidth: '90vw' }"
    >
      <NForm ref="docFormRef" :model="{ text: docText, source: docSource }" :rules="docRules" label-placement="left" label-width="90">
        <NFormItem label="来源名称" path="source">
          <NInput v-model:value="docSource" placeholder="可选，如 文档名/章节" />
        </NFormItem>
        <NFormItem label="文档内容" path="text">
          <NInput
            v-model:value="docText"
            type="textarea"
            :autosize="{ minRows: 10, maxRows: 20 }"
            placeholder="粘贴纯文本，将按 500 字 + 50 重叠分块并向量化"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="docShow = false">取消</NButton>
          <NButton type="primary" :loading="docAdding" @click="handleAddDoc">分块入库</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.knowledge-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
