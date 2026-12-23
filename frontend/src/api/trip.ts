import { http } from '@/api/request'
import type { Trip, TripSaveResult, TripStats } from '@/types'

/** 时间段内（与时间段有交集）的出差记录，可按关键词筛选 */
export const tripsApi = (start?: string, end?: string, keyword?: string) =>
  http.get('/api/trip/list', { params: { start, end, keyword } }).then((r) => r.data.data as Trip[])

export const tripStatsApi = (start: string, end: string) =>
  http.get('/api/trip/stats', { params: { start, end } }).then((r) => r.data.data as TripStats)

export const addTripApi = (data: TripForm) => http.post('/api/trip', data).then((r) => r.data.data as TripSaveResult)

export const updateTripApi = (id: number, data: TripForm) =>
  http.put(`/api/trip/${id}`, data).then((r) => r.data.data as TripSaveResult)

export const deleteTripApi = (id: number) => http.delete(`/api/trip/${id}`).then(() => undefined)

export interface TripForm {
  startDate: string
  endDate: string
  destination: string
  purpose: string
  type: string
  remark: string
}

/** 导出时间段内的出差记录，返回文件内容与文件名 */
export async function exportTripsApi(start: string, end: string): Promise<{ blob: Blob; name: string }> {
  const token = localStorage.getItem('sp_token')
  const resp = await fetch(`/api/trip/export?start=${start}&end=${end}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
  if (!resp.ok) throw new Error('导出失败')
  const disposition = resp.headers.get('Content-Disposition') || ''
  let name = `出差记录-${start}至${end}.csv`
  const star = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (star) name = decodeURIComponent(star[1])
  return { blob: await resp.blob(), name }
}
