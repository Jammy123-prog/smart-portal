import { del, get, post, put } from './request'
import type {
  Agent,
  ChatMessage,
  CommandResult,
  CompareRound,
  Conversation,
  ManagedUser,
  ModelProvider,
  QuotaAlert,
  UsageStats,
} from '@/types'

export const providersApi = () => get<ModelProvider[]>('/api/model/providers')
export const providerTypesApi = () => get<{ type: string; impl: string }[]>('/api/model/providers/types')
export const saveProviderApi = (data: Partial<ModelProvider>) => post<ModelProvider>('/api/model/providers', data)
export const deleteProviderApi = (id: number) => del<void>(`/api/model/providers/${id}`)
export const testProviderApi = (id: number) =>
  post<{ provider: string; model: string; ok: boolean; reply?: string; error?: string; costMs: number }>(
    `/api/model/providers/${id}/test`,
  )
export const fetchModelsApi = (data: { type: string; baseUrl: string; apiKey?: string }) =>
  post<string[]>('/api/model/providers/models', data)
export const usageStatsApi = (days = 7) => get<UsageStats>('/api/model/stats', { days })

// 费用与配额
export const quotaAlertsApi = () => get<QuotaAlert[]>('/api/model/quota/alerts')

// 智能体
export const agentsApi = () => get<Agent[]>('/api/model/agents')
export const allAgentsApi = () => get<Agent[]>('/api/model/agents/all')
export const saveAgentApi = (data: Partial<Agent>) => post<Agent>('/api/model/agents', data)
export const deleteAgentApi = (id: number) => del<void>(`/api/model/agents/${id}`)

// 模型对比
export const compareApi = (data: { providerCodes: string[]; content: string; temperature?: number }) =>
  post<CompareRound>('/api/model/chat/compare', data, 180000)

// 自然语言指令
export const commandApi = (text: string) => post<CommandResult>('/api/model/command', { text }, 40000)

export const usersApi = () => get<ManagedUser[]>('/api/users')
export const createUserApi = (data: { username: string; password: string; nickname?: string; role?: string }) =>
  post<ManagedUser>('/api/users', data)
export const updateUserApi = (data: { id: number; nickname?: string; role?: string; status?: number }) =>
  put<void>('/api/users', data)
export const resetPasswordApi = (id: number, newPassword: string) =>
  put<void>('/api/users/password', { id, newPassword })
export const deleteUserApi = (id: number) => del<void>(`/api/users/${id}`)

export const conversationsApi = () => get<Conversation[]>('/api/model/conversations')
export const historyApi = (id: number) =>
  get<{ conversationId: number; title: string; providerCode: string; agentId?: number | null; messages: ChatMessage[] }>(
    `/api/model/conversations/${id}`,
  )
export const deleteConversationApi = (id: number) => del<void>(`/api/model/conversations/${id}`)
export const clearConversationsApi = () => del<void>('/api/model/conversations')
export const renameConversationApi = (id: number, title: string) =>
  put<void>(`/api/model/conversations/${id}`, { title })

export interface StreamFrame {
  /** reset：主模型失败并切换到备用模型，前端需清空已输出内容 */
  type: 'delta' | 'reset' | 'end' | 'error'
  data: unknown
}

/** POST + 流式读取 SSE（EventSource 不支持自定义 Header，故用 fetch） */
export async function chatStreamApi(
  body: { providerCode?: string; conversationId?: number; content: string; temperature?: number; agentId?: number; images?: string[] },
  onFrame: (f: StreamFrame) => void,
  signal?: AbortSignal,
) {
  const resp = await fetch('/api/model/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      Authorization: `Bearer ${localStorage.getItem('sp_token') ?? ''}`,
    },
    body: JSON.stringify(body),
    signal,
  })
  if (!resp.ok || !resp.body) throw new Error(`HTTP ${resp.status}`)
  const reader = resp.body.getReader()
  const decoder = new TextDecoder()
  let buf = ''
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    buf += decoder.decode(value, { stream: true })
    const parts = buf.split('\n\n')
    buf = parts.pop() ?? ''
    for (const part of parts) {
      for (const line of part.split('\n')) {
        if (!line.startsWith('data:')) continue
        try {
          onFrame(JSON.parse(line.slice(5).trim()) as StreamFrame)
        } catch {
          /* 忽略无法解析的行 */
        }
      }
    }
  }
}
