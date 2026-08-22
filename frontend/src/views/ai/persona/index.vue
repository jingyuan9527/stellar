<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue'
import {
  NCard, NSpace, NInput, NButton, NDataTable, NTag, NSwitch,
  NModal, NForm, NFormItem, NPopconfirm, NInputNumber, useMessage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules } from 'naive-ui'
import {
  listAllPersonas, createPersona, updatePersona, togglePersonaEnabled,
  deletePersona, resetPersona,
} from '@/api/chat'
import type { AiPersona } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useResponsiveColumns } from '@/composables/useResponsiveColumns'

const message = useMessage()
const isMobile = useIsMobile()

const loading = ref(false)
const loadError = ref(false)
const tableData = ref<AiPersona[]>([])



const allColumns: DataTableColumns<AiPersona> = [
  { title: 'ID', key: 'id', width: 70 },
  { title: '名称', key: 'name', width: 140 },
  { title: '描述', key: 'description', ellipsis: { tooltip: true } },
  {
    title: '系统提示词', key: 'systemPrompt', ellipsis: { tooltip: true },
    render: (row) => h('span', { style: 'color: var(--c-text-3); font-size: var(--fs-xs)' },
      row.systemPrompt.slice(0, 80) + (row.systemPrompt.length > 80 ? '...' : '')),
  },
  {
    title: '类型', key: 'builtIn', width: 80,
    render: (row) => row.builtIn === 1
      ? h(NTag, { size: 'small', type: 'info', bordered: false }, { default: () => '内置' })
      : h(NTag, { size: 'small', bordered: false }, { default: () => '自定义' }),
  },
  {
    title: '启用', key: 'enabled', width: 80,
    render: (row) => h(NSwitch, {
      value: row.enabled === 1,
      size: 'small',
      onUpdateValue: (v: boolean) => handleToggle(row, v ? 1 : 0),
    }),
  },
  { title: '排序', key: 'sortOrder', width: 70 },
  { title: '更新时间', key: 'updateTime', width: 160, render: (row) => formatTime(row.updateTime) },
  {
    title: '操作', key: 'actions', width: 220,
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

const columns = useResponsiveColumns(allColumns, new Set(['id', 'systemPrompt', 'sortOrder', 'updateTime']), isMobile)

async function loadData() {
  loading.value = true
  try {
    tableData.value = await listAllPersonas()
    loadError.value = false
  } catch {
    // 页面级错误占位 + 重试，替代静默失败
    loadError.value = true
  } finally {
    loading.value = false
  }
}

async function handleToggle(row: AiPersona, enabled: number) {
  try {
    await togglePersonaEnabled(row.id, enabled)
    row.enabled = enabled
  } catch {
    // 错误已由拦截器提示
  }
}

// ===== 新增/编辑 =====
const editShow = ref(false)
const editFormRef = ref<FormInst | null>(null)
const editRules: FormRules = {
  name: [{ required: true, whitespace: true, message: '请输入人设名称', trigger: ['blur', 'input'] }],
  systemPrompt: [{ required: true, whitespace: true, message: '请输入系统提示词', trigger: ['blur', 'input'] }],
}
const editing = ref<{
  id: number | null; name: string; systemPrompt: string
  description: string; sortOrder: number; enabled: number
} | null>(null)

function startAdd() {
  editing.value = {
    id: null, name: '', systemPrompt: '',
    description: '', sortOrder: 0, enabled: 1,
  }
  editShow.value = true
}

function startEdit(row: AiPersona) {
  editing.value = {
    id: row.id, name: row.name, systemPrompt: row.systemPrompt,
    description: row.description || '', sortOrder: row.sortOrder, enabled: row.enabled,
  }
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
      await updatePersona({
        id: editing.value.id,
        name: editing.value.name,
        systemPrompt: editing.value.systemPrompt,
        description: editing.value.description,
        sortOrder: editing.value.sortOrder,
        enabled: editing.value.enabled,
      })
    } else {
      await createPersona({
        name: editing.value.name,
        systemPrompt: editing.value.systemPrompt,
        description: editing.value.description,
        sortOrder: editing.value.sortOrder,
        enabled: editing.value.enabled,
      })
    }
    message.success('已保存')
    editShow.value = false
    loadData()
  } catch {
    // 接口错误已由拦截器提示，保留弹窗供修正重试
  }
}

async function handleDelete(id: number) {
  try {
    await deletePersona(id)
    message.success('已删除')
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

async function handleReset(id: number) {
  try {
    await resetPersona(id)
    message.success('已恢复默认')
    loadData()
  } catch {
    // 错误已由拦截器提示
  }
}

onMounted(loadData)
</script>

<template>
  <div class="persona-page">
    <NCard title="人设管理" :bordered="false">
      <template #header-extra>
        <NButton type="primary" @click="startAdd">新增人设</NButton>
      </template>
      <StateError v-if="loadError" @retry="loadData" />
      <NDataTable
        v-else
        :columns="columns"
        :data="tableData"
        :loading="loading"
        :row-key="(row: AiPersona) => row.id"
        :pagination="false"
        :scroll-x="1200"
        :bordered="false"
      >
        <template #empty>
          <BrandEmpty size="small" title="暂无人设" description="点击右上角「新增人设」创建第一个角色" show-action action-text="新增人设" @action="startAdd" />
        </template>
      </NDataTable>
    </NCard>

    <NModal
      v-model:show="editShow"
      preset="card"
      :title="editing?.id ? '编辑人设' : '新增人设'"
      :style="{ width: 'var(--modal-lg)', maxWidth: '90vw' }"
    >
      <NForm v-if="editing" ref="editFormRef" :model="editing" :rules="editRules" label-placement="left" label-width="90">
        <NFormItem label="名称" path="name">
          <NInput v-model:value="editing.name" placeholder="人设名称（如 程序员）" />
        </NFormItem>
        <NFormItem label="系统提示词" path="systemPrompt">
          <NInput
            v-model:value="editing.systemPrompt"
            type="textarea"
            :autosize="{ minRows: 6, maxRows: 16 }"
            placeholder="注入 LLM 的 system prompt，定义人设风格与角色"
          />
        </NFormItem>
        <NFormItem label="描述" path="description">
          <NInput v-model:value="editing.description" placeholder="人设说明（可选）" />
        </NFormItem>
        <NFormItem label="排序" path="sortOrder">
          <NInputNumber v-model:value="editing.sortOrder" :min="0" />
        </NFormItem>
        <NFormItem label="启用" path="enabled">
          <NSwitch :value="editing.enabled === 1" @update:value="(v: boolean) => editing!.enabled = v ? 1 : 0" />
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
.persona-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
