import { request } from './request'
import type {
  ShopAdminConsumeDto,
  ShopConsumeDto,
  ShopConsumeVo,
  ShopMailConfigVO,
  ShopOrderCreate,
  ShopOrderVo,
  ShopProduct,
  ShopProductSave,
} from '@/types/api'

// ===== 商品 =====

/** 游客可浏览的上架商品列表 */
export function getShopProductsOnShelf() {
  return request<ShopProduct[]>({ url: '/shop/product/on-shelf', method: 'get' })
}

/** 后台商品全量列表（含下架，需 admin） */
export function getShopProducts() {
  return request<ShopProduct[]>({ url: '/shop/product', method: 'get' })
}

export function createShopProduct(data: ShopProductSave) {
  return request<void>({ url: '/shop/product', method: 'post', data })
}

export function updateShopProduct(id: number, data: ShopProductSave) {
  return request<void>({ url: `/shop/product/${id}`, method: 'put', data })
}

export function deleteShopProduct(id: number) {
  return request<void>({ url: `/shop/product/${id}`, method: 'delete' })
}

/** 卡密批量导入（文本粘贴） */
export function importShopCardKeys(id: number, content: string) {
  return request<{ imported: number }>({
    url: `/shop/product/${id}/card-keys/import`,
    method: 'post',
    data: { content },
  })
}

/** 自动生成卡密（固定 16 位 4-4-4-4 分组，可选前缀） */
export function generateShopCardKeys(id: number, count: number, prefix?: string) {
  return request<{ generated: number }>({
    url: `/shop/product/${id}/card-keys/generate`,
    method: 'post',
    data: { count, prefix: prefix || '' },
  })
}

// ===== 订单 =====

export function placeShopOrder(data: ShopOrderCreate) {
  return request<ShopOrderVo>({ url: '/shop/order', method: 'post', data })
}

export function getMyShopOrders() {
  return request<ShopOrderVo[]>({ url: '/shop/order/mine', method: 'get' })
}

export function getShopOrderDetail(id: number) {
  return request<ShopOrderVo>({ url: `/shop/order/${id}`, method: 'get' })
}

export function markShopOrderPaid(id: number) {
  return request<ShopOrderVo>({ url: `/shop/order/${id}/mark-paid`, method: 'post' })
}

/** 补发交付邮件（已交付订单） */
export function resendShopOrderEmail(id: number) {
  return request<void>({ url: `/shop/order/${id}/resend-email`, method: 'post' })
}

export function cancelShopOrder(id: number) {
  return request<void>({ url: `/shop/order/${id}/cancel`, method: 'post' })
}

/** 买家取消自己的待支付订单 */
export function cancelMyShopOrder(id: number) {
  return request<void>({ url: `/shop/order/${id}/cancel-mine`, method: 'post' })
}

export function getAllShopOrders() {
  return request<ShopOrderVo[]>({ url: '/shop/order', method: 'get' })
}

// ===== 兑换核销 =====

export function consumeShopCard(data: ShopConsumeDto) {
  return request<ShopConsumeVo>({ url: '/shop/consume/mine', method: 'post', data })
}

export function consumeShopByAdmin(data: ShopAdminConsumeDto) {
  return request<ShopConsumeVo>({ url: '/shop/consume/admin', method: 'post', data })
}

export function getShopConsumeList() {
  return request<ShopConsumeVo[]>({ url: '/shop/consume', method: 'get' })
}

// ===== 邮件配置 =====

/** 读取邮件配置（密码掩码） */
export function getShopMailConfig() {
  return request<ShopMailConfigVO>({ url: '/shop/admin/mail-config', method: 'get' })
}

/** 保存邮件配置（密码为空串则不更新） */
export function updateShopMailConfig(data: ShopMailConfigVO) {
  return request<void>({ url: '/shop/admin/mail-config', method: 'put', data })
}