<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import Badge from '@/components/ui/badge/Badge.vue'
import Button from '@/components/ui/button/Button.vue'
import Dialog from '@/components/ui/dialog/Dialog.vue'
import Drawer from '@/components/ui/drawer/Drawer.vue'
import Empty from '@/components/ui/empty/Empty.vue'
import ErrorState from '@/components/ui/error-state/ErrorState.vue'
import Input from '@/components/ui/input/Input.vue'
import Skeleton from '@/components/ui/skeleton/Skeleton.vue'
import Tabs from '@/components/ui/tabs/Tabs.vue'
import Textarea from '@/components/ui/textarea/Textarea.vue'
import {
  getShopProducts,
  createShopProduct,
  updateShopProduct,
  deleteShopProduct,
  importShopCardKeys,
  generateShopCardKeys,
  getAllShopOrders,
  markShopOrderPaid,
  cancelShopOrder,
  resendShopOrderEmail,
  getShopConsumeList,
  consumeShopByAdmin,
  getShopMailConfig,
  updateShopMailConfig,
} from '@/api/shop'
import type { ShopProduct, ShopProductSave, ShopOrderVo, ShopConsumeVo, ShopMailConfigVO } from '@/types/api'
import { uploadFile } from '@/api/file'
import { formatTime } from '@/utils/format'
import { SHOP_ORDER_STATUS as ORDER_STATUS } from '@/utils/shopOrder'

type BadgeVariant = 'default' | 'secondary' | 'outline' | 'success' | 'warning' | 'destructive'

const activeTab = ref('products')
const notice = ref('')
let noticeTimer: number | null = null

function showNotice(text: string) {
  notice.value = text
  if (noticeTimer !== null) window.clearTimeout(noticeTimer)
  noticeTimer = window.setTimeout(() => {
    notice.value = ''
    noticeTimer = null
  }, 2800)
}

function orderBadgeVariant(status: number): BadgeVariant {
  const type = ORDER_STATUS[status]?.type
  if (type === 'success' || type === 'warning' || type === 'error') return type === 'error' ? 'destructive' : type
  return 'secondary'
}

const tabItems = [
  { value: 'products', label: '商品管理' },
  { value: 'orders', label: '订单管理' },
  { value: 'consumes', label: '兑换记录' },
  { value: 'mail', label: '邮件配置' },
]

// ---------- 商品 ----------
const products = ref<ShopProduct[]>([])
const productsLoading = ref(false)
const productsError = ref(false)
const productDrawer = ref(false)
const editingProduct = ref<ShopProduct | null>(null)
const productForm = reactive<ShopProductSave>({
  name: '',
  icon: '',
  description: '',
  price: 0,
  status: 1,
  contentText: '',
  contentImage: '',
})
const productNameError = ref('')
const productSaving = ref(false)
const contentUploading = ref(false)
const deleteProductCandidate = ref<ShopProduct | null>(null)
const deleteDialogOpen = computed({
  get: () => deleteProductCandidate.value !== null,
  set: (open: boolean) => {
    if (!open) deleteProductCandidate.value = null
  },
})
const importModal = ref(false)
const importProduct = ref<ShopProduct | null>(null)
const importContent = ref('')
const importing = ref(false)
const importMode = ref<'text' | 'generate'>('text')
const importTabItems = [
  { value: 'text', label: '文本导入' },
  { value: 'generate', label: '自动生成' },
]
const generateCount = ref(100)
const generatePrefix = ref('')
const generating = ref(false)

async function loadProducts() {
  productsLoading.value = true
  productsError.value = false
  try {
    products.value = await getShopProducts()
  } catch {
    productsError.value = true
  } finally {
    productsLoading.value = false
  }
}

function openCreate() {
  editingProduct.value = null
  Object.assign(productForm, {
    name: '',
    icon: '',
    description: '',
    price: 0,
    status: 1,
    contentText: '',
    contentImage: '',
  })
  productNameError.value = ''
  productDrawer.value = true
}

function openEdit(product: ShopProduct) {
  editingProduct.value = product
  Object.assign(productForm, {
    name: product.name,
    icon: product.icon || '',
    description: product.description || '',
    price: Number(product.price),
    status: product.status,
    contentText: product.contentText || '',
    contentImage: product.contentImage || '',
  })
  productNameError.value = ''
  productDrawer.value = true
}

function validateProductName() {
  productNameError.value = productForm.name.trim() ? '' : '请输入商品名'
  return !productNameError.value
}

async function uploadContentImage(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  contentUploading.value = true
  try {
    productForm.contentImage = await uploadFile(file, true, 'shop-content')
    showNotice('图片上传成功')
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    contentUploading.value = false
  }
}

function removeContentImage() {
  productForm.contentImage = ''
}

async function saveProduct() {
  if (!validateProductName()) return
  productSaving.value = true
  try {
    const data: ShopProductSave = { ...productForm }
    if (editingProduct.value) {
      await updateShopProduct(editingProduct.value.id, data)
    } else {
      await createShopProduct(data)
    }
    showNotice(editingProduct.value ? '商品已更新' : '商品已新增')
    productDrawer.value = false
    await loadProducts()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    productSaving.value = false
  }
}

async function removeProduct(id: number) {
  try {
    await deleteShopProduct(id)
    deleteProductCandidate.value = null
    showNotice('商品已删除')
    await loadProducts()
  } catch {
    // 请求拦截器负责即时错误提示。
  }
}

function openImport(product: ShopProduct) {
  importProduct.value = product
  importContent.value = ''
  importMode.value = 'text'
  generateCount.value = 100
  generatePrefix.value = ''
  importModal.value = true
}

async function doImport() {
  if (!importProduct.value) return
  importing.value = true
  try {
    const res = await importShopCardKeys(importProduct.value.id, importContent.value)
    showNotice(`导入成功 ${res.imported} 条`)
    importModal.value = false
    await loadProducts()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    importing.value = false
  }
}

async function doGenerate() {
  if (!importProduct.value) return
  generating.value = true
  try {
    const res = await generateShopCardKeys(
      importProduct.value.id,
      generateCount.value,
      generatePrefix.value || undefined,
    )
    showNotice(`生成成功 ${res.generated} 条`)
    importModal.value = false
    await loadProducts()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    generating.value = false
  }
}

// ---------- 订单 ----------
const orders = ref<ShopOrderVo[]>([])
const ordersLoading = ref(false)
const ordersError = ref(false)
const resendingIds = ref<Set<number>>(new Set())
const busyOrderId = ref<number | null>(null)

async function loadOrders() {
  ordersLoading.value = true
  ordersError.value = false
  try {
    orders.value = await getAllShopOrders()
  } catch {
    ordersError.value = true
  } finally {
    ordersLoading.value = false
  }
}

async function doMarkPaid(id: number) {
  busyOrderId.value = id
  try {
    await markShopOrderPaid(id)
    showNotice('已标记支付并交付卡密')
    await loadOrders()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    busyOrderId.value = null
  }
}

async function doCancel(id: number) {
  busyOrderId.value = id
  try {
    await cancelShopOrder(id)
    showNotice('订单已取消')
    await loadOrders()
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    busyOrderId.value = null
  }
}

async function doResendEmail(id: number) {
  if (resendingIds.value.has(id)) return
  const next = new Set(resendingIds.value)
  next.add(id)
  resendingIds.value = next
  try {
    await resendShopOrderEmail(id)
    showNotice('已重新发送交付邮件')
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    const after = new Set(resendingIds.value)
    after.delete(id)
    resendingIds.value = after
  }
}

// ---------- 兑换记录 / 后台登记 ----------
const consumes = ref<ShopConsumeVo[]>([])
const consumesLoading = ref(false)
const consumesError = ref(false)
const consumeDrawer = ref(false)
const consumeOrder = ref<ShopOrderVo | null>(null)
const consumeNote = ref('')
const consumeSaving = ref(false)

async function loadConsumes() {
  consumesLoading.value = true
  consumesError.value = false
  try {
    consumes.value = await getShopConsumeList()
  } catch {
    consumesError.value = true
  } finally {
    consumesLoading.value = false
  }
}

function openConsume(order: ShopOrderVo) {
  consumeOrder.value = order
  consumeNote.value = ''
  consumeDrawer.value = true
}

async function doConsume() {
  if (!consumeOrder.value) return
  consumeSaving.value = true
  try {
    await consumeShopByAdmin({
      orderId: consumeOrder.value.id,
      exchangeNote: consumeNote.value.trim() || undefined,
    })
    showNotice('已登记核销')
    consumeDrawer.value = false
    await Promise.all([loadOrders(), loadConsumes()])
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    consumeSaving.value = false
  }
}

// ---------- 邮件配置 ----------
const mailConfig = ref<ShopMailConfigVO>({
  mailEnabled: false,
  mailHost: 'smtp.qq.com',
  mailPort: 465,
  mailUsername: '',
  mailPassword: '',
  mailSsl: true,
})
const mailLoading = ref(false)
const mailSaving = ref(false)
const mailError = ref(false)

async function loadMailConfig() {
  mailLoading.value = true
  mailError.value = false
  try {
    mailConfig.value = await getShopMailConfig()
  } catch {
    mailError.value = true
  } finally {
    mailLoading.value = false
  }
}

async function saveMailConfig() {
  mailSaving.value = true
  try {
    await updateShopMailConfig(mailConfig.value)
    showNotice('邮件配置已保存，立即生效')
  } catch {
    // 请求拦截器负责即时错误提示。
  } finally {
    mailSaving.value = false
  }
}

const currentTab = computed({
  get: () => activeTab.value,
  set: (value: string | undefined) => {
    activeTab.value = value || 'products'
    if (activeTab.value === 'products' && productsError.value) void loadProducts()
    if (activeTab.value === 'orders' && ordersError.value) void loadOrders()
    if (activeTab.value === 'consumes' && consumesError.value) void loadConsumes()
    if (activeTab.value === 'mail') void loadMailConfig()
  },
})

onMounted(() => {
  void loadProducts()
  void loadOrders()
  void loadConsumes()
})
</script>

<template>
  <main class="mx-auto flex w-full max-w-7xl flex-col gap-5">
    <header class="flex flex-col gap-1 border-b border-border pb-4">
      <h1 class="m-0 text-2xl font-semibold text-foreground">商城管理</h1>
      <p class="m-0 text-sm text-muted-foreground">管理商品、卡密、订单履约、核销登记和邮件交付。</p>
    </header>

    <p v-if="notice" role="status" class="m-0 rounded-md border border-solid border-border bg-muted/40 px-3 py-2 text-sm text-foreground">
      {{ notice }}
    </p>

    <Tabs v-model="currentTab" :items="tabItems">
      <template #content-products>
        <section class="flex flex-col gap-3">
          <div class="flex flex-wrap items-center justify-between gap-3">
            <p class="m-0 text-sm text-muted-foreground">商品 CRUD 与卡密文本导入（每行一条）</p>
            <Button size="sm" @click="openCreate">新增商品</Button>
          </div>
          <ErrorState v-if="productsError" @retry="loadProducts" />
          <div v-else-if="productsLoading" class="space-y-2"><Skeleton v-for="i in 5" :key="i" class="h-12 w-full" /></div>
          <Empty v-else-if="products.length === 0" title="暂无商品" description="新增商品后可导入或自动生成卡密" />
          <div v-else class="overflow-x-auto rounded-lg border border-solid border-border">
            <table class="w-full min-w-[680px] border-collapse text-left text-sm">
              <thead class="bg-muted/50 text-xs text-muted-foreground">
                <tr><th class="px-3 py-3">ID</th><th class="px-3 py-3">名称</th><th class="px-3 py-3">价格</th><th class="px-3 py-3">库存</th><th class="px-3 py-3">状态</th><th class="px-3 py-3">操作</th></tr>
              </thead>
              <tbody>
                <tr v-for="p in products" :key="p.id" class="border-t border-border">
                  <td class="px-3 py-3 text-muted-foreground">{{ p.id }}</td>
                  <td class="px-3 py-3 font-medium text-foreground">{{ p.name }}</td>
                  <td class="px-3 py-3 text-foreground">{{ p.price }}</td>
                  <td class="px-3 py-3 text-foreground">{{ p.stock }}</td>
                  <td class="px-3 py-3"><Badge :variant="p.status === 1 ? 'success' : 'secondary'">{{ p.status === 1 ? '上架' : '下架' }}</Badge></td>
                  <td class="px-3 py-3">
                    <div class="flex flex-wrap gap-1.5">
                      <Button size="sm" variant="outline" @click="openImport(p)">导入卡密</Button>
                      <Button size="sm" variant="outline" @click="openEdit(p)">编辑</Button>
                      <Button size="sm" variant="ghost" class="text-destructive" @click="deleteProductCandidate = p">删除</Button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </template>

      <template #content-orders>
        <section class="flex flex-col gap-3">
          <p class="m-0 text-sm text-muted-foreground">标记已支付即交付卡密并发送邮件；已交付订单可登记核销或补发邮件。</p>
          <ErrorState v-if="ordersError" @retry="loadOrders" />
          <div v-else-if="ordersLoading" class="space-y-2"><Skeleton v-for="i in 5" :key="i" class="h-12 w-full" /></div>
          <Empty v-else-if="orders.length === 0" title="暂无订单" description="买家下单后将在此展示" />
          <div v-else class="overflow-x-auto rounded-lg border border-solid border-border">
            <table class="w-full min-w-[980px] border-collapse text-left text-sm">
              <thead class="bg-muted/50 text-xs text-muted-foreground">
                <tr><th class="px-3 py-3">订单号</th><th class="px-3 py-3">商品</th><th class="px-3 py-3">买家邮箱</th><th class="px-3 py-3">状态</th><th class="px-3 py-3">卡密钥</th><th class="px-3 py-3">下单时间</th><th class="px-3 py-3">操作</th></tr>
              </thead>
              <tbody>
                <tr v-for="row in orders" :key="row.id" class="border-t border-border">
                  <td class="break-all px-3 py-3 text-foreground">{{ row.orderNo }}</td>
                  <td class="px-3 py-3 text-foreground">{{ row.productName }}</td>
                  <td class="break-all px-3 py-3 text-foreground">{{ row.buyerEmail }}</td>
                  <td class="px-3 py-3"><Badge :variant="orderBadgeVariant(row.status)">{{ ORDER_STATUS[row.status]?.label || row.status }}</Badge></td>
                  <td class="break-all px-3 py-3 text-xs text-foreground">{{ row.cardNo || '-' }}</td>
                  <td class="whitespace-nowrap px-3 py-3 text-muted-foreground">{{ formatTime(row.createTime) }}</td>
                  <td class="px-3 py-3">
                    <div v-if="row.status === 0" class="flex flex-wrap gap-1.5">
                      <Button size="sm" :disabled="busyOrderId === row.id" @click="doMarkPaid(row.id)">标记已支付</Button>
                      <Button size="sm" variant="outline" :disabled="busyOrderId === row.id" @click="doCancel(row.id)">取消</Button>
                    </div>
                    <div v-else-if="row.status === 1" class="flex flex-wrap gap-1.5">
                      <Button size="sm" variant="outline" @click="openConsume(row)">登记核销</Button>
                      <Button size="sm" variant="outline" :disabled="resendingIds.has(row.id)" @click="doResendEmail(row.id)">{{ resendingIds.has(row.id) ? '发送中...' : '补发邮件' }}</Button>
                    </div>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
        </section>
      </template>

      <template #content-consumes>
        <section class="flex flex-col gap-3">
          <p class="m-0 text-sm text-muted-foreground">买家前台兑换与后台兜底登记的核销单据。</p>
          <ErrorState v-if="consumesError" @retry="loadConsumes" />
          <div v-else-if="consumesLoading" class="space-y-2"><Skeleton v-for="i in 5" :key="i" class="h-12 w-full" /></div>
          <Empty v-else-if="consumes.length === 0" title="暂无兑换记录" description="核销单据将在此展示" />
          <div v-else class="overflow-x-auto rounded-lg border border-solid border-border">
            <table class="w-full min-w-[660px] border-collapse text-left text-sm">
              <thead class="bg-muted/50 text-xs text-muted-foreground"><tr><th class="px-3 py-3">ID</th><th class="px-3 py-3">订单号</th><th class="px-3 py-3">所得说明</th><th class="px-3 py-3">登记人</th><th class="px-3 py-3">核销时间</th></tr></thead>
              <tbody><tr v-for="row in consumes" :key="row.id" class="border-t border-border"><td class="px-3 py-3 text-muted-foreground">{{ row.id }}</td><td class="break-all px-3 py-3 text-foreground">{{ row.orderNo }}</td><td class="px-3 py-3 text-foreground">{{ row.exchangeNote || '-' }}</td><td class="px-3 py-3 text-foreground">{{ row.operatorName }}</td><td class="whitespace-nowrap px-3 py-3 text-muted-foreground">{{ formatTime(row.createTime) }}</td></tr></tbody>
            </table>
          </div>
        </section>
      </template>

      <template #content-mail>
        <section class="flex max-w-2xl flex-col gap-5">
          <div v-if="mailLoading" class="space-y-2"><Skeleton v-for="i in 6" :key="i" class="h-10 w-full" /></div>
          <ErrorState v-else-if="mailError" title="邮件配置加载失败" @retry="loadMailConfig" />
          <form v-else class="flex flex-col gap-5 rounded-lg border border-solid border-border bg-card p-5" @submit.prevent="saveMailConfig">
            <label class="flex items-center gap-3 text-sm font-medium text-foreground"><input v-model="mailConfig.mailEnabled" type="checkbox" class="ui-focus" /><span>邮件交付</span><span class="text-xs font-normal text-muted-foreground">{{ mailConfig.mailEnabled ? '已开启（真实发送）' : '已关闭（仅日志）' }}</span></label>
            <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">SMTP 服务器<Input v-model="mailConfig.mailHost" placeholder="如 smtp.qq.com、smtp.163.com" /></label>
            <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">端口<Input v-model="mailConfig.mailPort" type="number" min="1" max="65535" /><span class="text-xs font-normal text-muted-foreground">常用 465(SSL) 或 587(STARTTLS)</span></label>
            <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">发件人账号<Input v-model="mailConfig.mailUsername" placeholder="如 xxx@qq.com" /></label>
            <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">授权码<Input v-model="mailConfig.mailPassword" type="password" placeholder="留空则不更新原值" /><span class="text-xs font-normal text-muted-foreground">非登录密码。QQ邮箱：设置→账户→POP3/SMTP→开启后获取</span></label>
            <label class="flex items-center gap-3 text-sm font-medium text-foreground"><input v-model="mailConfig.mailSsl" type="checkbox" class="ui-focus" /><span>SSL</span><span class="text-xs font-normal text-muted-foreground">{{ mailConfig.mailSsl ? 'SSL（465 端口）' : 'STARTTLS（587 端口）' }}</span></label>
            <div class="flex justify-end border-t border-border pt-4"><Button type="submit" :disabled="mailSaving">{{ mailSaving ? '保存中...' : '保存并生效' }}</Button></div>
          </form>
        </section>
      </template>
    </Tabs>

    <Drawer v-model:open="productDrawer" :title="editingProduct ? '编辑商品' : '新增商品'" class="w-[min(30rem,calc(100%-3rem))]">
      <div class="flex min-h-full flex-col gap-5">
      <form class="flex flex-1 flex-col gap-5" @submit.prevent="saveProduct">
        <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">商品名<Input v-model="productForm.name" placeholder="例如：90天黄金会员" :aria-invalid="!!productNameError" @blur="validateProductName" /></label>
        <p v-if="productNameError" role="alert" class="m-0 text-xs text-destructive">{{ productNameError }}</p>
        <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">图标 URL<Input v-model="productForm.icon" placeholder="可留空" /></label>
        <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">商品描述<Textarea v-model="productForm.description" :rows="3" placeholder="可留空" /></label>
        <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">兑换内容 · 文本<Textarea v-model="productForm.contentText" :rows="2" placeholder="核销成功后展示给买家，如链接地址；可留空" /></label>
        <div class="flex flex-col gap-2"><span class="text-sm font-medium text-foreground">兑换内容 · 图片</span><div class="flex items-center gap-2"><label class="cursor-pointer rounded-md border border-solid border-input px-3 py-2 text-sm text-foreground"><input class="sr-only" type="file" accept="image/*" :disabled="contentUploading" @change="uploadContentImage" />{{ contentUploading ? '上传中...' : productForm.contentImage ? '重新上传' : '上传图片' }}</label><Button v-if="productForm.contentImage" variant="ghost" size="sm" class="text-destructive" @click="removeContentImage">移除</Button></div><img v-if="productForm.contentImage" :src="productForm.contentImage" alt="兑换内容预览" class="max-h-48 max-w-full rounded-md border border-solid border-border object-contain" /></div>
        <label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">单价<Input v-model="productForm.price" type="number" min="0" step="0.01" /></label>
        <label class="flex items-center gap-2 text-sm font-medium text-foreground"><input type="checkbox" class="ui-focus" :checked="productForm.status === 1" @change="productForm.status = ($event.target as HTMLInputElement).checked ? 1 : 0" />上架</label>
      </form>
      <div class="mt-auto flex justify-end gap-2 border-t border-border pt-4">
        <Button variant="outline" @click="productDrawer = false">取消</Button>
        <Button :disabled="productSaving" @click="saveProduct">{{ productSaving ? '保存中...' : '保存' }}</Button>
      </div>
      </div>
    </Drawer>

    <Dialog v-model:open="importModal" :title="`导入卡密 · ${importProduct?.name || ''}`">
      <Tabs v-model="importMode" :items="importTabItems">
        <template #content-text><div class="flex flex-col gap-3"><p class="m-0 rounded-md bg-muted p-3 text-xs text-muted-foreground">每行一条卡密钥，重复与已存在将自动跳过。</p><Textarea v-model="importContent" :rows="8" placeholder="ABCD-1234&#10;EFGH-5678" /></div></template>
        <template #content-generate><div class="flex flex-col gap-3"><p class="m-0 rounded-md bg-muted p-3 text-xs text-muted-foreground">固定 16 位分组（4-4-4-4），字符池：大写字母 + 数字（去易混淆 O/0/I/1）。</p><label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">生成数量<Input v-model="generateCount" type="number" min="1" max="10000" /></label><label class="flex flex-col gap-1.5 text-sm font-medium text-foreground">前缀（可选）<Input v-model="generatePrefix" placeholder="例如 VIP-" /></label></div></template>
      </Tabs>
      <template #footer><Button variant="outline" @click="importModal = false">取消</Button><Button v-if="importMode === 'text'" :disabled="importing" @click="doImport">{{ importing ? '导入中...' : '导入' }}</Button><Button v-else :disabled="generating" @click="doGenerate">{{ generating ? '生成中...' : '生成' }}</Button></template>
    </Dialog>

    <Drawer v-model:open="consumeDrawer" :title="`登记核销 · ${consumeOrder?.orderNo || ''}`" class="w-[min(30rem,calc(100%-3rem))]">
      <div class="flex min-h-full flex-col gap-5">
      <div class="rounded-md border border-solid border-warning/30 bg-warning/10 p-3 text-sm text-foreground">买家已在别处兑换时，由后台代为登记核销此订单。</div>
      <label class="mt-4 flex flex-col gap-2 text-sm font-medium text-foreground">兑换所得说明<Textarea v-model="consumeNote" :rows="3" placeholder="例如：线下已激活会员" /></label>
      <div class="mt-auto flex justify-end gap-2 border-t border-border pt-4"><Button variant="outline" @click="consumeDrawer = false">取消</Button><Button :disabled="consumeSaving" @click="doConsume">{{ consumeSaving ? '提交中...' : '确认核销' }}</Button></div>
      </div>
    </Drawer>

    <Dialog v-model:open="deleteDialogOpen" title="删除商品" description="删除将清除未售卡密，此操作无法撤销。">
      <p class="m-0 text-sm text-muted-foreground">确定删除商品“{{ deleteProductCandidate?.name }}”？</p>
      <template #footer>
        <Button variant="outline" @click="deleteProductCandidate = null">取消</Button>
        <Button variant="destructive" @click="deleteProductCandidate && removeProduct(deleteProductCandidate.id)">确定删除</Button>
      </template>
    </Dialog>
  </main>
</template>
