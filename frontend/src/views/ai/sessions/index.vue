<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import TablePagination from '@/components/ui/table/TablePagination.vue'
import { pageAllChatSessions, getChatMessagesAdmin, deleteChatSessionAdmin } from '@/api/chat'
import type { AiChatSessionAdmin, AiChatMessage } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import AiConfirmDialog from '../components/AiConfirmDialog.vue'

const isMobile = useIsMobile()
const loading = ref(false)
const loadError = ref(false)
const tableData = ref<AiChatSessionAdmin[]>([])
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
    const res = await pageAllChatSessions({ pageNum: pagination.page, pageSize: pagination.pageSize })
    tableData.value = res.records
    pagination.itemCount = res.total
    loadError.value = false
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function changePage(page: number) { pagination.page = page; loadData() }
function changeSize(size: number) { pagination.pageSize = size; pagination.page = 1; loadData() }

const drawerShow = ref(false)
const drawerLoading = ref(false)
const drawerMessages = ref<AiChatMessage[]>([])

async function viewMessages(sessionId: number) {
  drawerShow.value = true
  drawerMessages.value = []
  drawerLoading.value = true
  try { drawerMessages.value = await getChatMessagesAdmin(sessionId) } catch { /* 拦截器负责提示 */ } finally { drawerLoading.value = false }
}

async function handleDelete(id: number) {
  try { await deleteChatSessionAdmin(id); window.$message?.success('已删除'); loadData() } catch { /* 拦截器负责提示 */ }
}

function confirmDelete(row: AiChatSessionAdmin) {
  askConfirm('删除会话', `删除会话「${row.title}」及其消息？此操作不可恢复。`, () => handleDelete(row.id))
}

onMounted(loadData)
</script>

<template>
  <div class="flex min-w-0 flex-col gap-5">
    <header><h1 class="m-0 text-2xl font-semibold tracking-normal text-foreground">历史聊天管理</h1><p class="m-0 mt-1.5 text-sm leading-6 text-muted-foreground">查看用户会话并处理历史消息。</p></header>
    <Card class="overflow-hidden">
      <ErrorState v-if="loadError" @retry="loadData" />
      <div v-else-if="loading" class="space-y-3 p-4"><Skeleton v-for="n in 5" :key="n" class="h-9" /></div>
      <Empty v-else-if="tableData.length === 0" title="暂无会话" description="用户发起 AI 对话后将在此展示" />
      <div v-else>
        <div v-if="!isMobile" class="overflow-x-auto">
          <table class="w-full min-w-[760px] border-collapse text-left text-sm">
            <thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-4 py-3">ID</th><th class="px-4 py-3">标题</th><th class="px-4 py-3">主体</th><th class="px-4 py-3">创建时间</th><th class="px-4 py-3">更新时间</th><th class="px-4 py-3 text-right">操作</th></tr></thead>
            <tbody>
              <tr v-for="row in tableData" :key="row.id" class="border-t border-border">
                <td class="px-4 py-3 text-muted-foreground">{{ row.id }}</td><td class="max-w-xs truncate px-4 py-3 font-medium" :title="row.title">{{ row.title }}</td>
                <td class="px-4 py-3"><span class="flex items-center gap-1.5"><Badge :variant="row.subjectType === 'account' ? 'default' : 'warning'">{{ row.subjectType === 'account' ? '账号' : 'IP' }}</Badge><span class="text-xs text-muted-foreground">{{ row.username || row.subjectId }}</span></span></td>
                <td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.createTime) }}</td><td class="whitespace-nowrap px-4 py-3 text-xs text-muted-foreground">{{ formatTime(row.updateTime) }}</td>
                <td class="px-4 py-3"><div class="flex justify-end gap-1"><Button size="sm" variant="ghost" @click="viewMessages(row.id)">查看消息</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></td>
              </tr>
            </tbody>
          </table>
        </div>
        <div v-else class="divide-y divide-border">
          <article v-for="row in tableData" :key="row.id" class="space-y-2 p-4"><div class="flex items-start justify-between gap-2"><h2 class="m-0 text-sm font-semibold">{{ row.title }}</h2><Badge :variant="row.subjectType === 'account' ? 'default' : 'warning'">{{ row.subjectType === 'account' ? '账号' : 'IP' }}</Badge></div><p class="m-0 text-xs text-muted-foreground">{{ row.username || row.subjectId }} · {{ formatTime(row.updateTime) }}</p><div class="flex gap-1"><Button size="sm" variant="outline" @click="viewMessages(row.id)">查看消息</Button><Button size="sm" variant="ghost" class="text-destructive" @click="confirmDelete(row)">删除</Button></div></article>
        </div>
        <TablePagination :page="pagination.page" :page-size="pagination.pageSize" :total="pagination.itemCount" @page-change="changePage" @size-change="changeSize" />
      </div>
    </Card>

    <Drawer v-model:open="drawerShow" title="会话消息" :class="isMobile ? 'w-full' : 'w-[32rem]'">
      <div v-if="drawerLoading" class="space-y-3 p-3"><Skeleton v-for="n in 5" :key="n" class="h-14" /></div>
      <div v-else-if="drawerMessages.length === 0" class="py-12"><Empty title="无消息" description="该会话没有可展示的消息" /></div>
      <div v-else class="flex flex-col gap-3">
        <template v-for="message in drawerMessages" :key="message.id">
          <article v-if="message.role !== 'system'" class="max-w-[92%]" :class="message.role === 'user' ? 'ml-auto' : ''">
            <div class="mb-1 text-xs text-muted-foreground">{{ message.role === 'user' ? '用户' : 'AI' }}</div>
            <div class="whitespace-pre-wrap break-words rounded-md border border-solid border-border px-3 py-2 text-sm" :class="message.role === 'user' ? 'bg-primary/10' : 'bg-muted'">
              <img v-if="message.attachmentType === 'image' && message.attachmentUrl" :src="message.attachmentUrl" class="mb-2 max-h-72 max-w-full rounded-md object-contain" loading="lazy" alt="消息图片" />
              <audio v-else-if="message.attachmentType === 'audio' && message.attachmentUrl" :src="message.attachmentUrl" controls class="mb-2 w-full max-w-sm" />
              <span v-if="message.content">{{ message.content }}</span>
              <div v-if="message.role === 'assistant' && message.refs && message.refs.length" class="mt-2 border-t border-dashed border-border pt-2 text-xs">
                <div class="mb-1 text-muted-foreground">参考</div><div class="flex flex-wrap gap-1.5"><template v-for="(item, index) in message.refs" :key="item.source + ':' + item.sourceKey"><a v-if="item.url" :href="item.url ?? undefined" target="_blank" rel="noopener" class="max-w-full truncate rounded-sm bg-primary/10 px-2 py-0.5 text-primary hover:underline" :title="item.title ?? ''">{{ item.title || '来源' + (index + 1) }}</a><span v-else class="max-w-full truncate rounded-sm bg-muted px-2 py-0.5 text-muted-foreground">{{ item.title || '来源' + (index + 1) }}</span></template></div>
              </div>
            </div>
          </article>
        </template>
      </div>
    </Drawer>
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
