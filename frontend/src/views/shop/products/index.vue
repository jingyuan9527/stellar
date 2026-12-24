<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import Button from '@/components/ui/button/Button.vue'
import Card from '@/components/ui/card/Card.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import { getShopProductsOnShelf, placeShopOrder } from '@/api/shop'
import type { ShopProduct, ShopOrderVo, ShopOrderCreate } from '@/types/api'
import { useAuthStore } from '@/store/auth'

const router = useRouter()
const route = useRoute()
const authStore = useAuthStore()

const products = ref<ShopProduct[]>([])
const loading = ref(true)
const loadError = ref(false)
const orderVisible = ref(false)
const orderProduct = ref<ShopProduct | null>(null)
const orderSubmitting = ref(false)
const createdOrder = ref<ShopOrderVo | null>(null)
const orderForm = reactive({ buyerEmail: '' })
const emailError = ref('')
const notice = ref('')

onMounted(load)

async function load() {
  loading.value = true
  loadError.value = false
  try {
    products.value = await getShopProductsOnShelf()
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function openOrder(product: ShopProduct) {
  if (!authStore.isLogin) {
    router.push({ path: '/login', query: { redirect: route.fullPath } })
    return
  }
  orderProduct.value = product
  createdOrder.value = null
  orderForm.buyerEmail = ''
  emailError.value = ''
  notice.value = ''
  orderVisible.value = true
}

function validateEmail() {
  const value = orderForm.buyerEmail.trim()
  if (!value) {
    emailError.value = '请输入邮箱'
    return false
  }
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)) {
    emailError.value = '邮箱格式不正确'
    return false
  }
  emailError.value = ''
  return true
}

async function submitOrder() {
  if (!validateEmail() || !orderProduct.value) return
  orderSubmitting.value = true
  notice.value = ''
  try {
    const result = await placeShopOrder({
      productId: orderProduct.value.id,
      buyerEmail: orderForm.buyerEmail.trim(),
    } as ShopOrderCreate)
    createdOrder.value = result
  } catch {
    notice.value = '下单失败，请稍后重试'
  } finally {
    orderSubmitting.value = false
  }
}

function goOrders() {
  orderVisible.value = false
  router.push('/shop/orders')
}
</script>

<template>
  <main class="mx-auto flex w-full max-w-6xl flex-col gap-6">
    <header class="flex flex-col gap-2 border-b border-border pb-5">
      <h1 class="m-0 text-2xl font-semibold text-foreground">商品浏览</h1>
      <p class="m-0 text-sm leading-6 text-muted-foreground">站主自营的虚拟商品，下单支付后卡密自动发货至邮箱</p>
    </header>

    <ErrorState v-if="loadError" description="商品列表加载失败，请稍后重试" @retry="load" />

    <div v-else-if="loading" class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3" aria-label="正在加载商品">
      <Skeleton v-for="item in 6" :key="item" class="h-52 w-full" />
    </div>

    <Empty
      v-else-if="products.length === 0"
      title="暂无上架商品"
      description="店主上架商品后将在此展示"
    />

    <div v-else class="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      <Card v-for="p in products" :key="p.id" class="flex min-w-0 flex-col p-5">
        <div class="flex min-w-0 items-start gap-3">
          <img v-if="p.icon" :src="p.icon" :alt="p.name" class="size-12 shrink-0 rounded-md object-cover" />
          <div v-else class="flex size-12 shrink-0 items-center justify-center rounded-md bg-muted text-base font-semibold text-primary" aria-hidden="true">
            {{ p.name.slice(0, 1) }}
          </div>
          <div class="min-w-0 flex-1">
            <h2 class="m-0 truncate text-base font-semibold text-foreground">{{ p.name }}</h2>
            <p class="mb-0 mt-1 text-xs text-muted-foreground">库存 {{ p.stock }}</p>
          </div>
        </div>
        <p class="mb-0 mt-4 line-clamp-2 min-h-10 text-sm leading-5 text-muted-foreground">
          {{ p.description || '暂无描述' }}
        </p>
        <div class="mt-5 flex items-center justify-between gap-3 border-t border-border pt-4">
          <span class="text-xl font-semibold text-foreground">¥{{ p.price }}</span>
          <Button size="sm" @click="openOrder(p)">立即下单</Button>
        </div>
      </Card>
    </div>

    <Dialog
      v-model:open="orderVisible"
      :title="`下单 · ${orderProduct?.name || ''}`"
      :description="createdOrder ? '订单已创建' : '填写接收卡密的邮箱'"
      class="max-w-md"
    >
      <template v-if="createdOrder">
        <div class="rounded-md border border-solid border-success/30 bg-success/10 p-4">
          <p class="m-0 font-medium text-foreground">下单成功</p>
          <p class="mb-0 mt-1 text-sm leading-6 text-muted-foreground">等待后台确认支付后，卡密将发送至邮箱</p>
        </div>
        <dl class="m-0 grid grid-cols-[4.5rem_minmax(0,1fr)] gap-x-3 gap-y-2 text-sm">
          <dt class="text-muted-foreground">订单号</dt>
          <dd class="m-0 break-all text-foreground">{{ createdOrder.orderNo }}</dd>
          <dt class="text-muted-foreground">状态</dt>
          <dd class="m-0 text-foreground">待支付</dd>
          <dt class="text-muted-foreground">接收邮箱</dt>
          <dd class="m-0 break-all text-foreground">{{ createdOrder.buyerEmail }}</dd>
        </dl>
      </template>

      <form v-else class="flex flex-col gap-5" @submit.prevent="submitOrder">
        <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">
          接收卡密的邮箱
          <Input
            v-model="orderForm.buyerEmail"
            type="email"
            placeholder="用于接收交付的卡密钥"
            :disabled="orderSubmitting"
            :aria-invalid="!!emailError"
            @blur="validateEmail"
          />
        </label>
        <p v-if="emailError" role="alert" class="m-0 text-xs text-destructive">{{ emailError }}</p>
        <p v-if="notice" role="status" class="m-0 text-sm text-destructive">{{ notice }}</p>
      </form>

      <template #footer>
        <Button v-if="createdOrder" @click="goOrders">查看我的订单</Button>
        <template v-else>
          <Button variant="outline" :disabled="orderSubmitting" @click="orderVisible = false">取消</Button>
          <Button :disabled="orderSubmitting" @click="submitOrder">{{ orderSubmitting ? '提交中...' : '确认下单' }}</Button>
        </template>
      </template>
    </Dialog>
  </main>
</template>
