import { computed, type Ref } from 'vue'
import type { DataTableColumns } from 'naive-ui'

/**
 * 响应式表格列裁剪：移动端隐藏指定 key 的列。
 * 统一各页「allColumns + mobileHiddenKeys + computed filter」三段拷贝模式。
 */
export function useResponsiveColumns<T>(
  allColumns: DataTableColumns<T>,
  mobileHiddenKeys: Set<string>,
  isMobile: Ref<boolean>,
) {
  return computed<DataTableColumns<T>>(() =>
    isMobile.value
      ? allColumns.filter((c) => !mobileHiddenKeys.has((c as { key?: string }).key ?? ''))
      : allColumns,
  )
}
