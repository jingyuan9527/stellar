import { reactive } from 'vue'

interface PagedQuery {
  pageNum?: number
  pageSize?: number
}

interface PagedTableOptions {
  /** 是否展示页大小选择器（NDataTable pagination），默认 true */
  showSizePicker?: boolean
  pageSizes?: number[]
}

/**
 * 分页表格收敛：生成 NDataTable 所需的 pagination reactive，并把页码/页大小变更
 * 回写到页面的 query（pageNum/pageSize）后自动触发 loadData。
 * 供文件管理/日志/Memos 等远端分页表格共用；itemCount 仍由各页在加载后回填。
 */
export function usePagedTable(query: PagedQuery, loadData: () => void, options?: PagedTableOptions) {
  const showSizePicker = options?.showSizePicker ?? true
  const pageSizes = options?.pageSizes ?? [10, 20, 50]
  const pagination = reactive({
    page: query.pageNum,
    pageSize: query.pageSize,
    itemCount: 0,
    showSizePicker,
    pageSizes,
    onChange: (page: number) => {
      pagination.page = page
      query.pageNum = page
      loadData()
    },
    onUpdatePageSize: (size: number) => {
      pagination.pageSize = size
      query.pageSize = size
      pagination.page = 1
      query.pageNum = 1
      loadData()
    },
  })
  return pagination
}
