import { request } from './request'
import type { LoginRequest, LoginResult } from '@/types/api'

export function login(data: LoginRequest) {
  return request<LoginResult>({ url: '/auth/login', method: 'post', data })
}

export function logout() {
  return request<void>({ url: '/auth/logout', method: 'post' })
}

export interface RegisterPayload {
  username: string
  password: string
  nickname?: string
  email: string
}

export function register(data: RegisterPayload) {
  return request<void>({ url: '/auth/register', method: 'post', data })
}

export function sendPwdResetCode(username: string) {
  return request<void>({ url: '/auth/forgot-password/code', method: 'post', data: { username } })
}

export function resetPwdByCode(data: { username: string; code: string; newPassword: string }) {
  return request<void>({ url: '/auth/forgot-password/reset', method: 'post', data })
}
