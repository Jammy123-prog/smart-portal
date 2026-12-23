<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { AlarmClock, Delete, Download, Edit, Flag, Plus, Search, Stamp, WarningFilled } from '@element-plus/icons-vue'
import {
  addPmProjectApi,
  date,
  deletePmApprovalApi,
  deletePmBlockerApi,
  deletePmLogApi,
  deletePmMilestoneApi,
  deletePmProjectApi,
  deletePmResourceApi,
  exportPmApi,
  pmDetailApi,
  pmOverviewApi,
  pmProjectsApi,
  text,
  updatePmMilestoneApi,
  updatePmProjectApi,
} from '@/api/pm'
import PmChildDialog from '@/components/PmChildDialog.vue'
import type {
  PmAgenda,
  PmApproval,
  PmBlocker,
  PmChildKind,
  PmDetail,
  PmLog,
  PmMilestone,
  PmOverview,
  PmProjectItem,
  PmResource,
} from '@/types'

defineOptions({ name: 'ProjectsView' })

/**
 * 项目管理助手
 * 总览卡片、近期议程、项目卡片；点开项目后在抽屉里维护进展、节点、卡点、所需资源与审批
 */

// ---------- 字典 ----------
const STATUS: Record<string, string> = { active: '进行中', paused: '已暂停', done: '已完成', closed: '已终止' }
const STATUS_TAG: Record<string, 'primary' | 'warning' | 'success' | 'info'> = {
  active: 'primary',
  paused: 'warning',
  done: 'success',
  closed: 'info',
}
const PRIORITY: Record<string, string> = { high: '高', normal: '普通', low: '低' }
const KIND_LABEL: Record<PmChildKind, string> = {
  logs: '进展',
  milestones: '节点',
  blockers: '卡点',
  resources: '资源',
  approvals: '审批事项',
}
const isFinished = (status: string) => status === 'done' || status === 'closed'

// ---------- 数据 ----------
const loading = ref(false)
const items = ref<PmProjectItem[]>([])
const overview = ref<PmOverview | null>(null)
const keyword = ref('')
const statusFilter = ref('')

async function load() {
  loading.value = true
  try {
    const [list, ov] = await Promise.all([pmProjectsApi(), pmOverviewApi()])
    apply(list, ov)
  } catch {
    /* 请求层已提示错误 */
  } finally {
    loading.value = false
  }
}

function apply(list: PmProjectItem[], ov: PmOverview) {
  items.value = list
  overview.value = ov
  // 抽屉里的项目用最新数据替换，进度和汇总数量随之刷新
  if (current.value) current.value = list.find((i) => i.project.id === current.value?.project.id) ?? current.value
}

/** 明细变动后只刷新列表和总览，不显示整页加载 */
async function refresh() {
  try {
    const [list, ov] = await Promise.all([pmProjectsApi(), pmOverviewApi()])
    apply(list, ov)
  } catch {
    /* 请求层已提示错误 */
  }
}

/** 下拉框清空后可能没有值，统一按空字符串处理 */
const activeStatus = computed(() => statusFilter.value || '')
const shown = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return items.value.filter((i) => {
    if (activeStatus.value && i.project.status !== activeStatus.value) return false
    return !kw || [i.project.name, i.project.description ?? '', i.project.leader ?? ''].some((s) => s.toLowerCase().includes(kw))
  })
})

const cards = computed(() => {
  const o = overview.value
  return [
    { key: '', label: '全部项目', value: o?.total ?? 0, sub: `${o?.paused ?? 0} 个已暂停`, tone: '' },
    { key: 'active', label: '进行中', value: o?.active ?? 0, sub: '需要持续推进', tone: '' },
    { key: 'done', label: '已完成', value: o?.done ?? 0, sub: '状态为已完成的项目', tone: 'good' },
    { key: 'overdue', label: '已逾期', value: o?.overdue ?? 0, sub: '过了到期日仍未完成', tone: 'bad' },
    { key: 'dueSoon', label: '7 天内到期', value: o?.dueSoon ?? 0, sub: '即将到期的进行中项目', tone: 'warn' },
    { key: 'blocked', label: '有卡点', value: o?.blocked ?? 0, sub: `${o?.milestoneOpen ?? 0} 个节点未完成`, tone: 'warn' },
    { key: 'awaitingApproval', label: '待审批', value: o?.awaitingApproval ?? 0, sub: '有审批中的事项', tone: '' },
  ]
})

/** 点击“已逾期 / 即将到期 / 有卡点 / 待审批”卡片时，按条件筛选项目卡片 */
const flagged = computed(() => ['overdue', 'dueSoon', 'blocked', 'awaitingApproval'].includes(activeStatus.value))

function toggleFilter(key: string) {
  statusFilter.value = activeStatus.value === key ? '' : key
}

const AGENDA_ICON: Record<string, unknown> = { project: AlarmClock, milestone: Flag, approval: Stamp, blocker: WarningFilled }
const AGENDA_CLASS: Record<string, string> = { project: 'a-project', milestone: 'a-milestone', approval: 'a-approval', blocker: 'a-blocker' }

// ---------- 日期 ----------
const fromIso = (s: string) => {
  const [y, m, d] = s.split('-').map(Number)
  return new Date(y, m - 1, d)
}
const startOfToday = () => {
  const d = new Date()
  d.setHours(0, 0, 0, 0)
  return d
}
const dayDiff = (s: string) => Math.round((fromIso(s).getTime() - startOfToday().getTime()) / 86400000)
/** 今天的日期，用于判断是否已过期 */
const TODAY = (() => {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
})()

/** 到期提示文字；已结束的项目不再提示 */
function dueText(p: PmProjectItem['project']) {
  if (isFinished(p.status)) return p.dueDate ? `到期日 ${p.dueDate}` : '未设到期日'
  if (!p.dueDate) return '未设到期日'
  const n = dayDiff(p.dueDate)
  if (n < 0) return `已逾期 ${-n} 天`
  if (n === 0) return '今天到期'
  if (n === 1) return '明天到期'
  return `${n} 天后到期`
}
const dueClass = (i: PmProjectItem) => (i.overdue ? 'overdue' : i.dueSoon ? 'soon' : '')

const short = (s: string | null) => (s ? s.slice(5) : '—')

// ---------- 项目：新增 / 修改 / 删除 ----------
type ChildRecord = PmLog | PmMilestone | PmBlocker | PmResource | PmApproval

const projectOpen = ref(false)
const projectSaving = ref(false)
const projectEditingId = ref<number | null>(null)
const projectForm = reactive({
  name: '',
  description: '',
  status: 'active',
  priority: 'normal',
  progress: 0,
  dates: null as [string, string] | null,
  leader: '',
})
const projectFormRef = ref<FormInstance>()
const projectRules: FormRules = {
  name: [{ required: true, message: '请填写项目名称', trigger: 'blur' }],
}

function openProjectForm(item?: PmProjectItem) {
  projectEditingId.value = item ? item.project.id : null
  const p = item?.project
  Object.assign(projectForm, {
    name: p?.name ?? '',
    description: p?.description ?? '',
    status: p?.status ?? 'active',
    priority: p?.priority ?? 'normal',
    progress: p?.progress ?? 0,
    dates: p?.startDate && p?.dueDate ? [p.startDate, p.dueDate] : null,
    leader: p?.leader ?? '',
  })
  projectOpen.value = true
}

async function saveProject() {
  if (!(await projectFormRef.value?.validate().catch(() => false))) return
  if (projectForm.dates && projectForm.dates[1] < projectForm.dates[0]) {
    ElMessage.warning('到期日期不能早于开始日期')
    return
  }
  projectSaving.value = true
  try {
    const body = {
      name: projectForm.name.trim(),
      description: text(projectForm.description),
      status: projectForm.status,
      priority: projectForm.priority,
      progress: projectForm.progress,
      startDate: date(projectForm.dates?.[0]),
      dueDate: date(projectForm.dates?.[1]),
      leader: text(projectForm.leader),
    }
    if (projectEditingId.value) await updatePmProjectApi(projectEditingId.value, body)
    else await addPmProjectApi(body)
    projectOpen.value = false
    ElMessage.success(projectEditingId.value ? '已修改' : '已新建项目')
    await Promise.all([refresh(), current.value ? loadDetail() : Promise.resolve()])
  } catch {
    /* 请求层已提示错误 */
  } finally {
    projectSaving.value = false
  }
}

async function removeProject(p: PmProjectItem) {
  try {
    await ElMessageBox.confirm(`删除「${p.project.name}」？项目的进展、节点、卡点、资源和审批会一并删除。`, '删除项目', {
      type: 'warning',
      confirmButtonText: '删除',
    })
  } catch {
    return
  }
  await deletePmProjectApi(p.project.id)
  if (current.value?.project.id === p.project.id) drawer.value = false
  ElMessage.success('已删除')
  await refresh()
}

// ---------- 项目详情抽屉 ----------
const drawer = ref(false)
const current = ref<PmProjectItem | null>(null)
const detail = ref<PmDetail | null>(null)
const detailLoading = ref(false)
const tab = ref<PmChildKind>('logs')

async function openProject(item: PmProjectItem) {
  current.value = item
  tab.value = 'logs'
  drawer.value = true
  await loadDetail()
}

async function loadDetail() {
  if (!current.value) return
  detailLoading.value = true
  try {
    detail.value = await pmDetailApi(current.value.project.id)
  } catch {
    /* 请求层已提示错误 */
  } finally {
    detailLoading.value = false
  }
}

/** 明细保存、删除后刷新抽屉和列表 */
async function afterChildChange() {
  await Promise.all([loadDetail(), refresh()])
}

// ---------- 明细：新增 / 修改 / 删除 ----------
const childOpen = ref(false)
const childKind = ref<PmChildKind>('logs')
const childRecord = ref<ChildRecord | null>(null)

function addChild(kind: PmChildKind) {
  childKind.value = kind
  childRecord.value = null
  childOpen.value = true
}

function editChild(kind: PmChildKind, row: ChildRecord) {
  childKind.value = kind
  childRecord.value = row
  childOpen.value = true
}

const REMOVE = {
  logs: deletePmLogApi,
  milestones: deletePmMilestoneApi,
  blockers: deletePmBlockerApi,
  resources: deletePmResourceApi,
  approvals: deletePmApprovalApi,
} as const

async function removeChild(kind: PmChildKind, row: ChildRecord) {
  try {
    await ElMessageBox.confirm(`删除这条${KIND_LABEL[kind]}？`, '删除', { type: 'warning', confirmButtonText: '删除' })
  } catch {
    return
  }
  if (!current.value) return
  await REMOVE[kind](current.value.project.id, row.id)
  ElMessage.success('已删除')
  await afterChildChange()
}

/** 节点右侧的开关：直接标记完成或改回未完成 */
async function toggleMilestone(m: PmMilestone) {
  if (!current.value) return
  const done = m.status !== 'done'
  try {
    await updatePmMilestoneApi(current.value.project.id, m.id, {
      title: m.title,
      dueDate: m.dueDate,
      status: done ? 'done' : 'pending',
      doneDate: null,
    })
    await afterChildChange()
  } catch {
    /* 请求层已提示错误 */
  }
}

/** 点击议程打开对应的项目 */
function openAgenda(a: PmAgenda) {
  const item = items.value.find((x) => x.project.id === a.projectId)
  if (item) openProject(item)
}

// ---------- 导出 ----------
async function exportCsv() {
  try {
    // “已逾期”这类筛选条件在导出接口里没有对应参数，此时导出全部项目
    const { blob, name } = await exportPmApi(flagged.value ? '' : activeStatus.value)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = name
    a.click()
    URL.revokeObjectURL(url)
  } catch {
    ElMessage.error('导出失败')
  }
}

onMounted(load)
</script>

<template>
  <div v-loading="loading" class="pm">
    <div class="sp-toolbar">
      <h2>项目管理助手</h2>
      <el-input v-model="keyword" :prefix-icon="Search" clearable placeholder="搜索项目名称、简介或审批领导" style="width: 250px" />
      <el-select v-model="statusFilter" clearable placeholder="全部状态" style="width: 140px">
        <el-option v-for="(label, key) in STATUS" :key="key" :label="label" :value="key" />
      </el-select>
      <span class="spacer" />
      <el-button :icon="Download" :disabled="!items.length" @click="exportCsv">导出清单</el-button>
      <el-button type="primary" :icon="Plus" @click="openProjectForm()">新建项目</el-button>
    </div>

    <div class="sp-stats">
      <div
        v-for="c in cards"
        :key="c.key || 'all'"
        class="sp-stat sp-card stat"
        :class="[c.tone, { active: activeStatus === c.key }]"
        role="button"
        @click="toggleFilter(c.key)"
      >
        <div class="label">{{ c.label }}</div>
        <div class="value">{{ c.value }}</div>
        <div class="sub">{{ c.sub }}</div>
      </div>
    </div>
    <div v-if="flagged" class="filter-tip">
      只显示「{{ cards.find((c) => c.key === statusFilter)?.label }}」的项目
      <el-button link type="primary" size="small" @click="statusFilter = ''">显示全部</el-button>
    </div>

    <div v-if="overview?.agenda.length" class="sp-card agenda">
      <div class="chart-title">近期需要处理<span class="chart-sub">已到期和未来 14 天内的事项</span></div>
      <div v-for="(a, i) in overview.agenda" :key="i" class="agenda-row" @click="openAgenda(a)">
        <el-icon :class="AGENDA_CLASS[a.kind]"><component :is="AGENDA_ICON[a.kind]" /></el-icon>
        <span class="agenda-text">{{ a.text }}</span>
        <span class="agenda-date sp-mono" :class="{ past: a.date && a.date < TODAY }">{{ a.date ?? '未设日期' }}</span>
      </div>
    </div>

    <el-empty v-if="!loading && !items.length" :image-size="90" class="empty">
      <template #description><span>还没有项目，先把手头的项目记进来</span></template>
      <el-button type="primary" :icon="Plus" @click="openProjectForm()">新建项目</el-button>
    </el-empty>
    <el-empty v-else-if="!shown.length" :image-size="90" description="没有符合条件的项目" />
    <div v-else class="grid">
      <div v-for="i in shown" :key="i.project.id" class="sp-card card" @click="openProject(i)">
        <div class="card-head">
          <span class="card-name" :title="i.project.name">{{ i.project.name }}</span>
          <el-tag v-if="i.project.priority !== 'normal'" size="small" :type="i.project.priority === 'high' ? 'danger' : 'info'" effect="plain">
            {{ PRIORITY[i.project.priority] }}
          </el-tag>
          <el-tag size="small" :type="STATUS_TAG[i.project.status] ?? 'info'">{{ STATUS[i.project.status] ?? i.project.status }}</el-tag>
        </div>
        <el-progress
          :percentage="i.project.progress"
          :stroke-width="8"
          :color="isFinished(i.project.status) ? '#36cfc9' : '#2f7cf6'"
        />
        <div class="row">
          <span class="muted">开始</span>
          <span class="sp-mono">{{ i.project.startDate ?? '未设置' }}</span>
          <span class="muted sep">到期</span>
          <span class="sp-mono">{{ i.project.dueDate ?? '未设置' }}</span>
        </div>
        <div class="row">
          <span class="due" :class="dueClass(i)">{{ dueText(i.project) }}</span>
        </div>
        <div v-if="i.nextMilestone" class="row">
          <el-icon class="muted"><Flag /></el-icon>
          <span class="muted">下一节点</span>
          <span class="ellipsis">{{ i.nextMilestone }}</span>
          <span v-if="i.nextMilestoneDate" class="sp-mono muted">{{ short(i.nextMilestoneDate) }}</span>
        </div>
        <div class="row tags">
          <span class="tag">节点 {{ i.milestoneDone }}/{{ i.milestoneTotal }}</span>
          <span class="tag" :class="{ warn: i.openBlockers > 0 }">卡点 {{ i.openBlockers }}</span>
          <span class="tag" :class="{ warn: i.pendingResources > 0 }">资源未到位 {{ i.pendingResources }}</span>
          <span class="tag" :class="{ warn: i.pendingApprovals > 0 }">审批中 {{ i.pendingApprovals }}</span>
        </div>
        <div class="row leader">
          <span class="muted">审批领导</span>
          <span class="ellipsis">{{ i.project.leader ?? '未设置' }}</span>
        </div>
      </div>
    </div>

    <!-- 项目详情 -->
    <el-drawer v-model="drawer" size="62%" :with-header="false" destroy-on-close>
      <div v-if="current" v-loading="detailLoading" class="detail">
        <div class="detail-head">
          <div class="detail-title">
            <el-tag size="small" :type="STATUS_TAG[current.project.status] ?? 'info'">{{ STATUS[current.project.status] ?? current.project.status }}</el-tag>
            <span class="detail-name">{{ current.project.name }}</span>
            <span class="sp-mono muted">进度 {{ current.project.progress }}%</span>
          </div>
          <div class="detail-actions">
            <el-button size="small" :icon="Edit" @click="openProjectForm(current)">编辑项目</el-button>
            <el-button size="small" type="danger" plain :icon="Delete" @click="removeProject(current)">删除项目</el-button>
          </div>
        </div>
        <div class="detail-meta sp-mono">
          {{ current.project.startDate ?? '未设置开始' }} 至 {{ current.project.dueDate ?? '未设置到期' }}
          <span class="due" :class="dueClass(current)">{{ dueText(current.project) }}</span>
          <span v-if="current.project.leader">· 审批领导 {{ current.project.leader }}</span>
        </div>
        <p v-if="current.project.description" class="detail-desc">{{ current.project.description }}</p>

        <el-tabs v-model="tab">
          <!-- 进展 -->
          <el-tab-pane name="logs">
            <template #label>进展<span class="count">{{ detail?.logs.length ?? 0 }}</span></template>
            <div class="pane-head">
              <span class="hint">每条进展可以同时更新项目进度</span>
              <el-button type="primary" size="small" :icon="Plus" @click="addChild('logs')">记录进展</el-button>
            </div>
            <el-table :data="detail?.logs ?? []" size="small">
              <el-table-column label="日期" width="120" class-name="sp-mono" prop="workDate" />
              <el-table-column prop="content" label="进展内容" min-width="260" show-overflow-tooltip />
              <el-table-column label="进度" width="90">
                <template #default="{ row }">{{ row.progress === null ? '—' : `${row.progress}%` }}</template>
              </el-table-column>
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" :icon="Edit" @click="editChild('logs', row)" />
                  <el-button link type="danger" size="small" :icon="Delete" @click="removeChild('logs', row)" />
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 节点 -->
          <el-tab-pane name="milestones">
            <template #label>节点<span class="count">{{ detail?.milestones.length ?? 0 }}</span></template>
            <div class="pane-head">
              <span class="hint">按计划日期排列，打开开关表示已完成</span>
              <el-button type="primary" size="small" :icon="Plus" @click="addChild('milestones')">添加节点</el-button>
            </div>
            <el-table :data="detail?.milestones ?? []" size="small">
              <el-table-column label="完成" width="70">
                <template #default="{ row }">
                  <el-switch size="small" :model-value="row.status === 'done'" @change="toggleMilestone(row)" />
                </template>
              </el-table-column>
              <el-table-column prop="title" label="节点" min-width="220">
                <template #default="{ row }">
                  <span :class="{ done: row.status === 'done' }">{{ row.title }}</span>
                </template>
              </el-table-column>
              <el-table-column label="计划日期" width="130" class-name="sp-mono">
                <template #default="{ row }">
                  <span :class="{ overdue: row.status !== 'done' && row.dueDate && row.dueDate < TODAY }">
                    {{ row.dueDate ?? '—' }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column label="完成日期" width="130" class-name="sp-mono">
                <template #default="{ row }">{{ row.doneDate ?? '—' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" :icon="Edit" @click="editChild('milestones', row)" />
                  <el-button link type="danger" size="small" :icon="Delete" @click="removeChild('milestones', row)" />
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 卡点 -->
          <el-tab-pane name="blockers">
            <template #label>卡点<span class="count">{{ current.openBlockers || undefined }}</span></template>
            <div class="pane-head">
              <span class="hint">记录阻碍项目推进的问题，以及由谁协调解决</span>
              <el-button type="primary" size="small" :icon="Plus" @click="addChild('blockers')">记录卡点</el-button>
            </div>
            <el-table :data="detail?.blockers ?? []" size="small">
              <el-table-column label="状态" width="90">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.status === 'resolved' ? 'success' : 'danger'" effect="plain">
                    {{ row.status === 'resolved' ? '已解决' : '未解决' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="卡点" min-width="220">
                <template #default="{ row }">
                  <div>{{ row.title }}</div>
                  <div v-if="row.detail" class="muted ellipsis" :title="row.detail">{{ row.detail }}</div>
                </template>
              </el-table-column>
              <el-table-column label="协调人" width="110" prop="owner" show-overflow-tooltip />
              <el-table-column label="提出日期" width="120" class-name="sp-mono" prop="raisedDate" />
              <el-table-column label="解决" min-width="160">
                <template #default="{ row }">
                  <template v-if="row.status === 'resolved'">
                    <span class="sp-mono">{{ row.resolvedDate }}</span>
                    <span v-if="row.resolution" class="muted ellipsis" :title="row.resolution"> · {{ row.resolution }}</span>
                  </template>
                  <span v-else class="muted">—</span>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" :icon="Edit" @click="editChild('blockers', row)" />
                  <el-button link type="danger" size="small" :icon="Delete" @click="removeChild('blockers', row)" />
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 所需资源 -->
          <el-tab-pane name="resources">
            <template #label>所需资源<span class="count">{{ current.pendingResources || undefined }}</span></template>
            <div class="pane-head">
              <span class="hint">项目需要的人力、设备、环境、预算等，以及是否到位</span>
              <el-button type="primary" size="small" :icon="Plus" @click="addChild('resources')">添加资源</el-button>
            </div>
            <el-table :data="detail?.resources ?? []" size="small">
              <el-table-column label="状态" width="100">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.status === 'ready' ? 'success' : 'warning'" effect="plain">
                    {{ row.status === 'ready' ? '已到位' : '未到位' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="name" label="资源" min-width="180" show-overflow-tooltip />
              <el-table-column prop="amount" label="数量" min-width="130">
                <template #default="{ row }">{{ row.amount ?? '—' }}</template>
              </el-table-column>
              <el-table-column prop="note" label="备注" min-width="200" show-overflow-tooltip>
                <template #default="{ row }">{{ row.note ?? '' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" :icon="Edit" @click="editChild('resources', row)" />
                  <el-button link type="danger" size="small" :icon="Delete" @click="removeChild('resources', row)" />
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <!-- 审批 -->
          <el-tab-pane name="approvals">
            <template #label>审批<span class="count">{{ current.pendingApprovals || undefined }}</span></template>
            <div class="pane-head">
              <span class="hint">需要领导审批的事项；未填写审批领导时使用项目上的审批领导</span>
              <el-button type="primary" size="small" :icon="Plus" @click="addChild('approvals')">添加审批事项</el-button>
            </div>
            <el-table :data="detail?.approvals ?? []" size="small">
              <el-table-column label="状态" width="90">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.status === 'approved' ? 'success' : row.status === 'rejected' ? 'danger' : 'warning'" effect="plain">
                    {{ row.status === 'approved' ? '已通过' : row.status === 'rejected' ? '已驳回' : '审批中' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="title" label="审批事项" min-width="200" show-overflow-tooltip />
              <el-table-column label="审批领导" width="110" prop="approver" show-overflow-tooltip />
              <el-table-column label="提交日期" width="120" class-name="sp-mono" prop="submitDate" />
              <el-table-column label="结果日期" width="120" class-name="sp-mono">
                <template #default="{ row }">{{ row.resultDate ?? '—' }}</template>
              </el-table-column>
              <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip>
                <template #default="{ row }">{{ row.remark ?? '' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="120">
                <template #default="{ row }">
                  <el-button link type="primary" size="small" :icon="Edit" @click="editChild('approvals', row)" />
                  <el-button link type="danger" size="small" :icon="Delete" @click="removeChild('approvals', row)" />
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-drawer>

    <!-- 明细的新增 / 修改 -->
    <PmChildDialog
      v-model="childOpen"
      :kind="childKind"
      :record="childRecord"
      :project-id="current?.project.id ?? 0"
      :leader="current?.project.leader ?? null"
      @saved="afterChildChange"
    />

    <!-- 项目的新增 / 修改 -->
    <el-dialog v-model="projectOpen" :title="projectEditingId ? '修改项目' : '新建项目'" width="600px" destroy-on-close>
      <el-form ref="projectFormRef" :model="projectForm" :rules="projectRules" label-width="88px">
        <el-form-item label="项目名称" prop="name">
          <el-input v-model="projectForm.name" maxlength="100" show-word-limit placeholder="手头的项目" />
        </el-form-item>
        <el-form-item label="状态">
          <el-radio-group v-model="projectForm.status">
            <el-radio v-for="(label, key) in STATUS" :key="key" :value="key">{{ label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="优先级">
          <el-radio-group v-model="projectForm.priority">
            <el-radio v-for="(label, key) in PRIORITY" :key="key" :value="key">{{ label }}</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="起止日期">
          <el-date-picker
            v-model="projectForm.dates"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="开始日期"
            end-placeholder="到期日期"
            unlink-panels
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="审批领导">
          <el-input v-model="projectForm.leader" maxlength="100" placeholder="这个项目的审批领导（选填）" />
        </el-form-item>
        <el-form-item label="项目进度">
          <div class="progress-row">
            <el-slider v-model="projectForm.progress" :show-tooltip="false" class="slider" />
            <span class="sp-mono">{{ projectForm.progress }}%</span>
          </div>
        </el-form-item>
        <el-form-item label="项目简介">
          <el-input v-model="projectForm.description" type="textarea" :rows="3" maxlength="2000" show-word-limit placeholder="项目目标、背景、当前阶段（选填）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="projectOpen = false">取消</el-button>
        <el-button type="primary" :loading="projectSaving" @click="saveProject">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.pm {
  max-width: 1500px;
}
.pm h2 {
  margin: 0;
  font-size: 18px;
}
.stat {
  cursor: pointer;
  transition: border-color 0.15s;
}
.stat:hover,
.stat.active {
  border-color: var(--sp-accent);
}
.stat.bad .value {
  color: #f56c6c;
}
.stat.warn .value {
  color: #e6a23c;
}
.stat.good .value {
  color: #36cfc9;
}
.filter-tip {
  margin: -6px 0 12px;
  font-size: 13px;
  color: var(--sp-text-2);
}
.agenda {
  padding: 14px 16px;
  margin-bottom: 16px;
}
.agenda-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 7px 0;
  cursor: pointer;
  border-bottom: 1px solid var(--sp-border);
}
.agenda-row:last-child {
  border-bottom: none;
}
.agenda-row:hover .agenda-text {
  color: var(--sp-accent);
}
.agenda-text {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.agenda-date {
  color: var(--sp-text-3);
}
.a-project {
  color: #e6a23c;
}
.a-milestone {
  color: var(--sp-accent);
}
.a-approval {
  color: #9b6cf0;
}
.a-blocker {
  color: #f56c6c;
}
.empty {
  padding: 60px 0;
}
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(330px, 1fr));
  gap: 14px;
}
.card {
  padding: 14px 16px;
  cursor: pointer;
  transition: border-color 0.15s;
}
.card:hover {
  border-color: var(--sp-accent);
}
.card-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.card-name {
  flex: 1;
  min-width: 0;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.row {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
  font-size: 13px;
  min-width: 0;
}
.row .sep {
  margin-left: 6px;
}
.row.leader {
  margin-top: 6px;
}
.muted {
  color: var(--sp-text-2);
  font-size: 12px;
}
.ellipsis {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.due {
  font-weight: 600;
}
.due.overdue {
  color: #f56c6c;
}
.due.soon {
  color: #e6a23c;
}
.tags {
  flex-wrap: wrap;
  gap: 6px;
}
.tag {
  padding: 1px 8px;
  border-radius: 10px;
  font-size: 12px;
  background: var(--sp-fill);
  color: var(--sp-text-2);
}
.tag.warn {
  background: rgba(230, 162, 60, 0.16);
  color: #e6a23c;
}
.chart-title {
  font-weight: 600;
  margin-bottom: 4px;
}
.chart-sub {
  font-weight: 400;
  font-size: 12px;
  color: var(--sp-text-2);
  margin-left: 8px;
}
/* 详情抽屉 */
.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.detail-title {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}
.detail-name {
  font-size: 18px;
  font-weight: 700;
}
.detail-meta {
  margin-top: 8px;
  font-size: 12px;
  color: var(--sp-text-2);
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  align-items: center;
}
.detail-desc {
  margin: 10px 0 0;
  padding: 10px 12px;
  border-radius: var(--sp-radius);
  background: var(--sp-panel-2);
  color: var(--sp-text-2);
  font-size: 13px;
  line-height: 1.6;
  white-space: pre-wrap;
}
.count {
  margin-left: 4px;
  font-size: 12px;
  color: var(--sp-text-3);
}
.pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}
.hint {
  font-size: 12px;
  color: var(--sp-text-2);
}
.past {
  color: #f56c6c;
}
.done {
  color: var(--sp-text-3);
  text-decoration: line-through;
}
.overdue {
  color: #f56c6c;
}
.progress-row {
  display: flex;
  align-items: center;
  gap: 14px;
  width: 100%;
}
.slider {
  flex: 1;
}
</style>
