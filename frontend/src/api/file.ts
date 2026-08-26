import { request } from './request'
import type { PageResult, SysFile, SysFileDeleteResult, SysFileQuery } from '@/types/api'

/**
 * 上传文件（图片/音频），登录方可调用。返回相对 URL 如 /file/123，
 * 前端直接作为 <img src> 使用（dev 走 vite 代理 /file → 后端接口）。
 * @param isPublic 游客可见（落地页头像、海螺预设等公开素材传 true；默认私有仅本人可读）
 * @param source 来源用途标注（profile-avatar/conch-audio/shop-content 等，供删除引用提示）
 */
export function uploadFile(file: File, isPublic = false, source = '') {
  const form = new FormData()
  form.append('file', file)
  form.append('isPublic', String(isPublic))
  form.append('source', source)
  return request<string>({
    url: '/file/upload',
    method: 'post',
    data: form,
  })
}

/** 文件分页（管理后台） */
export function getFilePage(params: SysFileQuery) {
  return request<PageResult<SysFile>>({ url: '/file/page', method: 'get', params })
}

/** 删除单条：被引用时 deleted=false 返回引用明细，二次确认后 force=true 重试 */
export function deleteFile(id: number, force = false) {
  return request<SysFileDeleteResult>({ url: `/file/${id}`, method: 'delete', params: { force } })
}

/** 批量删除：任一被引用即整体阻断，明细见返回值 */
export function deleteFileBatch(ids: number[], force = false) {
  return request<SysFileDeleteResult>({ url: '/file/batch', method: 'delete', data: { ids, force } })
}
