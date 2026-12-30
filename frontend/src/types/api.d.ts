export interface ApiResult<T = unknown> {
  code: number
  message: string
  data: T
}

export interface SysUser {
  id: number
  username: string
  nickname: string
  avatar: string
  email?: string | null
  status: number
  /** 角色：admin=管理员 user=普通用户 */
  role: 'admin' | 'user'
  mustChangePassword: number
  createTime: string
  updateTime: string
}

export interface LoginResult {
  token: string
  userInfo: SysUser
}

export interface LoginRequest {
  username: string
  password: string
}

export interface SysLog {
  id: number
  module: string
  operationType: string
  operator: string
  requestMethod: string
  requestUrl: string
  javaMethod: string
  params: string
  status: number
  errorMsg: string
  ip: string
  duration: number
  createTime: string
}

export interface SysLogQuery {
  module?: string
  operator?: string
  status?: number | null
  startTime?: string | null
  endTime?: string | null
  pageNum?: number
  pageSize?: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  size: number
  current: number
  pages: number
}

export interface TtsRecord {
  id: number
  text: string
  voice: string
  rate: number
  pitch: number
  volume: number
  fileSize: number
  audioFormat: string
  operator: string
  createTime: string
}

export interface TtsRecordQuery {
  text?: string
  voice?: string
  startTime?: string | null
  endTime?: string | null
  pageNum: number
  pageSize: number
}

export interface AiProvider {
  id: number
  name: string
  endpoint: string
  apiKey: string
  availableModels: string[]
  enabled: number
  sortOrder: number
  createTime: string
  updateTime: string
}

export interface AiModel {
  id: number
  providerId: number
  providerName: string | null
  model: string
  modelType: string
  enabled: number
  isDefault: number
  sortOrder: number
  createTime: string
  updateTime: string
}

export interface AiImageTask {
  taskId: number
  status: string
  prompt: string
  size: string | null
  ratio: string | null
  url: string | null
  errorMsg: string | null
  createTime: string
  updateTime: string | null
  durationMs: number | null
}

export interface AiVideoTask {
  taskId: string
  videoId: string
  status: string
}

export interface DictData {
  value: string
  label: string
  sortOrder: number
}

export interface AiTemplate {
  id: number
  name: string
  platform: string
  prompt: string
  builtIn: number
  creatorId: number | null
  createTime: string
  updateTime: string
}

export interface AiTemplateQuery {
  name?: string
  platform?: string
  pageNum: number
  pageSize: number
}

export interface CopyResultData {
  titles: string[]
  description: string
  tags: string[]
}

/** AI 文本生成历史记录（流式结束自动落库） */
export interface AiChatRecord {
  id: number
  model: string | null
  prompt: string
  result: string | null
  status: string
  errorMsg: string | null
  requestTime: string
  responseTime: string | null
  durationMs: number | null
  createTime: string
}

/** AI 视频生成历史记录（本地留痕） */
export interface AiVideoHistory {
  id: number
  prompt: string
  ratio: string | null
  duration: number | null
  status: string
  url: string | null
  errorMsg: string | null
  createTime: string
  updateTime: string | null
  durationMs: number | null
}

export interface MenuVisibility {
  id: number
  routeKey: string
  routeName: string
  parentKey: string | null
  publicVisible: number
  sortOrder: number
  createTime: string
  updateTime: string
}

export interface MenuVisibilityItem {
  routeKey: string
  routeName: string
  parentKey: string | null
  publicVisible: number
  sortOrder: number
}

export interface Profile {
  id: number
  nickname: string
  avatar: string | null
  bio: string | null
  skills: string | null
  links: string | null
  title: string | null
  about: string | null
  location: string | null
  updateTime: string
}

export interface ProfileProject {
  id: number
  name: string
  siteUrl: string | null
  sourceUrl: string | null
  description: string | null
  createTime: string
  updateTime: string
}

export interface AiUsageDailyPoint {
  date: string
  tokens: number
  calls: number
}

export interface AiUsageTypeStat {
  modelType: string
  tokens: number
  calls: number
}

export interface AiUsageProviderStat {
  providerId: number
  providerName: string | null
  tokens: number
  calls: number
}

export interface AiUsageStats {
  totalTokens: number
  todayTokens: number
  totalCalls: number
  todayCalls: number
  /** 近 7 日 token 总量 */
  periodTokens: number
  /** 近 7 日调用次数 */
  periodCalls: number
  /** 前 7 日 token 总量 */
  prevPeriodTokens: number
  /** 前 7 日调用次数 */
  prevPeriodCalls: number
  dailyTrend: AiUsageDailyPoint[]
  byType: AiUsageTypeStat[]
  byProvider: AiUsageProviderStat[]
}

/** 通用任务统计：成功率/平均耗时，文案耗时单位 ms，图片/视频为 s */
export interface DashboardTaskStat {
  total: number
  today: number
  successCount: number
  /** 成功率 0-100，保留 1 位小数 */
  successRate: number
  /** 平均耗时（文案 ms / 图片视频 s） */
  avgDuration: number
  /** 本周任务数（含今日，近 7 日） */
  weekTotal?: number
  /** 上周任务数（前 7 日） */
  prevWeekTotal?: number
}

export interface DashboardFileTypeStat {
  /** image / audio / other */
  type: string
  count: number
  size: number
}

export interface DashboardFileStat {
  total: number
  todayUpload: number
  totalSize: number
  byType: DashboardFileTypeStat[]
}

export interface DashboardTtsStat {
  total: number
  today: number
  totalSize: number
}

/** 仪表盘聚合统计 */
export interface DashboardStats {
  aiUsage: AiUsageStats | null
  textGen: DashboardTaskStat | null
  imageTask: DashboardTaskStat | null
  videoTask: DashboardTaskStat | null
  file: DashboardFileStat | null
  tts: DashboardTtsStat | null
}

export interface GameScore {
  id: number
  playerName: string
  score: number
  totalTime: number
  accuracy: number
  createTime: string
}

export interface GameScoreSubmit {
  playerName: string
  score: number
  totalTime: number
  accuracy: number
}

export interface ConchAnswer {
  id: number
  answerText: string
  matchDescription: string | null
  fileId: number
  enabled: number
  sortOrder: number
  hits: number
  createTime: string
}

export interface ConchAnswerQuery {
  answerText?: string
  enabled?: number | null
  pageNum: number
  pageSize: number
}

export interface ConchAskResult {
  answerId: number
  answerText: string
  audioUrl: string
}

export interface ConchRecord {
  id: number
  questionText: string
  answerId: number | null
  answerText: string | null
  userId: number | null
  createTime: string
}

/** 文件记录（列表/详情，不含二进制 data） */
export interface SysFile {
  id: number
  originalName: string | null
  ext: string | null
  contentType: string | null
  size: number | null
  userId: number | null
  uploaderName: string | null
  /** 来源用途（profile-avatar/conch-audio/shop-content/ai-image 等，历史数据可能为空） */
  source?: string | null
  createTime: string
}

/** 文件删除结果：被引用阻断时 deleted=false，references 给出引用明细 */
export interface SysFileDeleteResult {
  deleted: boolean
  references: string[]
}

export interface SysFileQuery {
  originalName?: string
  fileType?: string | null
  userId?: number | null
  startTime?: string | null
  endTime?: string | null
  pageNum: number
  pageSize: number
}

// ===== AI 聊天模块 =====

export interface AiPersona {
  id: number
  name: string
  systemPrompt: string
  description: string | null
  enabled: number
  sortOrder: number
  builtIn: number
  createTime: string
  updateTime: string
}

export interface AiChatSession {
  id: number
  title: string
  personaId: number | null
  kbId: number | null
  subjectType: string
  subjectId: string
  createTime: string
  updateTime: string
}

/** 管理后台会话列表项（含用户名） */
export interface AiChatSessionAdmin {
  id: number
  title: string
  personaId: number | null
  kbId: number | null
  subjectType: string
  subjectId: string
  username: string | null
  createTime: string
  updateTime: string
}

/** RAG 引用来源：回答实际召回并注入的资料（气泡下方"参考"链接，溯源用） */
export interface RagSource {
  /** 来源类型: kb=知识库 / memos=备忘笔记 */
  source: 'kb' | 'memos'
  /** 来源标识: chunkId 或 noteId（字符串） */
  sourceKey: string
  /** 来源标题: KB sourceName / memos 首行，可空 */
  title: string | null
  /** 原始链接: memos 为 {base}/m/{uid}，KB 为 null */
  url: string | null
  /** 检索融合分 */
  score: number
}

/** RAG 评估用例（golden set）：问题 + 期望命中的来源 key */
export interface RagEvalCase {
  id: number
  query: string
  /** 关联知识库 (空=仅备忘笔记源) */
  kbId: number | null
  /** 期望命中的来源key(JSON数组文本, 如 ["memos:12","kb:3"]) */
  expectedSources: string
  note: string | null
  createTime: string
  updateTime: string
}

/** RAG 评估候选用例（自动采集待确认：从被点赞且带引用的回答生成，确认后转入 RagEvalCase） */
export interface RagEvalCaseDraft {
  id: number
  query: string
  /** 推断关联知识库 (期望来源同属一个 KB 时自动填，否则空待人工确认) */
  kbId: number | null
  /** 期望命中的来源key(JSON数组文本, 由回答 rag_refs 转换) */
  expectedSources: string
  note: string | null
  /** 来源 assistant 消息ID（去重用） */
  sourceMessageId: number
  createTime: string
}

/** RAG 跑分结果明细（某条 case） */
export interface RagEvalDetail {
  caseId: number
  query: string
  pass: boolean
  recall: number
  topHits: { source: string; title: string | null; url: string | null; score: number }[]
}

/** RAG 跑分汇总（一次 run） */
export interface RagEvalRunVO {
  runId: string
  /** retrieval=纯检索路径 / full=完整管线（含改写/重排/loop） */
  mode: string
  total: number
  passCount: number
  failCount: number
  recallAvg: number
  details: RagEvalDetail[]
}

/** RAG 跑分结果行（历史批次落库记录） */
export interface RagEvalResultRow {
  id: number
  runId: string
  caseId: number
  query: string
  topHits: string | null
  pass: number
  recall: number
  /** retrieval=纯检索路径 / full=完整管线 */
  mode: string | null
  createTime: string
}

/** 回复反馈 + 消息快照（bad case 复盘原料） */
export interface RagFeedbackVO {
  id: number
  messageId: number
  value: number
  comment: string | null
  subjectType: string
  subjectId: string
  content: string | null
  refs: RagSource[]
  createTime: string
}

export interface AiChatMessage {
  id: number
  sessionId: number
  role: string
  content: string
  tokens: number | null
  createTime: string
  /** 附件类型: image/audio (聊天 function calling 工具产物)，无附件为 null */
  attachmentType: 'image' | 'audio' | null
  /** 附件文件ID (引用 sys_file.id) */
  attachmentFileId: number | null
  /** 附件访问 URL (/file/{id})，后端实体 getter 计算输出 */
  attachmentUrl: string | null
  /** RAG 引用来源原始 JSON 文本（兼容字段，一般用 refs 解析数组） */
  ragRefs: string | null
  /** RAG 引用来源列表（后端 getter 解析输出，气泡渲染"参考"链接） */
  refs: RagSource[] | null
  /** 当前主体对该消息的评价（1 有用 / -1 没用 / null 未评价），回显"有用/没用"选中态 */
  feedbackValue: number | null
}

export interface AiMemory {
  id: number
  userId: number
  username: string | null
  content: string
  sourceSessionId: number | null
  createTime: string
}

export interface AiKnowledgeBase {
  id: number
  name: string
  description: string | null
  embeddingModelId: number | null
  chunkCount: number
  createTime: string
  updateTime: string
}

export interface AiKnowledgeChunk {
  id: number
  kbId: number
  chunkText: string
  chunkIndex: number
  tokenCount: number | null
  sourceName: string | null
  createTime: string
}

export interface MemosConfig {
  baseUrl: string
  tokenConfigured: boolean
  promptTemplate: string
}

export interface MemosConfigUpdate {
  baseUrl?: string
  token?: string
  promptTemplate?: string
}

export interface MemosSyncResult {
  fetched: number
  created: number
  updated: number
  markedDeleted: number
  conflicts: number
  errors: number
}

export interface MemosSyncLog {
  id: number
  triggerType: 'scheduled' | 'manual'
  status: 'success' | 'partial' | 'failed' | 'skipped'
  fetched: number
  created: number
  updated: number
  markedDeleted: number
  errors: number
  conflicts: number
  durationMs: number | null
  errorMessage: string | null
  createTime: string | null
}

export interface MemosJobResult {
  processed: number
  success: number
  skipped: number
  failed: number
  remaining: number
  pushSuccess: number
  pushFailed: number
}

export interface MemosNote {
  id: number
  uid: string
  content: string
  tags: string[]
  tagsSynced: number
  remoteDeleted: number
  /** 正文是否本地已编辑未同步：0 无 1 有 */
  localEdited: number
  /** 是否与远端冲突待裁决：0 否 1 是 */
  conflict: number
  remoteCreateTime: string | null
  remoteUpdateTime: string | null
  createTime: string | null
  updateTime: string | null
}

export interface MemosQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  remoteDeleted?: number
  syncState?: MemosSyncState
}

export type MemosSyncState = 'all' | 'pending' | 'conflict' | 'edited' | 'deleted' | 'synced'

export interface MemosStats {
  total: number
  active: number
  deleted: number
  untagged: number
  pendingPush: number
  conflicts: number
  localEdited: number
  synced: number
}

/** 冲突裁决方向：local 以本地为准（写回覆盖远端）/ remote 以远端为准（远端覆盖本地） */
export type MemosResolveDirection = 'local' | 'remote'

export interface MemosConflictResolveItem {
  id: number
  direction: MemosResolveDirection
}

/** 收集箱笔记（丢入原文 → AI 整理 → 审核 → 推送 Memos） */
export interface InboxNote {
  id: number
  /** 丢入的原始内容 */
  rawContent: string
  /** 内容类型（后端派生）：GITHUB / URL / TEXT */
  contentType: 'GITHUB' | 'URL' | 'TEXT'
  title: string | null
  /** AI 判定的笔记目的一句话 */
  intent: string | null
  tags: string[]
  /** AI 整理正文（Markdown，审核可编辑） */
  organizedContent: string | null
  /** 状态：0 待整理 1 整理中 2 待审核 3 整理失败 4 已推送 */
  status: 0 | 1 | 2 | 3 | 4
  /** 推送后的 Memos 笔记 uid */
  remoteUid: string | null
  /** 整理所用 AI 模型 id */
  modelId: number | null
  /** 最近一次整理/推送失败原因 */
  errorMsg: string | null
  createTime: string | null
  updateTime: string | null
}

export interface InboxQuery {
  pageNum: number
  pageSize: number
  /** 状态过滤：0/1 合并为整理中；null 全部 */
  status?: number
  keyword?: string
}

export interface InboxCapture {
  content: string
  /** AI 模型 id（空=默认 TEXT 模型） */
  modelId?: number
}

export interface InboxUpdate {
  title?: string
  intent?: string
  tags?: string[]
  organizedContent?: string
}

export interface InboxStats {
  total: number
  organizing: number
  review: number
  failed: number
  pushed: number
}

export interface MonitorOverview {
  jvm: {
    heapUsed: number
    heapMax: number
    heapInit: number
    nonHeapUsed: number
    nonHeapMax: number
    youngGcCount: number
    youngGcTimeMs: number
    fullGcCount: number
    fullGcTimeMs: number
    threadActive: number
    threadDaemon: number
    threadPeak: number
    loadedClasses: number
    gcCollectors: {
      name: string
      count: number
      timeMs: number
      avgTimeMs: number
    }[]
    keyJvmArgs: {
      name: string
      value: string
    }[]
  }
  system: {
    processCpuUsage: number
    systemCpuUsage: number
    diskTotal: number
    diskFree: number
    fileOpenDescriptors: number | null
    fileMaxDescriptors: number | null
  }
  http: {
    totalRequests: number
    status2xx: number
    status4xx: number
    status5xx: number
    maxCostMs: number
    avgCostMs: number
    activeRequests: number
  }
  hikariPool: {
    idleConnections: number
    activeConnections: number
    pendingConnections: number
    maximumPoolSize: number
  }
  app: {
    upTimeSeconds: number
    startCostMs: number
    startTimeMillis: number
  }
  health: {
    status: string
    components: Record<string, string>
  }
}

// ===== 虚拟商品模块（shop）=====

export interface ShopProduct {
  id: number
  name: string
  icon: string | null
  description: string | null
  price: string
  status: number
  stock: number
  /** 兑换后展示内容：游客列表接口不返回 */
  contentText?: string | null
  contentImage?: string | null
}

export interface ShopProductSave {
  name: string
  icon?: string
  description?: string
  price: number
  status: number
  /** 兑换后展示的文本内容(如链接)，可空 */
  contentText?: string
  /** 兑换后展示的图片URL，可空 */
  contentImage?: string
}

export interface ShopOrderVo {
  id: number
  orderNo: string
  productId: number
  productName: string | null
  buyerEmail: string
  status: number
  cardNo: string | null
  /** 商品兑换内容：仅已核销订单返回 */
  contentText?: string | null
  contentImage?: string | null
  paidAt: string | null
  createTime: string
}

export interface ShopOrderCreate {
  productId: number
  buyerEmail: string
}

export interface ShopConsumeVo {
  id: number
  orderId: number
  orderNo: string | null
  cardKeyId: number
  exchangeNote: string | null
  operatorId: number | null
  operatorName: string | null
  createTime: string
  /** 商品兑换内容：核销成功后返回 */
  contentText?: string | null
  contentImage?: string | null
}

export interface ShopConsumeDto {
  cardNo: string
  exchangeNote?: string
}

export interface ShopAdminConsumeDto {
  orderId: number
  exchangeNote?: string
}

export interface ShopMailConfigVO {
  mailEnabled: boolean
  mailHost: string
  mailPort: number
  mailUsername: string
  mailPassword: string
  mailSsl: boolean
}

// ===== 书签 =====

export interface Bookmark {
  id: number
  url: string
  title: string | null
  summary: string | null
  note: string | null
  categoryId: number | null
  categoryName: string | null
  isPublic: number
  isSecret: number
  isValid: number | null
  isPinned: number
  validCheckedAt: string | null
  summaryStatus: number | null
  checkStatus: number | null
  createTime: string | null
  updateTime: string | null
}

export interface BookmarkQuery {
  pageNum: number
  pageSize: number
  keyword?: string
  isPublic?: number
  isValid?: number
  isSecret?: number
  categoryId?: number
  sort?: 'default' | 'oldest' | 'title'
}

export interface BookmarkSave {
  id?: number
  url: string
  title?: string
  summary?: string
  note?: string
  categoryId?: number | null
  isPublic?: number
  isSecret?: number
  isPinned?: number
  /** 新增时跳过 AI 简介自动生成（true=关闭自动获取简介，标题仍照常抓取） */
  skipAiSummary?: boolean
}

export interface BookmarkCategory {
  id: number
  name: string
  sortOrder: number
  count: number
  publicCount: number
}

export interface BookmarkJobResult {
  processed: number
  success: number
  failed: number
  /** 有效条数（仅链接检测场景有值） */
  valid: number
  /** 失效条数（仅链接检测场景有值） */
  invalid: number
}

export interface BookmarkFetchInfo {
  url: string
  title: string | null
  exists: boolean
}

/** 批量新增参数：一行一 URL（空行 / # 注释行跳过，批次内重复合并） */
export interface BookmarkBatchCreate {
  urls: string
  categoryId?: number | null
  isPublic?: number
  isSecret?: number
  skipAiSummary?: boolean
}

/** 批量新增结果：成功条数 + 逐行失败明细 */
export interface BookmarkBatchCreateResult {
  inserted: number
  failed: { line: string; reason: string }[]
}

/** AI 分类方案动作 */
export interface BookmarkPlanAction {
  type: 'create' | 'assign' | 'rename' | 'merge' | 'delete'
  name?: string | null
  categoryId?: number | null
  fromCategoryIds?: number[]
  bookmarkIds?: number[]
  /** ok 待执行 / invalid 无效将被忽略 */
  status?: string
  reason?: string | null
  /** create 撞已有分类名时复用的既有分类 id */
  resolvedCategoryId?: number | null
  /** 复用/新建后的实际分类名 */
  resolvedName?: string | null
}

/** AI 分类方案（差异树数据源） */
export interface BookmarkClassifyPlan {
  actions: BookmarkPlanAction[]
  bookmarkCount: number
}

/** AI 分类执行结果 */
export interface BookmarkClassifyApplyResult {
  executed: number
  actions: BookmarkPlanAction[]
}

/** 密藏访问模式：token=仅 token 链接（默认）/ password=固定入口+密码 / token_password=token+密码 */
export type SecretAccessMode = 'token' | 'password' | 'token_password'

/** 密藏页配置（管理） */
export interface SecretBookmarkConfig {
  token: string
  mode: SecretAccessMode
  needPassword: boolean
  url: string
}

/** 密藏页解锁结果 */
export interface SecretAuthResult {
  sid: string
  /** 会话过期时间戳（毫秒），后端下发，展示借阅期用 */
  expireAt: number
}
