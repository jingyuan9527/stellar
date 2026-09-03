import { request } from './request'

export interface ScheduledTaskVO {
  id: number
  name: string
  type: string
  cron: string
  payload: string
  enabled: number
  lastRun: string | null
  nextRun: string | null
  status: string
  errorMsg: string | null
}

export interface ScheduledTaskLogVO {
  id: number
  taskId: number
  status: string
  output: string | null
  errorMsg: string | null
  durationMs: number
  createTime: string
}

export function getSchedulerPage(params: {
  pageNum: number
  pageSize: number
  type?: string
  name?: string
}) {
  return request<{ records: ScheduledTaskVO[]; total: number }>({
    url: '/scheduler/page',
    method: 'get',
    params,
  })
}

export function createScheduler(data: {
  name: string
  type: string
  cron: string
  payload: string
  enabled: number
}) {
  return request<number>({ url: '/scheduler', method: 'post', data })
}

export function updateScheduler(
  id: number,
  data: { name: string; type: string; cron: string; payload: string; enabled: number },
) {
  return request<void>({ url: `/scheduler/${id}`, method: 'put', data })
}

export function deleteScheduler(id: number) {
  return request<void>({ url: `/scheduler/${id}`, method: 'delete' })
}

export function runScheduler(id: number) {
  return request<void>({ url: `/scheduler/${id}/run`, method: 'post' })
}

export function getSchedulerLogs(
  id: number,
  params: { pageNum: number; pageSize: number },
) {
  return request<{ records: ScheduledTaskLogVO[]; total: number }>({
    url: `/scheduler/${id}/logs`,
    method: 'get',
    params,
  })
}
