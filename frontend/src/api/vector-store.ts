import { request } from './request'

// ===== 向量库配置（全局存储源：内存余弦 / 外部 Qdrant）=====

export interface VectorStoreConfig {
  provider: 'memory' | 'qdrant'
  host: string
  port: number
  https: boolean
  /** 只写不读：null=保持不变，空串=清除 */
  apiKey?: string | null
  /** 回显：后端是否已配置 API key */
  hasApiKey?: boolean
}

export function getVectorStoreConfig() {
  return request<VectorStoreConfig>({ url: '/ai/vector-store/config', method: 'get' })
}

export function saveVectorStoreConfig(data: VectorStoreConfig) {
  return request<void>({ url: '/ai/vector-store/config', method: 'put', data })
}

/** 保存并测试 Qdrant 连通性（ok=false 时看后端日志排障） */
export function testVectorStoreConfig(data: VectorStoreConfig) {
  return request<boolean>({ url: '/ai/vector-store/test', method: 'post', data, timeout: 30000 })
}
