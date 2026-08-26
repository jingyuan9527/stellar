import { request } from './request'
import type { SysUser } from '@/types/api'

export function getUserInfo() {
  return request<SysUser>({ url: '/user/info', method: 'get' })
}

export function getUserList() {
  return request<SysUser[]>({ url: '/user/list', method: 'get' })
}

export function changePassword(data: { oldPassword: string; newPassword: string }) {
  return request<void>({ url: '/user/change-password', method: 'post', data })
}

/** 当前登录用户绑定/更新自己的邮箱（找回密码收件地址） */
export function bindEmail(email: string) {
  return request<void>({ url: '/user/email', method: 'post', data: { email } })
}

// ---------- 管理员用户管理（@AdminOnly） ----------

export interface CreateUserPayload {
  username: string
  password?: string
  nickname?: string
  email?: string
  /** 角色可空默认 user，仅允许 admin/user */
  role?: 'admin' | 'user'
}

export function createUser(data: CreateUserPayload) {
  return request<{ id: number; username: string }>({ url: '/user/create', method: 'post', data })
}

export function updateUserStatus(id: number, status: 0 | 1) {
  return request<void>({ url: `/user/${id}/status/${status}`, method: 'put' })
}

/** 调整用户角色（admin/user）：不能改自己，降级最后一个可用管理员被拒 */
export function updateUserRole(id: number, role: 'admin' | 'user') {
  return request<void>({ url: `/user/${id}/role/${role}`, method: 'put' })
}

/** 重置为系统初始密码并强制改密，返回明文口令供一次性展示 */
export function resetUserPassword(id: number) {
  return request<string>({ url: `/user/${id}/reset-password`, method: 'post' })
}

export function deleteUser(id: number) {
  return request<void>({ url: `/user/${id}`, method: 'delete' })
}
