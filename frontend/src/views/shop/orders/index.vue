<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import { getMyShopOrders, cancelMyShopOrder } from '@/api/shop'
import { SHOP_ORDER_STATUS as STATUS } from '@/utils/shopOrder'
import type { ShopOrderVo } from '@/types/api'
import { formatTime } from '@/utils/format'
import { iconMap } from '@/utils/icons'
import ProductContent from '../components/ProductContent.vue'

type BadgeVariant = 'default' | 'secondary' | 'outline' | 'success' | 'warning' | 'destructive'

const router = useRouter()
const orders = ref<ShopOrderVo[]>([])
const loading = ref(true)
const loadError = ref(false)
const cancellingId = ref<number | null>(null)
const cancelCandidate = ref<ShopOrderVo | null>(null)
const cancelDialogOpen = computed({
  get: () => cancelCandidate.value !== null,
  set: (open: boolean) => {
    if (!open) cancelCandidate.value = null
  },
})
const copiedId = ref<number | null>(null)
let copiedTimer: number | null = null

function statusVariant(status: number): BadgeVariant {
  const type = STATUS[status]?.type
  if (type === 'success' || type === 'warning' || type === 'error') return type === 'error' ? 'destructive' : type
  return 'secondary'
}

async function copyCard(order: ShopOrderVo) {
  if (!order.cardNo) return
  try {
    await navigator.clipboard.writeText(order.cardNo)
    copiedId.value = order.id
    if (copiedTimer !== null) window.clearTimeout(copiedTimer)
    copiedTimer = window.setTimeout(() => {
      copiedId.value = null
      copiedTimer = null
    }, 1500)
  } catch {
    copiedId.value = null
  }
}

async function cancelOrder(row: ShopOrderVo) {
  if (!row.id || cancellingId.value !== null) return
  cancellingId.value = row.id
  try {
    await cancelMyShopOrder(row.id)
    cancelCandidate.value = null
    await load()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    cancellingId.value = null
  }
}

function requestCancel(row: ShopOrderVo) {
  cancelCandidate.value = row
}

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

onMounted(load)
onBeforeUnmount(() => {
  if (copiedTimer !== null) window.clearTimeout(copiedTimer)
})
</script>

<template>
  <main class="mx-auto flex w-full max-w-6xl flex-col gap-5">
    <header class="flex flex-col gap-2 border-b border-border pb-4">
      <h1 class="m-0 text-2xl font-semibold text-foreground">我的订单</h1>
      <p class="m-0 text-sm text-muted-foreground">待支付订单可取消，已交付订单展示卡密钥与兑换内容。</p>
    </header>

    <ErrorState v-if="loadError" @retry="load" />

    <div v-else-if="loading" class="space-y-2" aria-label="正在加载订单">
      <Skeleton v-for="item in 6" :key="item" class="h-14 w-full" />
    </div>

    <Empty v-else-if="orders.length === 0" title="暂无订单" description="下单购买商品后订单将在此展示">
      <Button @click="router.push('/shop/products')">去逛逛商品</Button>
    </Empty>

    <template v-else>
      <div class="hidden overflow-x-auto rounded-lg border border-solid border-border md:block">
        <table class="w-full min-w-[1050px] border-collapse text-left text-sm">
          <thead class="bg-muted/50 text-xs text-muted-foreground">
            <tr>
              <th class="px-3 py-3 font-medium">订单号</th>
              <th class="px-3 py-3 font-medium">商品</th>
              <th class="px-3 py-3 font-medium">状态</th>
              <th class="px-3 py-3 font-medium">卡密钥</th>
              <th class="px-3 py-3 font-medium">兑换内容</th>
              <th class="px-3 py-3 font-medium">交付时间</th>
              <th class="px-3 py-3 font-medium">下单时间</th>
              <th class="px-3 py-3 font-medium">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="row in orders" :key="row.id" class="border-t border-border align-top">
              <td class="break-all px-3 py-3 text-foreground">{{ row.orderNo }}</td>
              <td class="px-3 py-3 text-foreground">{{ row.productName }}</td>
              <td class="px-3 py-3">
                <Badge :variant="statusVariant(row.status)">{{ STATUS[row.status]?.label || row.status }}</Badge>
              </td>
              <td class="px-3 py-3">
                <div v-if="row.cardNo" class="flex items-center gap-1.5">
                  <code class="break-all text-xs text-foreground">{{ row.cardNo }}</code>
                  <Button variant="ghost" size="icon" :aria-label="copiedId === row.id ? '卡密已复制' : '复制卡密'" @click="copyCard(row)">
                    <component :is="copiedId === row.id ? iconMap.checkmark : iconMap.copy" class="size-4" />
                  </Button>
                </div>
                <span v-else class="text-xs text-muted-foreground">{{ row.status === 0 ? '待交付' : '已取消' }}</span>
              </td>
              <td class="px-3 py-3">
                <ProductContent v-if="row.contentText || row.contentImage" :text="row.contentText" :image="row.contentImage" />
                <span v-else class="text-muted-foreground">-</span>
              </td>
              <td class="whitespace-nowrap px-3 py-3 text-muted-foreground">{{ row.paidAt ? formatTime(row.paidAt) : '-' }}</td>
              <td class="whitespace-nowrap px-3 py-3 text-muted-foreground">{{ formatTime(row.createTime) }}</td>
              <td class="px-3 py-3">
                <Button
                  v-if="row.status === 0"
                  variant="ghost"
                  size="sm"
                  class="text-destructive"
                  :disabled="cancellingId === row.id"
                  @click="requestCancel(row)"
                >
                  {{ cancellingId === row.id ? '取消中...' : '取消订单' }}
                </Button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="space-y-3 md:hidden">
        <article v-for="row in orders" :key="row.id" class="rounded-lg border border-solid border-border bg-card p-4">
          <div class="flex items-start justify-between gap-3">
            <div class="min-w-0">
              <h2 class="m-0 text-base font-semibold text-foreground">{{ row.productName }}</h2>
              <p class="mb-0 mt-1 break-all text-xs text-muted-foreground">{{ row.orderNo }}</p>
            </div>
            <Badge :variant="statusVariant(row.status)">{{ STATUS[row.status]?.label || row.status }}</Badge>
          </div>
          <dl class="m-0 mt-4 grid grid-cols-[4.5rem_minmax(0,1fr)] gap-x-3 gap-y-2 text-sm">
            <template v-if="row.cardNo">
              <dt class="text-muted-foreground">卡密钥</dt>
              <dd class="m-0 flex min-w-0 items-start gap-2">
                <code class="break-all text-xs text-foreground">{{ row.cardNo }}</code>
                <Button variant="ghost" size="icon" class="size-7 shrink-0" :aria-label="'复制卡密'" @click="copyCard(row)">
                  <component :is="copiedId === row.id ? iconMap.checkmark : iconMap.copy" class="size-3.5" />
                </Button>
              </dd>
            </template>
            <template v-if="row.contentText || row.contentImage">
              <dt class="text-muted-foreground">兑换内容</dt>
              <dd class="m-0 min-w-0"><ProductContent :text="row.contentText" :image="row.contentImage" /></dd>
            </template>
            <dt class="text-muted-foreground">下单时间</dt>
            <dd class="m-0 text-foreground">{{ formatTime(row.createTime) }}</dd>
          </dl>
          <Button
            v-if="row.status === 0"
            variant="outline"
            size="sm"
            class="mt-4 w-full text-destructive"
            :disabled="cancellingId === row.id"
            @click="requestCancel(row)"
          >
            {{ cancellingId === row.id ? '取消中...' : '取消订单' }}
          </Button>
        </article>
      </div>
    </template>

    <Dialog v-model:open="cancelDialogOpen" title="取消订单" description="取消后该待支付订单将无法继续支付。">
      <p class="m-0 text-sm text-muted-foreground">确定取消订单 {{ cancelCandidate?.orderNo }}？</p>
      <template #footer>
        <Button variant="outline" :disabled="cancellingId !== null" @click="cancelCandidate = null">保留订单</Button>
        <Button
          variant="destructive"
          :disabled="cancellingId !== null || !cancelCandidate"
          @click="cancelCandidate && cancelOrder(cancelCandidate)"
        >
          {{ cancellingId !== null ? '取消中...' : '确定取消' }}
        </Button>
      </template>
    </Dialog>
  </main>
</template>
