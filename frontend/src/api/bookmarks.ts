import { request } from './request'
import type {
  Bookmark,
  BookmarkBatchCreate,
  BookmarkBatchCreateResult,
  BookmarkCategory,
  BookmarkClassifyApplyResult,
  BookmarkClassifyPlan,
  BookmarkFetchInfo,
  BookmarkJobResult,
  BookmarkQuery,
  BookmarkSave,
  PageResult,
  SecretAccessMode,
  SecretAuthResult,
  SecretBookmarkConfig,
} from '@/types/api'

/** 游客公开浏览（仅公开且有效书签） */
export function getPublicBookmarks(params: BookmarkQuery) {
  return request<PageResult<Bookmark>>({ url: '/bookmarks/public', method: 'get', params })
}

/** 游客公开页分类角标（仅公开、未失效、非密藏） */
export function getPublicBookmarkCategories() {
  return request<BookmarkCategory[]>({ url: '/bookmarks/public/categories', method: 'get' })
}

/** 管理页分页 */
export function getBookmarks(params: BookmarkQuery) {
  return request<PageResult<Bookmark>>({ url: '/bookmarks', method: 'get', params })
}

/** 新增书签（自动抓标题 + 异步生成 AI 简介） */
export function createBookmark(data: BookmarkSave) {
  return request<Bookmark>({ url: '/bookmarks', method: 'post', data })
}

/** 编辑书签 */
export function updateBookmark(id: number, data: BookmarkSave) {
  return request<Bookmark>({ url: `/bookmarks/${id}`, method: 'put', data })
}

/** 单删 */
export function deleteBookmark(id: number) {
  return request<void>({ url: `/bookmarks/${id}`, method: 'delete' })
}

/** 批量删除 */
export function deleteBookmarks(ids: number[]) {
  return request<void>({ url: '/bookmarks', method: 'delete', data: ids })
}

/** 批量改分类 */
export function batchBookmarkCategory(ids: number[], categoryId: number | null) {
  return request<void>({ url: '/bookmarks/batch/category', method: 'post', data: { ids, categoryId } })
}

/** 批量切公开/私有 */
export function batchBookmarkVisibility(ids: number[], isPublic: number) {
  return request<void>({ url: '/bookmarks/batch/visibility', method: 'post', data: { ids, isPublic } })
}

/** 批量设密藏/移出密藏（1 设密藏 0 移出） */
export function batchBookmarkSecret(ids: number[], isSecret: number) {
  return request<void>({ url: '/bookmarks/batch/secret', method: 'post', data: { ids, isSecret } })
}

/** 批量刷新 AI 简介（串行耗时，加大超时） */
export function batchBookmarkSummary(ids: number[]) {
  return request<BookmarkJobResult>({ url: '/bookmarks/batch/ai-summary', method: 'post', data: ids, timeout: 600000 })
}

/** 批量检测链接（串行耗时，加大超时） */
export function batchBookmarkCheck(ids: number[]) {
  return request<BookmarkJobResult>({ url: '/bookmarks/batch/check', method: 'post', data: ids, timeout: 600000 })
}

/** 全局一键刷新全部简介 */
export function refreshAllBookmarkSummary() {
  return request<BookmarkJobResult>({ url: '/bookmarks/ai-summary-all', method: 'post', timeout: 600000 })
}

/** 全局一键检测所有链接 */
export function checkAllBookmarks() {
  return request<BookmarkJobResult>({ url: '/bookmarks/check-all', method: 'post', timeout: 600000 })
}

/** 新增弹窗 URL 即时抓取预览（标题/查重，不落库） */
export function fetchBookmarkInfo(url: string) {
  return request<BookmarkFetchInfo>({ url: '/bookmarks/fetch-info', method: 'get', params: { url } })
}

/** 批量新增：一行一 URL，落库即返回，标题/健康检测/AI 简介异步后置 */
export function createBookmarks(data: BookmarkBatchCreate) {
  return request<BookmarkBatchCreateResult>({ url: '/bookmarks/batch', method: 'post', data })
}

/** 浏览器书签 HTML 导入：上传文件，可选按文件夹建分类 */
export function importBookmarksHtml(file: File, createCategories: boolean) {
  const fd = new FormData()
  fd.append('file', file)
  fd.append('createCategories', String(createCategories))
  return request<BookmarkBatchCreateResult>({ url: '/bookmarks/import-html', method: 'post', data: fd })
}

/** AI 分类：生成分类方案（不入库，限流） */
export function bookmarkClassifySuggest(ids: number[]) {
  return request<BookmarkClassifyPlan>({ url: '/bookmarks/ai/classify/suggest', method: 'post', data: ids, timeout: 120000 })
}

/** AI 分类：执行方案（单事务，全成或全失） */
export function bookmarkClassifyApply(plan: BookmarkClassifyPlan) {
  return request<BookmarkClassifyApplyResult>({ url: '/bookmarks/ai/classify/apply', method: 'post', data: plan })
}

/** 分类列表（含计数角标） */
export function getBookmarkCategories() {
  return request<BookmarkCategory[]>({ url: '/bookmarks/categories', method: 'get' })
}

/** 新增分类 */
export function createBookmarkCategory(name: string) {
  return request<BookmarkCategory>({ url: '/bookmarks/categories', method: 'post', data: { name } })
}

/** 编辑分类 */
export function updateBookmarkCategory(id: number, name: string) {
  return request<void>({ url: `/bookmarks/categories/${id}`, method: 'put', data: { name } })
}

/** 删除分类（书签自动归入未分类） */
export function deleteBookmarkCategory(id: number) {
  return request<void>({ url: `/bookmarks/categories/${id}`, method: 'delete' })
}

/** 分类拖拽排序（按展示顺序传 id 列表） */
export function reorderBookmarkCategories(ids: number[]) {
  return request<void>({ url: '/bookmarks/categories/reorder', method: 'put', data: { ids } })
}

// ===== 密藏书签 =====

/** 校验访问口径，返回是否需密码（token 类模式 token 无效抛 404；password 模式固定入口无需 token） */
export function secretBookmarkInfo(token?: string) {
  return request<{ needPassword: boolean }>({ url: '/bookmarks/secret/info', method: 'get', params: { token: token ?? '' } })
}

/** 密码解锁，成功返回 sid */
export function secretBookmarkAuth(token: string, password: string) {
  return request<SecretAuthResult>({ url: '/bookmarks/secret/auth', method: 'post', data: { token, password } })
}

/** 密藏列表（验 token+sid） */
export function secretBookmarkItems(token: string, sid: string) {
  return request<Bookmark[]>({ url: '/bookmarks/secret/items', method: 'post', data: { token, sid } })
}

/** 上锁：使当前 sid 立即失效（服务端销 Redis key） */
export function secretBookmarkLock(token: string, sid: string) {
  return request<void>({ url: '/bookmarks/secret/lock', method: 'post', data: { token, sid } })
}

/** 读取密藏配置（管理） */
export function getSecretBookmarkConfig() {
  return request<SecretBookmarkConfig>({ url: '/bookmarks/secret/config', method: 'get' })
}

/** 重置密藏 token（管理） */
export function resetSecretBookmarkToken() {
  return request<{ token: string }>({ url: '/bookmarks/secret/config/reset-token', method: 'post' })
}

/** 设置/清除密藏密码（管理，空=清除） */
export function setSecretBookmarkPassword(password: string) {
  return request<void>({ url: '/bookmarks/secret/config/password', method: 'put', data: { password } })
}

/** 切换密藏访问模式（管理；返回刷新后的配置，含新 url） */
export function setSecretBookmarkMode(mode: SecretAccessMode) {
  return request<SecretBookmarkConfig>({ url: '/bookmarks/secret/config/mode', method: 'put', data: { mode } })
}
