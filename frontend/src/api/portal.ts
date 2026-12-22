import { del, get, http, post, put } from './request'
import type { AppGroup, AppHealth, AuthResp, Category, PortalApp, Todo, TopApp, UserInfo, Widget } from '@/types'

export const loginApi = (data: { username: string; password: string }) => post<AuthResp>('/api/auth/login', data)
export const meApi = () => get<UserInfo>('/api/auth/me')
export const siteApi = () => get<{ brand: string }>('/api/auth/site')
export const updateProfileApi = (data: { nickname?: string; oldPassword?: string; newPassword?: string }) =>
  put<UserInfo>('/api/auth/profile', data)

export async function workbenchApi(keyword?: string): Promise<AppGroup[]> {
  return (await get<{ groups: AppGroup[] }>('/api/portal/workbench', { keyword })).groups
}
export const enabledAppsApi = () => get<PortalApp[]>('/api/portal/apps/enabled')
export const recentApi = (limit = 8) => get<PortalApp[]>('/api/portal/apps/recent', { limit })
export const visitApi = (id: number) => post<void>(`/api/portal/apps/${id}/visit`)
export const topAppsApi = () => get<TopApp[]>('/api/portal/apps/top')
export const favoriteIdsApi = () => get<number[]>('/api/portal/favorites')
export const toggleFavoriteApi = (id: number) => post<{ favorite: boolean }>(`/api/portal/favorites/${id}`)
export const removeFavoriteApi = (id: number) => del<void>(`/api/portal/favorites/${id}`)

export const categoriesApi = () => get<Category[]>('/api/portal/categories')
export const saveCategoryApi = (data: Partial<Category>) => post<Category>('/api/portal/categories', data)
export const deleteCategoryApi = (id: number) => del<void>(`/api/portal/categories/${id}`)

export const exportPortalApi = () => get<unknown>('/api/portal/export')
export const importPortalApi = (data: unknown) => post<{ created: number; updated: number }>('/api/portal/import', data)
export const appsApi = () => get<PortalApp[]>('/api/portal/apps')
export const saveAppApi = (data: Partial<PortalApp>) => post<PortalApp>('/api/portal/apps', data)
export const deleteAppApi = (id: number) => del<void>(`/api/portal/apps/${id}`)

// 可用性监测
export const appHealthApi = () => get<Record<string, AppHealth>>('/api/portal/apps/health')
export const checkHealthApi = (ids?: number[]) =>
  post<Record<string, AppHealth>>('/api/portal/apps/health/check', ids ?? [])

// 个人宫格排序
export const myOrderApi = () => get<Record<string, number>>('/api/portal/apps/order')
export const saveOrderApi = (appIds: number[]) => post<void>('/api/portal/apps/order', appIds)
export const resetOrderApi = (categoryId: number) =>
  del<void>(`/api/portal/apps/order?categoryId=${categoryId}`)

// 工作台小组件与待办
export const widgetsApi = () => get<Widget[]>('/api/portal/widgets')
export const saveWidgetsApi = (data: { type: string; config?: Record<string, unknown> }[]) =>
  put<Widget[]>('/api/portal/widgets', data)
export const updateWidgetConfigApi = (id: number, config: Record<string, unknown>) =>
  put<Widget>(`/api/portal/widgets/${id}/config`, config)
export const todosApi = () => get<Todo[]>('/api/portal/todos')
export const addTodoApi = (content: string) => post<Todo>('/api/portal/todos', { content })
export const updateTodoApi = (id: number, data: { content?: string; done?: number }) =>
  put<Todo>(`/api/portal/todos/${id}`, data)
export const deleteTodoApi = (id: number) => del<void>(`/api/portal/todos/${id}`)
export const clearDoneTodosApi = () => del<{ cleared: number }>('/api/portal/todos/done')
export async function uploadApi(file: File): Promise<string> {
  const fd = new FormData()
  fd.append('file', file)
  const r = await http.post<{ data: { url: string } }>('/api/portal/upload', fd)
  return r.data.data.url
}
