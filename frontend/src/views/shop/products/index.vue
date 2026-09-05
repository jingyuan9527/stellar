<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { NButton, NModal, NForm, NFormItem, NInput, NSpace, useMessage, NImage, NResult } from 'naive-ui'
import type { FormInst, FormRules } from 'naive-ui'
import { getShopProductsOnShelf, placeShopOrder } from '@/api/shop'
import type { ShopProduct, ShopOrderVo, ShopOrderCreate } from '@/types/api'
import { useAuthStore } from '@/store/auth'
import StateError from '@/components/StateError.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'
import SkeletonList from '@/components/SkeletonList.vue'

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
const createdOrder = ref<ShopOrderVo | null>(null)

const orderFormRef = ref<FormInst | null>(null)
const orderForm = reactive({ buyerEmail: '' })
const orderRules: FormRules = {
  buyerEmail: [
    { required: true, message: '请输入邮箱', trigger: 'blur' },
    { pattern: /^[^\s@]+@[^\s@]+\.[^\s@]+$/, message: '邮箱格式不正确', trigger: 'blur' },
  ],
}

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
  orderVisible.value = true
}

async function submitOrder(e?: Event) {
  e?.preventDefault()
  try {
    await orderFormRef.value?.validate()
  } catch {
    return
  }
  if (!orderProduct.value) return
  orderSubmitting.value = true
  try {
    const result = await placeShopOrder({
      productId: orderProduct.value.id,
      buyerEmail: orderForm.buyerEmail.trim(),
    } as ShopOrderCreate)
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
  <div class="shop-products">
    <header class="page-head">
      <h1 class="page-title">商品浏览</h1>
      <p class="page-sub">站主自营的虚拟商品，下单支付后卡密自动发货至邮箱</p>
    </header>

    <StateError v-if="loadError" description="商品列表加载失败，请稍后重试" @retry="load" />

    <BrandEmpty
      v-else-if="!loading && products.length === 0"
      title="暂无上架商品"
      description="店主上架商品后将在此展示"
    />

    <div v-else-if="loading" class="grid-skeleton">
      <SkeletonList :rows="3" height="160px" />
    </div>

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
      <!-- 下单成功：与兑换页统一用 NResult success -->
      <n-result v-if="createdOrder" status="success" title="下单成功" description="等待后台确认支付后，卡密将发送至邮箱">
        <template #footer>
          <div class="order-info">
            <p>订单号：{{ createdOrder.orderNo }}</p>
            <p>状态：待支付</p>
            <p>接收邮箱：{{ createdOrder.buyerEmail }}</p>
          </div>
          <n-space justify="center">
            <n-button type="primary" @click="goOrders">查看我的订单</n-button>
          </n-space>
        </template>
      </n-result>

      <n-form v-else ref="orderFormRef" :model="orderForm" :rules="orderRules" label-placement="top" @submit.prevent="submitOrder">
        <n-form-item label="接收卡密的邮箱" path="buyerEmail">
          <n-input
            v-model:value="orderForm.buyerEmail"
            placeholder="用于接收交付的卡密钥"
            clearable
            :disabled="orderSubmitting"
            @keyup.enter="submitOrder"
          />
        </n-form-item>
        <n-space justify="end">
          <n-button @click="orderVisible = false" :disabled="orderSubmitting">取消</n-button>
          <n-button type="primary" :loading="orderSubmitting" attr-type="submit" @click="submitOrder">确认下单</n-button>
        </n-space>
      </n-form>
    </n-modal>
  </div>
</template>

<style scoped>
.shop-products {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

/* 页头：与公开书签页同款居中标题 + 副标题 */
.page-head {
  text-align: center;
  padding: var(--sp-2) 0;
}

.page-title {
  font-size: var(--fs-4xl);
  font-weight: 700;
  margin: 0 0 var(--sp-2);
  color: var(--c-text-1);
}

.page-sub {
  margin: 0;
  font-size: var(--fs-md);
  color: var(--c-text-2);
}

.grid {
  display: grid;
  grid-template-columns: repeat(1, minmax(0, 1fr));
  gap: var(--sp-4);
}

@media (min-width: 768px) {
  .grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (min-width: 1025px) {
  .grid {
    grid-template-columns: repeat(4, minmax(0, 1fr));
  }
}

.product-card {
  width: 100%;
  transition: transform 0.2s ease-out, box-shadow 0.2s ease-out, border-color 0.2s ease-out;
}

.product-card:hover {
  transform: translateY(-4px) scale(1.01);
}
.head { display: flex; gap: var(--sp-3); align-items: center; margin-bottom: var(--sp-2); }
.icon { border-radius: var(--r-sm); flex-shrink: 0; }
.icon-fallback {
  width: 48px;
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--c-fill-2);
  border-radius: var(--r-sm);
  font-size: var(--fs-3xl);
  color: var(--c-brand);
  font-weight: 600;
}
.meta { min-width: 0; }
.name { font-weight: 600; font-size: var(--fs-lg); overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.stock { font-size: var(--fs-xs); color: var(--c-text-3); margin-top: 2px; }
.desc {
  font-size: var(--fs-sm);
  color: var(--c-text-2);
  min-height: 38px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.foot { display: flex; align-items: center; justify-content: space-between; margin-top: var(--sp-3); }
.price { font-size: var(--fs-2xl); font-weight: 700; color: var(--c-brand); }
.order-info { text-align: left; font-size: var(--fs-sm); color: var(--c-text-2); margin-bottom: var(--sp-4); }
</style>
