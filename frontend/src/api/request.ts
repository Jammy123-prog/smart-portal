import axios from 'axios'
import { ElMessage } from 'element-plus'
import type { R } from '@/types'

export const http = axios.create({ baseURL: '/', timeout: 60000 })

http.interceptors.request.use((cfg) => {
  const token = localStorage.getItem('sp_token')
  if (token) cfg.headers.Authorization = `Bearer ${token}`
  return cfg
})

http.interceptors.response.use(
  (resp) => {
    const body = resp.data as R<unknown>
    if (body && typeof body.code === 'number' && body.code !== 0) {
      ElMessage.error(body.msg || '请求失败')
      return Promise.reject(new Error(body.msg))
    }
    return resp
  },
  (err) => {
    if (err.response?.status === 401) {
      localStorage.removeItem('sp_token')
      if (!location.pathname.startsWith('/login')) location.href = '/login'
    } else {
      ElMessage.error(err.response?.data?.msg || err.message || '网络异常')
    }
    return Promise.reject(err)
  },
)

export async function get<T>(url: string, params?: Record<string, unknown>): Promise<T> {
  const r = await http.get<R<T>>(url, { params })
  return r.data.data
}

export async function post<T>(url: string, data?: unknown, timeout?: number): Promise<T> {
  const r = await http.post<R<T>>(url, data, timeout ? { timeout } : undefined)
  return r.data.data
}

export async function put<T>(url: string, data?: unknown): Promise<T> {
  const r = await http.put<R<T>>(url, data)
  return r.data.data
}

export async function del<T>(url: string): Promise<T> {
  const r = await http.delete<R<T>>(url)
  return r.data.data
}
