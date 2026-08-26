<script setup lang="ts">
import { onMounted, ref, h } from 'vue'
import { useRouter } from 'vue-router'
import { NButton, NTag, NDataTable, useMessage, NSpace, NTooltip, NPopconfirm } from 'naive-ui'
import type { DataTableColumns } from 'naive-ui'
import { getMyShopOrders, cancelMyShopOrder } from '@/api/shop'
import type { ShopOrderVo } from '@/types/api'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useResponsiveColumns } from '@/composables/useResponsiveColumns'
import StateError from '@/components/StateError.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'
import ProductContent from '../components/ProductContent.vue'

const router = useRouter()
const message = useMessage()
const isMobile = useIsMobile()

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
    return h('span', { class: 'card-pending' }, status === 0 ? '待交付' : '已取消')
  }
  return h(NSpace, { align: 'center', size: 8 }, {
    default: () => [
      h('code', { class: 'card-code' }, no),
      h(NTooltip, null, {
        trigger: () => h(NButton, { quaternary: true, circle: true, size: 'small', onClick: () => copyCard(no) }, { default: () => '复制' }),
        default: () => '复制卡密',
      }),
    ],
  })
}

const allColumns: DataTableColumns<ShopOrderVo> = [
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
  {
    title: '兑换内容', key: 'content', minWidth: 220,
    // 商品内容仅核销后由后端下发，未核销/待支付订单该列为空
    render: (row) => (row.contentText || row.contentImage)
      ? h(ProductContent, { text: row.contentText, image: row.contentImage })
      : h('span', { class: 'card-pending' }, '-'),
  },
  { title: '交付时间', key: 'paidAt', width: 160, render: (row) => row.paidAt ? formatTime(row.paidAt) : '-' },
  { title: '下单时间', key: 'createTime', width: 160, render: (row) => formatTime(row.createTime) },
  {
    title: '操作', key: 'action', width: 90,
    render: (row) => row.status === 0
      ? h(NPopconfirm, { onPositiveClick: () => cancelOrder(row) }, {
          trigger: () => h(NButton, { size: 'tiny', quaternary: true, type: 'error', loading: cancelling.value }, { default: () => '取消订单' }),
          default: () => '确定取消该待支付订单？',
        })
      : null,
  },
]
// 移动端裁剪：金额/时间为辅助信息，卡密与状态保留
const columns = useResponsiveColumns(allColumns, new Set(['amount', 'paidAt']), isMobile)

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

const cancelling = ref(false)

async function cancelOrder(row: ShopOrderVo) {
  if (!row.id) return
  cancelling.value = true
  try {
    await cancelMyShopOrder(row.id)
    message.success('订单已取消')
    await load()
  } catch {
    // 失败提示由请求层统一处理
  } finally {
    cancelling.value = false
  }
}
</script>

<template>
  <div class="shop-orders">
    <StateError v-if="loadError" @retry="load" />

    <n-data-table
      v-else
      :columns="columns"
      :data="orders"
      :loading="loading"
      :bordered="false"
      size="small"
      :scroll-x="1190"
    >
      <template #empty>
        <BrandEmpty
          size="small"
          title="暂无订单"
          description="下单购买商品后订单将在此展示"
          show-action
          action-text="去逛逛商品"
          @action="router.push('/shop/products')"
        />
      </template>
    </n-data-table>
  </div>
</template>

<style scoped>
.shop-orders {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.card-pending {
  color: var(--c-text-3);
  font-size: var(--fs-sm);
}
</style>
