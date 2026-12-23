export interface R<T> {
  code: number
  msg: string
  data: T
  ts: number
}

export interface UserInfo {
  id: number
  username: string
  nickname: string
  avatar: string | null
  role: 'admin' | 'user' | string
}

export interface AuthResp {
  token: string
  user: UserInfo
}

export interface Category {
  id: number
  code: string
  name: string
  description: string
  sort: number
  status: number
}

export interface PortalApp {
  id: number
  categoryId: number
  name: string
  url: string
  icon: string | null
  iconBg: string | null
  description: string
  openMode: 'BLANK' | 'IFRAME' | 'INTERNAL'
  sort: number
  status: number
  /** 是否配置了一键启动方案 */
  launchable?: boolean
}

/** 启动方案中的一个服务：在指定目录执行命令，按端口或地址判断是否就绪 */
export interface LaunchService {
  name: string
  dir: string
  command: string
  env?: Record<string, string>
  healthUrl?: string | null
  port?: number | null
  waitSeconds?: number | null
  required?: boolean
}

export interface LaunchConfig {
  services: LaunchService[]
}

/** 本机项目分析结果 */
export interface ProjectDraft {
  dir: string
  name: string
  kind: string
  packageManager: string | null
  command: string | null
  installNeeded: boolean
  listenPort: number | null
  dependsOn: { url: string; port: number; local: boolean; listening: boolean }[]
  notes: string[]
}

export interface LaunchServiceStatus {
  name: string
  state: 'STOPPED' | 'STARTING' | 'RUNNING' | 'FAILED' | string
  message: string
  pid: number | null
  log: string[]
}

export interface LaunchTaskStatus {
  dir: string
  command: string
  running: boolean
  exitCode: number | null
  log: string[]
}

export interface LaunchStatus {
  configured: boolean
  run: 'IDLE' | 'STARTING' | 'STOPPING' | string
  message: string
  services: LaunchServiceStatus[]
  ready: boolean
  tasks: LaunchTaskStatus[]
}

export interface AppGroup {
  id: number
  code: string
  name: string
  apps: PortalApp[]
}

export interface TopApp extends PortalApp {
  visits: number
}

/** 应用可用性探测结果 */
export interface AppHealth {
  appId: number
  state: 'UP' | 'DOWN' | 'UNKNOWN' | string
  code: number | null
  costMs: number
  message: string | null
  time: string
}

export interface ModelProvider {
  id?: number
  code: string
  name: string
  type: string
  baseUrl: string
  apiKey: string
  modelName: string
  systemPrompt: string
  temperature: number
  maxTokens: number
  timeoutSeconds: number
  enabled: number
  isDefault: number
  sort: number
  remark: string
  /** 主模型调用失败时切换到的备用供应商 */
  fallbackId: number | null
  /** 单价：元 / 千 token */
  inputPrice: number
  outputPrice: number
  /** 每日费用上限（元），为空表示不限制 */
  dailyLimit: number | null
  /** 超过每日上限后的处理：WARN 仅提醒 / BLOCK 停止调用 */
  limitAction: 'WARN' | 'BLOCK' | string
  /** 今日已产生费用（元） */
  todayCost: number
  /** 今日是否已被上限阻止调用 */
  blocked: boolean
  /** 1=支持图片输入（截图提问） */
  vision: number
}

/** 智能体：预设了角色设定与模型的对话入口 */
export interface Agent {
  id: number
  name: string
  icon: string | null
  iconBg: string | null
  description: string | null
  systemPrompt: string
  providerCode: string | null
  temperature: number | null
  sort: number
  status: number
}

/** 费用与配额提醒 */
export interface QuotaAlert {
  code: string
  name: string
  todayCost: number
  dailyLimit: number
  percent: number
  blocked: boolean
}

/** 模型对比中的单个模型结果 */
export interface CompareItem {
  providerCode: string
  providerName: string
  modelName: string | null
  ok: boolean
  content: string | null
  promptTokens: number | null
  completionTokens: number | null
  cost: number | null
  costMs: number
  switched: boolean
  error: string | null
}

export interface CompareRound {
  question: string
  results: CompareItem[]
}

/** 自然语言指令的解析结果 */
export interface CommandResult {
  message: string
  action: { kind: 'open_app' | 'go' | 'search' | 'chat' | 'none'; appId?: number | null; route?: string | null; keyword?: string | null; prompt?: string | null }
}

/** 工作台小组件 */
export interface Widget {
  id: number
  type: 'todo' | 'note' | 'usage' | 'briefing' | string
  sort: number
  config: { content?: string; briefing?: BriefingResult }
}

export interface Todo {
  id: number
  content: string
  done: number
  /** 完成时间，未完成时为空 */
  doneTime?: string | null
}

export interface ChatMessage {
  role: 'system' | 'user' | 'assistant'
  content: string
}

export interface ManagedUser {
  id: number
  username: string
  nickname: string
  role: string
  status: number
  createTime: string
  loginTime: string | null
}

export interface UsageStats {
  overview: { calls: number; success: number; successRate: number; tokens: number; avgCostMs: number; cost: number }
  byDay: { date: string; calls: number; success: number; tokens: number; cost: number }[]
  byProvider: { code: string; calls: number; success: number; tokens: number; avgCostMs: number; cost: number }[]
  totalCalls: number
}

export interface Conversation {
  id: number
  title: string
  providerCode: string
  agentId?: number | null
  updateTime: string
}

// ---------- 周报助手 ----------

/** 某一天的一条工作记录 */
export interface WorkLog {
  id: number
  workDate: string
  content: string
  /** 来源：由待办带入时为待办 id */
  sourceId?: number | null
  createTime: string
}

/** 已生成的周报 */
export interface ReportItem {
  id: number
  title: string
  startDate: string
  endDate: string
  providerCode: string | null
  providerName: string | null
  templateName: string | null
  requirements: string | null
  logCount: number
  /** Markdown 正文 */
  content: string
  createTime: string
  updateTime: string
}

/** 我的 Word 周报模板 */
export interface ReportTemplateInfo {
  id: number
  fileName: string
  size: number
  /** 模板的文字大纲 */
  outline: string[]
  uploadTime: string
}

// ---------- 通知中心 ----------

/** 一条通知：公告 / 模型费用预警 / 应用异常 */
export interface NotificationItem {
  key: string
  kind: 'notice' | 'quota' | 'app' | string
  title: string
  content: string | null
  level: 'info' | 'success' | 'warning' | 'danger' | string
  time: string
  read: boolean
  /** 点击后跳转的门户路径 */
  link: string | null
  /** 关联对象编号（公告或应用） */
  refId: number | null
}

export interface NotificationFeed {
  items: NotificationItem[]
  unread: number
}

/** 管理员发布的公告 */
export interface NoticeItem {
  id: number
  title: string
  content: string | null
  level: string
  link: string | null
  /** 1=发布中 0=已撤下 */
  status: number
  createTime: string
  read: boolean
  createBy: number | null
  createByName: string | null
}

/** AI 生成的今日简报 */
export interface BriefingResult {
  content: string
  providerCode: string
  providerName: string
  time: string
}

export interface ActivityDay {
  date: string
  opens: number
  chats: number
}

/** 我的活跃度：近 N 周每天打开应用与对话的次数 */
export interface Activity {
  startDate: string
  weeks: number
  total: number
  activeDays: number
  streak: number
  days: ActivityDay[]
}

// ---------- 出差助手 ----------

export type TripType = 'project' | 'visit' | 'meeting' | 'biz' | 'other' | string

/** 一次出差 */
export interface Trip {
  id: number
  startDate: string
  endDate: string
  /** 目的地（城市或地点） */
  destination: string
  /** 出差事项 */
  purpose: string
  type: TripType
  remark: string | null
  createTime?: string
}

/** 保存后的结果：记录本身，以及与它日期重叠的其他出差 */
export interface TripSaveResult {
  trip: Trip
  conflicts: Trip[]
}

export interface TripDestination {
  destination: string
  trips: number
  days: number
}

export interface TripMonth {
  month: string
  trips: number
  days: number
}

export interface TripTypeStat {
  type: TripType
  label: string
  trips: number
  days: number
}

export interface TripStats {
  start: string
  end: string
  tripCount: number
  /** 自然日天数 */
  days: number
  workdays: number
  weekendDays: number
  destinations: number
  avgDays: number
  longest: { id: number; destination: string; startDate: string; endDate: string; days: number } | null
  topDestinations: TripDestination[]
  monthly: TripMonth[]
  byType: TripTypeStat[]
  /** 上一个等长时间段内的出差情况 */
  prev: { tripCount: number; days: number }
}

// ---------- 项目管理助手 ----------

export type PmStatus = 'active' | 'paused' | 'done' | 'closed' | string

/** 一个项目 */
export interface PmProject {
  id: number
  name: string
  description: string | null
  status: PmStatus
  priority: string
  /** 完成进度 0 - 100 */
  progress: number
  startDate: string | null
  dueDate: string | null
  /** 默认审批领导 */
  leader: string | null
}

/** 项目及其汇总信息 */
export interface PmProjectItem {
  project: PmProject
  milestoneTotal: number
  milestoneDone: number
  nextMilestone: string | null
  nextMilestoneDate: string | null
  openBlockers: number
  pendingResources: number
  pendingApprovals: number
  overdue: boolean
  dueSoon: boolean
}

/** 进展记录 */
export interface PmLog {
  id: number
  projectId: number
  workDate: string
  content: string
  progress: number | null
}

/** 节点 */
export interface PmMilestone {
  id: number
  projectId: number
  title: string
  dueDate: string | null
  status: string
  doneDate: string | null
}

/** 卡点 */
export interface PmBlocker {
  id: number
  projectId: number
  title: string
  detail: string | null
  owner: string | null
  raisedDate: string
  status: string
  resolvedDate: string | null
  resolution: string | null
}

/** 所需资源 */
export interface PmResource {
  id: number
  projectId: number
  name: string
  amount: string | null
  status: string
  note: string | null
}

/** 审批事项 */
export interface PmApproval {
  id: number
  projectId: number
  title: string
  approver: string | null
  submitDate: string
  status: string
  resultDate: string | null
  remark: string | null
}

export interface PmDetail {
  logs: PmLog[]
  milestones: PmMilestone[]
  blockers: PmBlocker[]
  resources: PmResource[]
  approvals: PmApproval[]
}

export type PmChildKind = 'logs' | 'milestones' | 'blockers' | 'resources' | 'approvals'

/** 近期议程中的一项：project 项目到期 / milestone 节点 / approval 审批 / blocker 卡点 */
export interface PmAgenda {
  kind: string
  text: string
  date: string | null
  projectId: number
}

export interface PmOverview {
  total: number
  active: number
  paused: number
  done: number
  overdue: number
  dueSoon: number
  blocked: number
  awaitingApproval: number
  milestoneOpen: number
  agenda: PmAgenda[]
}
