import { http } from '@/api/request'
import type { PmApproval, PmBlocker, PmDetail, PmLog, PmMilestone, PmOverview, PmProject, PmProjectItem, PmResource } from '@/types'

/** 可选的日期字段：空字符串按未填写处理 */
const date = (s?: string | null) => (s ? s : null)
const text = (s?: string | null) => (s && s.trim() ? s.trim() : null)

// ---------- 项目 ----------

export interface PmProjectReq {
  name: string
  description?: string | null
  status: string
  priority: string
  progress: number
  startDate?: string | null
  dueDate?: string | null
  leader?: string | null
}

export const pmProjectsApi = () => http.get('/api/pm/projects').then((r) => r.data.data as PmProjectItem[])
export const pmOverviewApi = () => http.get('/api/pm/overview').then((r) => r.data.data as PmOverview)
export const pmDetailApi = (id: number) => http.get(`/api/pm/projects/${id}`).then((r) => r.data.data as PmDetail)
export const addPmProjectApi = (data: PmProjectReq) => http.post('/api/pm/projects', data).then((r) => r.data.data as PmProject)
export const updatePmProjectApi = (id: number, data: PmProjectReq) =>
  http.put(`/api/pm/projects/${id}`, data).then((r) => r.data.data as PmProject)
export const deletePmProjectApi = (id: number) => http.delete(`/api/pm/projects/${id}`).then(() => undefined)

/** 导出项目清单，status 为空时导出全部 */
export async function exportPmApi(status: string): Promise<{ blob: Blob; name: string }> {
  const token = localStorage.getItem('sp_token')
  const resp = await fetch(`/api/pm/export${status ? `?status=${status}` : ''}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  })
  if (!resp.ok) throw new Error('导出失败')
  const star = /filename\*=UTF-8''([^;]+)/i.exec(resp.headers.get('Content-Disposition') || '')
  const name = star ? decodeURIComponent(star[1]) : '项目清单.csv'
  return { blob: await resp.blob(), name }
}

// ---------- 明细 ----------

export interface PmLogReq {
  workDate: string
  content: string
  progress: number | null
}
export interface PmMilestoneReq {
  title: string
  dueDate: string | null
  status: string
  doneDate: string | null
}
export interface PmBlockerReq {
  title: string
  detail: string | null
  owner: string | null
  raisedDate: string
  status: string
  resolvedDate: string | null
  resolution: string | null
}
export interface PmResourceReq {
  name: string
  amount: string | null
  status: string
  note: string | null
}
export interface PmApprovalReq {
  title: string
  approver: string | null
  submitDate: string
  status: string
  resultDate: string | null
  remark: string | null
}

const base = (id: number) => `/api/pm/projects/${id}`

export const addPmLogApi = (id: number, data: PmLogReq) => http.post(`${base(id)}/logs`, data).then((r) => r.data.data as PmLog)
export const updatePmLogApi = (id: number, cid: number, data: PmLogReq) =>
  http.put(`${base(id)}/logs/${cid}`, data).then((r) => r.data.data as PmLog)
export const deletePmLogApi = (id: number, cid: number) => http.delete(`${base(id)}/logs/${cid}`).then(() => undefined)

export const addPmMilestoneApi = (id: number, data: PmMilestoneReq) =>
  http.post(`${base(id)}/milestones`, data).then((r) => r.data.data as PmMilestone)
export const updatePmMilestoneApi = (id: number, cid: number, data: PmMilestoneReq) =>
  http.put(`${base(id)}/milestones/${cid}`, data).then((r) => r.data.data as PmMilestone)
export const deletePmMilestoneApi = (id: number, cid: number) =>
  http.delete(`${base(id)}/milestones/${cid}`).then(() => undefined)

export const addPmBlockerApi = (id: number, data: PmBlockerReq) =>
  http.post(`${base(id)}/blockers`, data).then((r) => r.data.data as PmBlocker)
export const updatePmBlockerApi = (id: number, cid: number, data: PmBlockerReq) =>
  http.put(`${base(id)}/blockers/${cid}`, data).then((r) => r.data.data as PmBlocker)
export const deletePmBlockerApi = (id: number, cid: number) =>
  http.delete(`${base(id)}/blockers/${cid}`).then(() => undefined)

export const addPmResourceApi = (id: number, data: PmResourceReq) =>
  http.post(`${base(id)}/resources`, data).then((r) => r.data.data as PmResource)
export const updatePmResourceApi = (id: number, cid: number, data: PmResourceReq) =>
  http.put(`${base(id)}/resources/${cid}`, data).then((r) => r.data.data as PmResource)
export const deletePmResourceApi = (id: number, cid: number) =>
  http.delete(`${base(id)}/resources/${cid}`).then(() => undefined)

export const addPmApprovalApi = (id: number, data: PmApprovalReq) =>
  http.post(`${base(id)}/approvals`, data).then((r) => r.data.data as PmApproval)
export const updatePmApprovalApi = (id: number, cid: number, data: PmApprovalReq) =>
  http.put(`${base(id)}/approvals/${cid}`, data).then((r) => r.data.data as PmApproval)
export const deletePmApprovalApi = (id: number, cid: number) =>
  http.delete(`${base(id)}/approvals/${cid}`).then(() => undefined)

export { date, text }
