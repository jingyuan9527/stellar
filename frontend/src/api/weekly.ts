import { request } from './request'

export interface WeeklyRecordVO {
  id: number
  userId: number
  content: string
  /** YYYY-MM-DD，工作归属日期 */
  recordDate: string
  createTime: string
  updateTime: string
}

export interface WeeklyReportVO {
  id: number
  userId: number
  /** ISO 周标识，如 2026-W36 */
  weekKey: string
  title: string | null
  /** Markdown 周报正文 */
  content: string | null
  recordCount: number
  status: 'generated' | 'failed'
  /** AUTO=定时任务 / MANUAL=手动触发 */
  generateType: 'AUTO' | 'MANUAL'
  errorMsg: string | null
  createTime: string
  updateTime: string
}

export interface WeeklyOverviewVO {
  weekKey: string
  recordCount: number
  /** 下次自动生成时间（任务未配置/停用时为 null） */
  nextGenerateTime: string | null
  latestReport: WeeklyReportVO | null
}

/** 周报自动生成任务状态（来自定时任务中心 WEEKLY_REPORT 行，只读展示；启停唯一开关在任务中心） */
export interface WeeklyScheduleVO {
  /** WEEKLY_REPORT 任务是否启用（false=任务不存在或已停用） */
  enabled: boolean
  /** cron 表达式（任务不存在时为 null） */
  cron: string | null
  /** 下次执行时间（任务不存在时为 null） */
  nextRun: string | null
}

export function addWeeklyRecord(content: string) {
  return request<number>({ url: '/weekly/records', method: 'post', data: { content } })
}

export function getWeeklyCurrentRecords() {
  return request<WeeklyRecordVO[]>({ url: '/weekly/records/current', method: 'get' })
}

export function deleteWeeklyRecord(id: number) {
  return request<void>({ url: `/weekly/records/${id}`, method: 'delete' })
}

export function getWeeklyOverview() {
  return request<WeeklyOverviewVO>({ url: '/weekly/overview', method: 'get' })
}

export function getWeeklyReportPage(params: { pageNum: number; pageSize: number }) {
  return request<{ records: WeeklyReportVO[]; total: number }>({
    url: '/weekly/reports/page',
    method: 'get',
    params,
  })
}

/** 手动立即生成本周周报（后端异步执行，完成后经 SSE 推送通知） */
export function generateWeeklyReport() {
  return request<void>({ url: '/weekly/reports/generate', method: 'post' })
}

/** 读取内置默认提示词模板（{{weekKey}}/{{records}} 占位符，设置页展示与重置回填用） */
export function getWeeklyDefaultPrompt() {
  return request<string>({ url: '/weekly/reports/default-prompt', method: 'get' })
}

/** 读取周报自动生成任务状态（设置页只读展示：启用/开关、cron、下次执行时间） */
export function getWeeklySchedule() {
  return request<WeeklyScheduleVO>({ url: '/weekly/schedule', method: 'get' })
}
