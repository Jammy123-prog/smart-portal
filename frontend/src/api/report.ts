import { http } from '@/api/request'
import type { ReportItem, ReportTemplateInfo, WorkLog } from '@/types'

export const workLogsApi = (start?: string, end?: string) =>
  http
    .get('/api/report/logs', { params: { start, end } })
    .then((r) => r.data.data as WorkLog[])

export const addWorkLogApi = (workDate: string, content: string) =>
  http.post('/api/report/logs', { workDate, content }).then((r) => r.data.data as WorkLog)

export const updateWorkLogApi = (id: number, content: string) =>
  http.put(`/api/report/logs/${id}`, { content }).then((r) => r.data.data as WorkLog)

export const deleteWorkLogApi = (id: number) => http.delete(`/api/report/logs/${id}`).then(() => undefined)

export const searchWorkLogsApi = (keyword: string) =>
  http.get('/api/report/logs/search', { params: { keyword } }).then((r) => r.data.data as WorkLog[])

/** 把时间段内已完成的待办带入工作记录，返回带入条数 */
export const importTodosApi = (start: string, end: string) =>
  http.post('/api/report/logs/import-todos', { start, end }).then((r) => (r.data.data as { imported: number }).imported)

export const reportTemplateApi = () =>
  http.get('/api/report/template').then((r) => (r.data.data as ReportTemplateInfo | null) ?? null)

export async function uploadReportTemplateApi(file: File) {
  const fd = new FormData()
  fd.append('file', file)
  return http.post('/api/report/template', fd).then((r) => r.data.data as ReportTemplateInfo)
}

export const deleteReportTemplateApi = () => http.delete('/api/report/template').then(() => undefined)

export const generateReportApi = (data: { startDate: string; endDate: string; providerCode?: string | null; requirements?: string }) =>
  // 生成可能耗时较长，单独放宽超时
  http.post('/api/report/generate', data, { timeout: 200000 }).then((r) => r.data.data as ReportItem)

export const reportsApi = () => http.get('/api/report/list').then((r) => r.data.data as ReportItem[])

export const updateReportApi = (id: number, data: { title?: string; content: string }) =>
  http.put(`/api/report/${id}`, data).then((r) => r.data.data as ReportItem)

export const deleteReportApi = (id: number) => http.delete(`/api/report/${id}`).then(() => undefined)

/** 导出 Word，返回文件内容与文件名 */
export async function exportReportApi(id: number): Promise<{ blob: Blob; name: string }> {
  const token = localStorage.getItem('sp_token')
  const resp = await fetch(`/api/report/${id}/docx`, { headers: token ? { Authorization: `Bearer ${token}` } : {} })
  if (!resp.ok) throw new Error('导出失败')
  const disposition = resp.headers.get('Content-Disposition') || ''
  let name = `周报-${id}.docx`
  const star = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (star) name = decodeURIComponent(star[1])
  return { blob: await resp.blob(), name }
}
