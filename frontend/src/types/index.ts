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
  openMode: 'BLANK' | 'IFRAME'
  sort: number
  status: number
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
}

export interface ChatMessage {
  role: 'system' | 'user' | 'assistant'
  content: string
}

export interface Conversation {
  id: number
  title: string
  providerCode: string
  updateTime: string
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
  overview: { calls: number; success: number; successRate: number; tokens: number; avgCostMs: number }
  byDay: { date: string; calls: number; success: number; tokens: number }[]
  byProvider: { code: string; calls: number; success: number; tokens: number; avgCostMs: number }[]
  totalCalls: number
}
