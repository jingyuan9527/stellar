<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { NButton, NModal, NForm, NFormItem, NInput, NSpace, useMessage, NImage, NEmpty, NResult } from 'naive-ui'
import { getShopProductsOnShelf, placeShopOrder } from '@/api/shop'
import type { ShopProduct, ShopOrderVo, ShopOrderCreate } from '@/types/api'
import { useAuthStore } from '@/store/auth'

const router = useRouter()
const route = useRoute()
const message = useMessage()
const authStore = useAuthStore()

const products = ref<ShopProduct[]>([])
const loading = ref(true)
const loadError = ref(false)

const orderVisible = ref(false)
const orderProduct = ref<ShopProduct | null>(null)
const orderSubmitting = ref(false)
const buyerEmail = ref('')
const emailError = ref('')
const createdOrder = ref<ShopOrderVo | null>(null)

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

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
  buyerEmail.value = ''
  emailError.value = ''
  orderVisible.value = true
}

async function submitOrder() {
  if (!orderProduct.value) return
  const email = buyerEmail.value.trim()
  if (!EMAIL_RE.test(email)) {
    emailError.value = '请输入正确的邮箱地址'
    return
  }
  emailError.value = ''
  orderSubmitting.value = true
  try {
    const result = await placeShopOrder({ productId: orderProduct.value.id, buyerEmail: email } as ShopOrderCreate)
    createdOrder.value = result
    message.success('下单成功，等待后台确认支付后交付卡密到邮箱')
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
  <div class="shop-products page-container page-enter">
    <n-result v-if="loadError" status="error" title="加载失败" description="商品列表加载失败，请稍后重试">
      <template #footer>
        <n-button type="primary" @click="load">重试</n-button>
      </template>
    </n-result>

    <n-empty v-else-if="!loading && products.length === 0" description="暂无上架商品" class="empty-block" />

    <div v-else class="grid">
      <n-card
        v-for="p in products"
        :key="p.id"
        class="product-card"
        :bordered="false"
      >
        <div class="head">
          <n-image
            v-if="p.icon"
            width="48"
            height="48"
            :src="p.icon"
            object-fit="cover"
            class="icon"
          />
          <div v-else class="icon icon-fallback">{{ p.name.slice(0, 1) }}</div>
          <div class="meta">
            <div class="name">{{ p.name }}</div>
            <div class="stock">库存 {{ p.stock }}</div>
          </div>
        </div>
        <div class="desc">{{ p.description || '暂无描述' }}</div>
        <div class="foot">
          <span class="price">¥{{ p.price }}</span>
          <n-button type="primary" size="small" @click="openOrder(p)">立即下单</n-button>
        </div>
      </n-card>
    </div>

    <n-modal v-model:show="orderVisible" preset="card" :title="`下单 · ${orderProduct?.name || ''}`" style="width: min(92vw, 460px)">
      <div v-if="createdOrder">
        <n-empty description="下单成功" class="order-success">
          <template #extra>
            <div class="order-info">
              <p>订单号：{{ createdOrder.orderNo }}</p>
              <p>状态：待支付</p>
              <p>卡密将交付至邮箱：{{ createdOrder.buyerEmail }}</p>
            </div>
            <n-space justify="center">
              <n-button type="primary" @click="goOrders">查看我的订单</n-button>
            </n-space>
          </template>
        </n-empty>
      </div>

      <n-form v-else label-placement="top" @submit.prevent="submitOrder">
        <n-form-item label="接收卡密的邮箱" :feedback="emailError" :validation-status="emailError ? 'error' : undefined">
          <n-input v-model:value="buyerEmail" placeholder="用于接收交付的卡密钥" clearable :disabled="orderSubmitting" @keyup.enter="submitOrder" />
        </n-form-item>
        <n-space justify="end">
          <n-button @click="orderVisible = false" :disabled="orderSubmitting">取消</n-button>
          <n-button type="primary" :loading="orderSubmitting" @click="submitOrder">确认下单</n-button>
        </n-space>
      </n-form>
    </n-modal>
  </div>
</template>

<style scoped>
.page-container{
  padding:24px;max-width:1100px;margin:0 auto;
}
.grid { display: flex; flex-wrap: wrap; gap: 16px; }
.product-card { width: 280px; }
@media (max-width: 768px) {
  .grid { flex-direction: column; }
  .product-card { width: 100%; }
}
.head { display: flex; gap: 12px; align-items: center; margin-bottom: 10px; }
.icon { border-radius: 8px; flex-shrink: 0; }
.icon-fallback { width:48px;height:48px;display:flex;align-items:center;justify-content:center;background:var(--c-fill-2);border-radius:8px;font-size:20px;color:var(--c-brand);font-weight:600; }
.meta { min-width: 0; }
.name { font-weight: 600; font-size: 15px; overflow:hidden;text-overflow:ellipsis;white-space:nowrap; }
.stock { font-size: 12px; color: var(--c-text-3); margin-top: 2px; }
.desc { font-size: 13px; color: var(--c-text-2); min-height: 38px; display:-webkit-box;-webkit-line-clamp:2;-webkit-box-orient:vertical;overflow:hidden; }
.foot { display: flex; align-items: center; justify-content: space-between; margin-top: 12px; }
.price { font-size: 17px; font-weight: 700; color: var(--c-brand); }
.order-empty { margin-top: 8px; }
.order-info { text-align: left; font-size: 13px; color: var(--c-text-2); }
.empty-block { margin-top: 80px; }
</style>