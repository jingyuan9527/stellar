import { request } from './request'

// ===== 向量库配置（全局存储源：内存余弦 / 外部 Qdrant / Upstash Vector）=====

export interface VectorStoreConfig {
  provider: 'memory' | 'qdrant' | 'upstash'
  /** Qdrant 主机 */
  host: string
  /** Qdrant HTTP 端口 */
  port: number
  /** Qdrant HTTPS 开关 */
  https: boolean
  /** Upstash 索引 REST URL，如 https://xxx.upstash.io */
  url: string
  /** Qdrant apiKey 只写不读：null=保持不变，空串=清除 */
  apiKey?: string | null
  /** 回显：后端是否已配置 Qdrant apiKey */
  hasApiKey?: boolean
  /** Upstash REST token 只写不读：null=保持不变，空串=清除 */
  token?: string | null
  /** 回显：后端是否已配置 Upstash token */
  hasToken?: boolean
}

export function getVectorStoreConfig() {
  return request<VectorStoreConfig>({ url: '/ai/vector-store/config', method: 'get' })
}

export function saveVectorStoreConfig(data: VectorStoreConfig) {
  return request<void>({ url: '/ai/vector-store/config', method: 'put', data })
}

/** 保存并测试外部存储连通性（ok=false 时看后端日志排障） */
export function testVectorStoreConfig(data: VectorStoreConfig) {
  return request<boolean>({ url: '/ai/vector-store/test', method: 'post', data, timeout: 30000 })
}