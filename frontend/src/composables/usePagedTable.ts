import { reactive } from 'vue'

interface PagedQuery {
  pageNum?: number
  pageSize?: number
}

interface PagedTableOptions {
  /** 页面自持 query 分页字段时传入：翻页/改页大小会回写 query 再触发加载；不传则页状态只存在于 pagination 上 */
  query?: PagedQuery
  /** 初始页大小（query 未给 pageSize 时生效），默认 10 */
  pageSize?: number
  showSizePicker?: boolean
  pageSizes?: number[]
}

/**
 * 分页表格收敛：生成 NDataTable 所需的 pagination reactive，翻页/改页大小后自动触发 loadData。
 * - 有 query：回写 query.pageNum/pageSize（file/log/memos 模式，API 参数从 query 读）；
 * - 无 query：页状态仅存于 pagination（AI 生成器历史模式，API 参数从 pagination 读）。
 * itemCount 仍由各页在加载后回填。
 */
export function usePagedTable(loadData: () => void, options?: PagedTableOptions) {
  const query = options?.query
  const pagination = reactive({
    page: query?.pageNum ?? 1,
    pageSize: query?.pageSize ?? options?.pageSize ?? 10,
    itemCount: 0,
    showSizePicker: options?.showSizePicker ?? true,
    pageSizes: options?.pageSizes ?? [10, 20, 50],
    onChange: (page: number) => {
      pagination.page = page
      if (query) query.pageNum = page
      loadData()
    },
    onUpdatePageSize: (size: number) => {
      pagination.pageSize = size
      pagination.page = 1
      if (query) {
        query.pageNum = 1
        query.pageSize = size
      }
      loadData()
    },
  })
  return pagination
}
