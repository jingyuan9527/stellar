<script setup lang="ts">
import { h, onMounted, reactive, ref } from 'vue'
import {
  NButton, NDataTable, NDrawer, NDrawerContent, NForm, NFormItem, NInput, NInputNumber,
  NSpace, NSwitch, NSpin, NTabPane, NTabs, NTag, useMessage, NPopconfirm, NModal, NAlert,
  NUpload, NImage,
} from 'naive-ui'
import type { DataTableColumns, FormInst, FormRules, UploadCustomRequestOptions } from 'naive-ui'
import {
  getShopProducts, createShopProduct, updateShopProduct, deleteShopProduct, importShopCardKeys, generateShopCardKeys,
  getAllShopOrders, markShopOrderPaid, cancelShopOrder, resendShopOrderEmail, getShopConsumeList, consumeShopByAdmin,
  getShopMailConfig, updateShopMailConfig,
} from '@/api/shop'
import type { ShopProduct, ShopProductSave, ShopOrderVo, ShopConsumeVo, ShopMailConfigVO } from '@/types/api'
import { uploadFile } from '@/api/file'
import { formatTime } from '@/utils/format'
import { useIsMobile } from '@/composables/useBreakpoint'
import { useResponsiveColumns } from '@/composables/useResponsiveColumns'
import StateError from '@/components/StateError.vue'
import BrandEmpty from '@/components/BrandEmpty.vue'

const message = useMessage()
const isMobile = useIsMobile()

const activeTab = ref('products')

// ---------- 商品 ----------
const products = ref<ShopProduct[]>([])
const productsLoading = ref(false)
const productsError = ref(false)

const productDrawer = ref(false)
const editingProduct = ref<ShopProduct | null>(null)
const productForm = reactive<ShopProductSave>({ name: '', icon: '', description: '', price: 0, status: 1, contentText: '', contentImage: '' })
const productFormRef = ref<FormInst | null>(null)
const productSaving = ref(false)
const contentUploading = ref(false)

const productRules: FormRules = {
  name: [{ required: true, message: '请输入商品名', trigger: 'blur' }],
}

const importModal = ref(false)
const importProduct = ref<ShopProduct | null>(null)
const importContent = ref('')
const importing = ref(false)
const importMode = ref<'text' | 'generate'>('text')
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
  Object.assign(productForm, { name: '', icon: '', description: '', price: 0, status: 1, contentText: '', contentImage: '' })
  productDrawer.value = true
}

function openEdit(p: ShopProduct) {
  editingProduct.value = p
  Object.assign(productForm, {
    name: p.name,
    icon: p.icon || '',
    description: p.description || '',
    price: Number(p.price),
    status: p.status,
    contentText: p.contentText || '',
    contentImage: p.contentImage || '',
  })
  productDrawer.value = true
}

// 兑换内容图片：买家核销后可见，需公开可读，故 isPublic=true
async function uploadContentImage({ file, onFinish, onError }: UploadCustomRequestOptions) {
  const f = file.file as File
  if (!f) {
    onError()
    return
  }
  contentUploading.value = true
  try {
    productForm.contentImage = await uploadFile(f, true, 'shop-content')
    message.success('图片上传成功')
    onFinish()
  } catch {
    onError()
  } finally {
    contentUploading.value = false
  }
}

function removeContentImage() {
  productForm.contentImage = ''
}

async function saveProduct(e: Event) {
  e.preventDefault()
  try {
    await productFormRef.value?.validate()
  } catch {
    return
  }
  productSaving.value = true
  try {
    const data: ShopProductSave = { ...productForm }
    if (editingProduct.value) {
      await updateShopProduct(editingProduct.value.id, data)
    } else {
      await createShopProduct(data)
    }
    message.success(editingProduct.value ? '已更新' : '已新增')
    productDrawer.value = false
    loadProducts()
  } finally {
    productSaving.value = false
  }
}

async function removeProduct(id: number) {
  try {
    await deleteShopProduct(id)
    message.success('已删除')
    loadProducts()
  } catch {
    /* 拦截器已提示 */
  }
}

function openImport(p: ShopProduct) {
  importProduct.value = p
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
    message.success(`导入成功 ${res.imported} 条`)
    importModal.value = false
    loadProducts()
  } finally {
    importing.value = false
  }
}

async function doGenerate() {
  if (!importProduct.value) return
  generating.value = true
  try {
    const res = await generateShopCardKeys(importProduct.value.id, generateCount.value, generatePrefix.value || undefined)
    message.success(`生成成功 ${res.generated} 条`)
    importModal.value = false
    loadProducts()
  } finally {
    generating.value = false
  }
}

const allProductColumns: DataTableColumns<ShopProduct> = [
  { title: 'ID', key: 'id', width: 60 },
  { title: '名称', key: 'name', minWidth: 140 },
  { title: '价格', key: 'price', width: 90 },
  { title: '库存', key: 'stock', width: 70 },
  {
    title: '状态', key: 'status', width: 80,
    render: (row) => h(NTag, { type: row.status === 1 ? 'success' : 'default', size: 'small' }, { default: () => row.status === 1 ? '上架' : '下架' }),
  },
  {
    title: '操作', key: 'actions', width: 230,
    render: (row) => h(NSpace, { size: 4 }, {
      default: () => [
        h(NButton, { size: 'small', onClick: () => openImport(row) }, { default: () => '导入卡密' }),
        h(NButton, { size: 'small', onClick: () => openEdit(row) }, { default: () => '编辑' }),
        h(NPopconfirm, { onPositiveClick: () => removeProduct(row.id) }, {
          trigger: () => h(NButton, { size: 'small', type: 'error', tertiary: true }, { default: () => '删除' }),
          default: () => '删除将清除未售卡密，确定？',
        }),
      ],
    }),
  },
]
// 移动端裁剪：ID/库存为辅助信息，操作与名称/价格保留
const productColumns = useResponsiveColumns(allProductColumns, new Set(['id', 'stock']), isMobile)

// ---------- 订单 ----------
const orders = ref<ShopOrderVo[]>([])
const ordersLoading = ref(false)
const ordersError = ref(false)

const ORDER_STATUS: Record<number, { label: string; type: 'default' | 'warning' | 'success' | 'error' }> = {
  0: { label: '待支付', type: 'warning' },
  1: { label: '已交付', type: 'success' },
  2: { label: '已核销', type: 'default' },
  3: { label: '已取消', type: 'error' },
}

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
  try {
    await markShopOrderPaid(id)
    message.success('已标记支付并交付卡密')
    loadOrders()
  } catch {
    /* 拦截器已提示 */
  }
}

async function doCancel(id: number) {
  try {
    await cancelShopOrder(id)
    message.success('订单已取消')
    loadOrders()
  } catch {
    /* 拦截器已提示 */
  }
}

const resendingIds = ref<Set<number>>(new Set())

async function doResendEmail(id: number) {
  if (resendingIds.value.has(id)) return
  resendingIds.value.add(id)
  try {
    await resendShopOrderEmail(id)
    message.success('已重新发送交付邮件')
  } catch {
    /* 拦截器已提示 */
  } finally {
    resendingIds.value.delete(id)
  }
}

const allOrderColumns: DataTableColumns<ShopOrderVo> = [
  { title: '订单号', key: 'orderNo', width: 130 },
  { title: '商品', key: 'productName', width: 110 },
  { title: '买家邮箱', key: 'buyerEmail', minWidth: 170 },
  {
    title: '状态', key: 'status', width: 90,
    render: (row) => h(NTag, { type: ORDER_STATUS[row.status]?.type || 'default', size: 'small' }, { default: () => ORDER_STATUS[row.status]?.label || row.status }),
  },
  { title: '卡密钥', key: 'cardNo', minWidth: 150, render: (row) => row.cardNo ? h('code', { class: 'card-code' }, row.cardNo) : '-' },
  { title: '下单时间', key: 'createTime', width: 160, render: (row) => formatTime(row.createTime) },
  {
    title: '操作', key: 'actions', width: 190,
    render: (row) => {
      if (row.status === 0) {
        return h(NSpace, { size: 4 }, {
          default: () => [
            h(NButton, { size: 'small', type: 'primary', onClick: () => doMarkPaid(row.id) }, { default: () => '标记已支付' }),
            h(NButton, { size: 'small', onClick: () => doCancel(row.id) }, { default: () => '取消' }),
          ],
        })
      }
      if (row.status === 1) {
        return h(NSpace, { size: 4 }, {
          default: () => [
            h(NButton, { size: 'small', type: 'warning', onClick: () => openConsume(row) }, { default: () => '登记核销' }),
            h(NButton, { size: 'small', loading: resendingIds.value.has(row.id), onClick: () => doResendEmail(row.id) }, { default: () => '补发邮件' }),
          ],
        })
      }
      return null
    },
  },
]
// 移动端裁剪：卡密/时间列让位给状态与操作
const orderColumns = useResponsiveColumns(allOrderColumns, new Set(['cardNo', 'createTime']), isMobile)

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
    await consumeShopByAdmin({ orderId: consumeOrder.value.id, exchangeNote: consumeNote.value.trim() || undefined })
    message.success('已登记核销')
    consumeDrawer.value = false
    loadOrders()
    loadConsumes()
  } finally {
    consumeSaving.value = false
  }
}

const allConsumeColumns: DataTableColumns<ShopConsumeVo> = [
  { title: 'ID', key: 'id', width: 70 },
  { title: '订单号', key: 'orderNo', width: 130 },
  { title: '所得说明', key: 'exchangeNote', minWidth: 200 },
  { title: '登记人', key: 'operatorName', width: 100 },
  { title: '核销时间', key: 'createTime', width: 160, render: (row) => formatTime(row.createTime) },
]
// 移动端裁剪：ID/时间为辅助信息
const consumeColumns = useResponsiveColumns(allConsumeColumns, new Set(['id', 'createTime']), isMobile)

// ---------- 邮件配置 ----------
const mailConfig = ref<ShopMailConfigVO>({
  mailEnabled: false,
  adminUsers: 'admin',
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
  }
  finally { mailLoading.value = false }
}

async function saveMailConfig() {
  mailSaving.value = true
  try {
    await updateShopMailConfig(mailConfig.value)
    message.success('保存成功，立即生效')
  } catch { /* 拦截器已提示 */ }
  finally { mailSaving.value = false }
}

onMounted(() => {
  loadProducts()
  loadOrders()
  loadConsumes()
})

function onTabChange(name: string | number) {
  activeTab.value = String(name)
  if (name === 'products' && productsError.value) loadProducts()
  if (name === 'orders' && ordersError.value) loadOrders()
  if (name === 'consumes' && consumesError.value) loadConsumes()
  if (name === 'mail') loadMailConfig()
}
</script>

<template>
  <div class="shop-admin">
    <n-tabs v-model:value="activeTab" type="line" animated @update:value="onTabChange">
      <n-tab-pane name="products" tab="商品管理">
        <n-space justify="space-between" class="tab-tip-row">
          <span class="tab-tip">商品 CRUD 与卡密文本导入（每行一条）</span>
          <n-button type="primary" @click="openCreate">新增商品</n-button>
        </n-space>

        <StateError v-if="productsError" @retry="loadProducts" />
        <n-data-table
          v-else
          :columns="productColumns"
          :data="products"
          :loading="productsLoading"
          :bordered="false"
          size="small"
          :scroll-x="680"
        >
          <template #empty>
            <BrandEmpty size="small" title="暂无商品" description="新增商品后可导入或自动生成卡密" />
          </template>
        </n-data-table>
      </n-tab-pane>

      <n-tab-pane name="orders" tab="订单管理">
        <div class="tab-tip-row">
          <span class="tab-tip">标记已支付即交付卡密并发送邮件（模拟支付网关）</span>
        </div>
        <StateError v-if="ordersError" @retry="loadOrders" />
        <n-data-table
          v-else
          :columns="orderColumns"
          :data="orders"
          :loading="ordersLoading"
          :bordered="false"
          size="small"
          :scroll-x="980"
        >
          <template #empty>
            <BrandEmpty size="small" title="暂无订单" description="买家下单后将在此展示" />
          </template>
        </n-data-table>
      </n-tab-pane>

      <n-tab-pane name="consumes" tab="兑换记录">
        <div class="tab-tip-row">
          <span class="tab-tip">买家前台兑换与后台兜底登记的核销单据</span>
        </div>
        <StateError v-if="consumesError" @retry="loadConsumes" />
        <n-data-table
          v-else
          :columns="consumeColumns"
          :data="consumes"
          :loading="consumesLoading"
          :bordered="false"
          size="small"
          :scroll-x="660"
        >
          <template #empty>
            <BrandEmpty size="small" title="暂无兑换记录" description="核销单据将在此展示" />
          </template>
        </n-data-table>
      </n-tab-pane>

      <n-tab-pane name="mail" tab="邮件配置">
        <n-spin :show="mailLoading" class="mail-spin">
          <StateError v-if="mailError" title="邮件配置加载失败" @retry="loadMailConfig" />
          <template v-else>
            <n-form label-placement="left" label-width="120" style="max-width: 560px">
              <n-form-item label="邮件交付">
                <n-switch v-model:value="mailConfig.mailEnabled" />
                <span class="form-hint">{{ mailConfig.mailEnabled ? '已开启（真实发送）' : '已关闭（仅日志）' }}</span>
              </n-form-item>
              <n-form-item label="管理员账号">
                <n-input v-model:value="mailConfig.adminUsers" placeholder="逗号分隔，如 admin,root" />
              </n-form-item>
              <n-form-item label="SMTP 服务器">
                <n-input v-model:value="mailConfig.mailHost" placeholder="如 smtp.qq.com、smtp.163.com" />
              </n-form-item>
              <n-form-item label="端口">
                <n-input-number v-model:value="mailConfig.mailPort" :min="1" :max="65535" style="width: 100%" />
                <span class="form-hint form-hint-block">常用 465(SSL) 或 587(STARTTLS)</span>
              </n-form-item>
              <n-form-item label="发件人账号">
                <n-input v-model:value="mailConfig.mailUsername" placeholder="如 xxx@qq.com" />
              </n-form-item>
              <n-form-item label="授权码">
                <n-input v-model:value="mailConfig.mailPassword" type="password" show-password-on="click" placeholder="留空则不更新原值" />
                <span class="form-hint form-hint-block">非登录密码。QQ邮箱：设置→账户→POP3/SMTP→开启后获取</span>
              </n-form-item>
              <n-form-item label="SSL">
                <n-switch v-model:value="mailConfig.mailSsl" />
                <span class="form-hint">{{ mailConfig.mailSsl ? 'SSL（465 端口）' : 'STARTTLS（587 端口）' }}</span>
              </n-form-item>
            </n-form>
            <n-space justify="end" class="mail-actions">
              <n-button type="primary" :loading="mailSaving" :disabled="mailLoading" @click="saveMailConfig">保存并生效</n-button>
            </n-space>
          </template>
        </n-spin>
      </n-tab-pane>
    </n-tabs>

    <!-- 商品编辑抽屉 -->
    <n-drawer v-model:show="productDrawer" :width="isMobile ? '100%' : 460" placement="right">
      <n-drawer-content :title="editingProduct ? '编辑商品' : '新增商品'" closable>
        <n-form ref="productFormRef" :model="productForm" :rules="productRules" label-placement="top" @submit.prevent="saveProduct">
          <n-form-item label="商品名" path="name">
            <n-input v-model:value="productForm.name" placeholder="例如：90天黄金会员" clearable @keyup.enter="saveProduct" />
          </n-form-item>
          <n-form-item label="图标 URL">
            <n-input v-model:value="productForm.icon" placeholder="可留空" clearable />
          </n-form-item>
          <n-form-item label="商品描述">
            <n-input v-model:value="productForm.description" type="textarea" :rows="3" placeholder="可留空" clearable />
          </n-form-item>
          <n-form-item label="兑换内容 · 文本">
            <n-input
              v-model:value="productForm.contentText"
              type="textarea"
              :rows="2"
              placeholder="核销成功后展示给买家，如链接地址；可留空"
              clearable
            />
          </n-form-item>
          <n-form-item label="兑换内容 · 图片">
            <n-space vertical :size="8" style="width: 100%">
              <n-space align="center" :size="12">
                <n-upload :custom-request="uploadContentImage" :show-file-list="false" accept="image/*">
                  <n-button :loading="contentUploading">{{ productForm.contentImage ? '重新上传' : '上传图片' }}</n-button>
                </n-upload>
                <n-button v-if="productForm.contentImage" quaternary type="error" size="small" @click="removeContentImage">移除</n-button>
              </n-space>
              <n-image v-if="productForm.contentImage" :src="productForm.contentImage" width="160" object-fit="contain" />
            </n-space>
          </n-form-item>
          <n-form-item label="单价">
            <n-input-number v-model:value="productForm.price" :min="0" :precision="2" style="width: 100%" />
          </n-form-item>
          <n-form-item label="上架">
            <n-switch v-model:value="productForm.status" :checked-value="1" :unchecked-value="0" />
          </n-form-item>
        </n-form>
        <template #footer>
          <n-space justify="end">
            <n-button @click="productDrawer = false">取消</n-button>
            <n-button type="primary" :loading="productSaving" @click="saveProduct">保存</n-button>
          </n-space>
        </template>
      </n-drawer-content>
    </n-drawer>

    <!-- 卡密导入弹窗 -->
    <n-modal v-model:show="importModal" preset="card" :title="`导入卡密 · ${importProduct?.name || ''}`" style="width: min(92vw, 520px)">
      <n-tabs v-model:value="importMode" type="line" animated>
        <n-tab-pane name="text" tab="文本导入">
          <n-alert type="info" class="modal-alert">每行一条卡密钥，重复与已存在将自动跳过</n-alert>
          <n-input v-model:value="importContent" type="textarea" :rows="8" placeholder="ABCD-1234&#10;EFGH-5678" clearable />
        </n-tab-pane>
        <n-tab-pane name="generate" tab="自动生成">
          <n-alert type="info" class="modal-alert">固定 16 位分组（4-4-4-4），字符池：大写字母 + 数字（去易混淆 O/0/I/1）</n-alert>
          <n-form label-placement="left" label-width="90">
            <n-form-item label="生成数量">
              <n-input-number v-model:value="generateCount" :min="1" :max="10000" style="width: 100%" />
            </n-form-item>
            <n-form-item label="前缀（可选）">
              <n-input v-model:value="generatePrefix" placeholder="例如 VIP-" clearable />
            </n-form-item>
          </n-form>
        </n-tab-pane>
      </n-tabs>
      <template #footer>
        <n-space justify="end">
          <n-button @click="importModal = false">取消</n-button>
          <n-button type="primary" :loading="importing" v-if="importMode === 'text'" @click="doImport">导入</n-button>
          <n-button type="primary" :loading="generating" v-else @click="doGenerate">生成</n-button>
        </n-space>
      </template>
    </n-modal>

    <!-- 后台登记核销抽屉 -->
    <n-drawer v-model:show="consumeDrawer" :width="isMobile ? '100%' : 460" placement="right">
      <n-drawer-content :title="`登记核销 · ${consumeOrder?.orderNo || ''}`" closable>
        <n-alert type="warning" class="modal-alert">买家已在别处兑换时，由后台代为登记核销此订单</n-alert>
        <n-form label-placement="top">
          <n-form-item label="兑换所得说明">
            <n-input v-model:value="consumeNote" type="textarea" :rows="3" placeholder="例如：线下已激活会员" clearable />
          </n-form-item>
        </n-form>
        <template #footer>
          <n-space justify="end">
            <n-button @click="consumeDrawer = false">取消</n-button>
            <n-button type="primary" :loading="consumeSaving" @click="doConsume">确认核销</n-button>
          </n-space>
        </template>
      </n-drawer-content>
    </n-drawer>
  </div>
</template>

<style scoped>
.shop-admin {
  display: flex;
  flex-direction: column;
  gap: var(--sp-4);
}

.tab-tip-row {
  margin-bottom: var(--sp-3);
}

.tab-tip {
  font-size: var(--fs-sm);
  color: var(--c-text-3);
}

.form-hint {
  font-size: var(--fs-xs);
  color: var(--c-text-3);
  margin-left: var(--sp-2);
}

.form-hint-block {
  display: block;
  width: 100%;
  margin-top: var(--sp-1);
  margin-left: 0;
}

.mail-spin {
  padding-top: var(--sp-6);
  min-height: 200px;
}

.mail-actions {
  margin-top: var(--sp-4);
}

.modal-alert {
  margin-bottom: var(--sp-3);
}
</style>
