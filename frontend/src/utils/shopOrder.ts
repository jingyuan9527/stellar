/** 商城订单状态映射（Q10 状态机）：0待支付→1已交付→2已核销；0→3已取消。订单页与商品管理页共用。 */
export const SHOP_ORDER_STATUS: Record<number, { label: string; type: 'default' | 'warning' | 'success' | 'error' }> = {
  0: { label: '待支付', type: 'warning' },
  1: { label: '已交付', type: 'success' },
  2: { label: '已核销', type: 'default' },
  3: { label: '已取消', type: 'error' },
}
