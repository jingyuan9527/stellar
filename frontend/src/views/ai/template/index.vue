<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NCard, NSpace, NInput, NSelect, NButton, NDataTable, NTag,
  NModal, NForm, NFormItem, NPopconfirm, useMessage,
} from 'naive-ui'
import type { DataTableColumns, SelectOption, FormInst, FormRules } from 'naive-ui'
import { getAiTemplatePage, createAiTemplate, updateAiTemplate, deleteAiTemplate, resetAiTemplate } from '@/api/ai'
import type { AiTemplate, AiTemplateQuery } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useResponsiveColumns } from '@/composables/useResponsiveColumns'

const message = useMessage()
const isMobile = useIsMobile()

const query = reactive<AiTemplateQuery>({
  name: '',
  platform: '',
  pageNum: 1,
  pageSize: 10,
})

const loading = ref(false)
const loadError = ref(false)
const tableData = ref<AiTemplate[]>([])
const total = ref(0)

const platformLabels: Record<string, string> = {
  bilibili: 'B站',
  douyin: '抖音',
  xiaohongshu: '小红书',
  custom: '自定义',
}

const platformOptions: SelectOption[] = Object.entries(platformLabels).map(([v, l]) => ({
  value: v,
  label: l,
}))



const allColumns: DataTableColumns<AiTemplate> = [
  { title: 'ID', key: 'id', width: 70 },
  { title: '名称', key: 'name', width: 140 },
  {
    title: '平台', key: 'platform', width: 90,
    render: (row) => h(NTag, { size: 'small', bordered: false }, { default: () => platformLabels[row.platform] || row.platform }),
  },
  {
    title: '提示词', key: 'prompt', ellipsis: { tooltip: true },
    render: (row) => h('span', { style: 'color: var(--c-text-3); font-size: var(--fs-xs)' }, row.prompt.slice(0, 80) + (row.prompt.length > 80 ? '...' : '')),
  },
  {
    title: '类型', key: 'builtIn', width: 70,
    render: (row) => row.builtIn === 1
      ? h(NTag, { size: 'small', type: 'info', bordered: false }, { default: () => '内置' })
      : h(NTag, { size: 'small', bordered: false }, { default: () => '自定义' }),
  },
  { title: '更新时间', key: 'updateTime', width: 160, render: (row) => formatTime(row.updateTime) },
  {
    title: '操作', key: 'actions', width: 200,
    render: (row) => h(NSpace, { size: 'small' }, {
      default: () => [
        h(NButton, { size: 'small', onClick: () => startEdit(row) }, { default: () => '编辑' }),
        row.builtIn === 1
          ? h(NPopconfirm, { onPositiveClick: () => handleReset(row.id) }, {
              trigger: () => h(NButton, { size: 'small' }, { default: () => '恢复默认' }),
              default: () => '恢复为默认？',
            })
          : h(NPopconfirm, { onPositiveClick: () => handleDelete(row.id) }, {
              trigger: () => h(NButton, { size: 'small', type: 'error' }, { default: () => '删除' }),
              default: () => '确认删除？',
            }),
      ],
    }),
  },
]

const columns = useResponsiveColumns(allColumns, new Set(['id', 'builtIn', 'updateTime']), isMobile)

async function loadData() {
  loading.value = true
  try {
    const res = await getAiTemplatePage(query)
    tableData.value = res.records
    total.value = res.total
    loadError.value = false
  } catch {
    // 页面级错误占位 + 重试，替代静默失败
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.pageNum = 1
  loadData()
}

function handlePageChange(page: number) {
  query.pageNum = page
  loadData()
}

// ===== 新增/编辑 =====
const editShow = ref(false)
const editFormRef = ref<FormInst | null>(null)
const editRules: FormRules = {
  name: [{ required: true, whitespace: true, message: '请输入模板名称', trigger: ['blur', 'input'] }],
  prompt: [{ required: true, whitespace: true, message: '请输入提示词', trigger: ['blur', 'input'] }],
}
const editing = ref<{ id: number | null; name: string; platform: string; prompt: string } | null>(null)

function startAdd() {
  editing.value = { id: null, name: '', platform: 'custom', prompt: '' }
  editShow.value = true
}

function startEdit(row: AiTemplate) {
  editing.value = { id: row.id, name: row.name, platform: row.platform, prompt: row.prompt }
  editShow.value = true
}

async function handleSave() {
  if (!editing.value) return
  try {
    await editFormRef.value?.validate()
  } catch {
    return
  }
  try {
    if (editing.value.id) {
      await updateAiTemplate(editing.value.id, {
        name: editing.value.name,
        platform: editing.value.platform,
        prompt: editing.value.prompt,
      })
    } else {
      await createAiTemplate({
        name: editing.value.name,
        platform: editing.value.platform,
        prompt: editing.value.prompt,
      })
    }
    message.success('已保存')
    editShow.value = false
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleDelete(id: number) {
  try {
    await deleteAiTemplate(id)
    message.success('已删除')
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleReset(id: number) {
  try {
    await resetAiTemplate(id)
    message.success('已恢复默认')
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

onMounted(loadData)
</script>

<template>
  <div class="ai-template-page">
    <NCard title="AI 模板管理" :bordered="false">
      <template #header-extra>
        <NButton type="primary" @click="startAdd">新增模板</NButton>
      </template>

      <NSpace align="center" :size="12" style="margin-bottom: 16px">
        <NInput
          v-model:value="query.name"
          placeholder="模板名称"
          clearable
          style="width: 200px"
          @keyup.enter="handleSearch"
        />
        <NSelect
          v-model:value="query.platform"
          :options="platformOptions"
          placeholder="平台"
          clearable
          style="width: 140px"
          @update:value="handleSearch"
        />
        <NButton @click="handleSearch">搜索</NButton>
      </NSpace>

      <StateError v-if="loadError" @retry="loadData" />
      <NDataTable
        v-else
        :columns="columns"
        :data="tableData"
        :loading="loading"
        :row-key="(row: AiTemplate) => row.id"
        :pagination="{
          page: query.pageNum,
          pageSize: query.pageSize,
          itemCount: total,
          showSizePicker: false,
          onChange: handlePageChange,
        }"
        :scroll-x="800"
        :bordered="false"
        remote
      >
        <template #empty>
          <BrandEmpty size="small" title="暂无模板" description="点击右上角「新增模板」创建文案模板" show-action action-text="新增模板" @action="startAdd" />
        </template>
      </NDataTable>
    </NCard>

    <NModal
      v-model:show="editShow"
      preset="card"
      :title="editing?.id ? '编辑模板' : '新增模板'"
      :style="{ width: 'var(--modal-lg)', maxWidth: '90vw' }"
    >
      <NForm v-if="editing" ref="editFormRef" :model="editing" :rules="editRules" label-placement="left" label-width="70">
        <NFormItem label="名称" path="name">
          <NInput v-model:value="editing.name" placeholder="模板名称" />
        </NFormItem>
        <NFormItem label="平台" path="platform">
          <NSelect v-model:value="editing.platform" :options="platformOptions" />
        </NFormItem>
        <NFormItem label="提示词" path="prompt">
          <NInput
            v-model:value="editing.prompt"
            type="textarea"
            :autosize="{ minRows: 8, maxRows: 16 }"
            placeholder="输入提示词，用 {{topic}} 作为主题占位符"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton @click="editShow = false">取消</NButton>
          <NButton type="primary" @click="handleSave">保存</NButton>
        </NSpace>
      </template>
    </NModal>
  </div>
</template>

<style scoped>
.ai-template-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
