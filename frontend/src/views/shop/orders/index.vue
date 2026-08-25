<script setup lang="ts">
import { onMounted, ref, h } from 'vue'
import { useRouter } from 'vue-router'
import { NButton, NTag, NEmpty, NResult, NDataTable, useMessage, NSpace, NTooltip } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { getMyShopOrders } from '@/api/shop'
import type { ShopOrderVo } from '@/types/api'
import { formatTime } from '@/utils/format'

const router = useRouter()
const message = useMessage()

const orders = ref<ShopOrderVo[]>([])
const loading = ref(true)
const loadError = ref(false)

const STATUS: Record<number, { label: string; type: 'default' | 'warning' | 'success' | 'error' }> = {
  0: { label: '待支付', type: 'warning' },
  1: { label: '已交付', type: 'success' },
  2: { label: '已核销', type: 'default' },
  3: { label: '已取消', type: 'error' },
}

function copyCard(cardNo: string) {
  navigator.clipboard?.writeText(cardNo).then(() => message.success('卡密已复制')).catch(() => message.error('复制失败'))
}

function renderCard(no: string | null, status: number) {
  if (!no) {
    return h('span', { style: 'color:var(--c-text-3);font-size:13px' }, status === 0 ? '待交付' : '已取消')
  }
  return h(NSpace, { align: 'center', size: 8 }, {
    default: () => [
      h('code', { style: 'font-family:monospace;font-size:13px' }, no),
      h(NTooltip, null, {
        trigger: () => h(NButton, { quaternary: true, circle: true, size: 'small', onClick: () => copyCard(no) }, { default: () => '复制' }),
        default: () => '复制卡密',
      }),
    ],
  })
}

const columns: DataTableColumns<ShopOrderVo> = [
  { title: '订单号', key: 'orderNo', width: 130 },
  { title: '商品', key: 'productName', width: 120 },
  { title: '金额', key: 'amount', width: 90 },
  {
    title: '状态', key: 'status', width: 90,
    render: (row) => h(NTag, { type: STATUS[row.status]?.type || 'default', size: 'small' }, { default: () => STATUS[row.status]?.label || row.status }),
  },
  {
    title: '卡密钥', key: 'cardNo', minWidth: 180,
    render: (row) => renderCard(row.cardNo, row.status),
  },
  { title: '交付时间', key: 'paidAt', width: 160, render: (row) => row.paidAt ? formatTime(row.paidAt) : '-' },
  { title: '下单时间', key: 'createTime', width: 160, render: (row) => formatTime(row.createTime) },
]

onMounted(load)

async function load() {
  loading.value = true
  loadError.value = false
  try {
    orders.value = await getMyShopOrders()
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="shop-orders page-container page-enter">
    <n-result v-if="loadError" status="error" title="加载失败" :style="{ marginTop: '60px' }">
      <template #footer>
        <n-button type="primary" @click="load">重试</n-button>
      </template>
    </n-result>

    <template v-else>
      <n-empty v-if="!loading && orders.length === 0" description="暂无订单" class="empty-block">
        <template #extra>
          <n-button type="primary" @click="router.push('/shop/products')">去逛逛商品</n-button>
        </template>
      </n-empty>

      <n-data-table
        v-else
        :columns="columns"
        :data="orders"
        :loading="loading"
        :bordered="false"
        size="small"
        class="order-table"
      />
    </template>
  </div>
</template>

<style scoped>
.page-container { padding: 24px; max-width: 1000px; margin: 0 auto; }
.empty-block { margin-top: 80px; }
.order-table :deep(.n-data-table-th) { font-size: 13px; }
</style>