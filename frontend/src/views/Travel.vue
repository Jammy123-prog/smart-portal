<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import * as echarts from 'echarts'
import { Download, Location, Plus, Search, Timer } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import {
  addTripApi,
  deleteTripApi,
  exportTripsApi,
  tripsApi,
  tripStatsApi,
  updateTripApi,
  type TripForm,
} from '@/api/trip'
import type { Trip, TripStats } from '@/types'

defineOptions({ name: 'TravelView' })

/**
 * 出差助手
 * 记录每次出差的起止日期、地点与事项；默认统计今年至今，可切换到去年、近 12 个月或任意时间段，
 * 展示出差次数与天数、可按逐日 / 月度 / 年度切换的趋势、常去地点、出差日历和明细，明细可导出
 */

// ---------- 日期工具 ----------
const pad = (n: number) => String(n).padStart(2, '0')
const iso = (d: Date) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
const fromIso = (s: string) => {
  const [y, m, d] = s.split('-').map(Number)
  return new Date(y, m - 1, d)
}
const addDays = (d: Date, n: number) => {
  const r = new Date(d)
  r.setDate(r.getDate() + n)
  return r
}
/** 两个 yyyy-mm-dd 之间的天数（含首尾） */
const countDays = (a: string, b: string) => Math.round((fromIso(b).getTime() - fromIso(a).getTime()) / 86400000) + 1
const today = iso(new Date())

const TYPES: Record<string, string> = {
  project: '项目交付',
  visit: '客户拜访',
  meeting: '会议培训',
  biz: '商务拓展',
  other: '其他',
}

// ---------- 时间段 ----------
const yearStart = () => iso(new Date(new Date().getFullYear(), 0, 1))
const presetRanges: Record<string, () => [string, string]> = {
  ytd: () => [yearStart(), today],
  lastYear: () => {
    const y = new Date().getFullYear() - 1
    return [`${y}-01-01`, `${y}-12-31`]
  },
  year12: () => [iso(addDays(new Date(), -364)), today],
}
const PRESETS = [
  { value: 'ytd', label: '今年至今' },
  { value: 'lastYear', label: '去年' },
  { value: 'year12', label: '近 12 个月' },
]
const range = ref<[string, string]>(presetRanges.ytd())
/** 当前时间段恰好等于某个快捷选项时，选中该选项 */
const preset = computed(() => {
  const found = Object.entries(presetRanges).find(([, fn]) => {
    const [s, e] = fn()
    return s === range.value[0] && e === range.value[1]
  })
  return found ? found[0] : 'custom'
})

function pickPreset(value: string | number | boolean | undefined) {
  const key = String(value)
  const fn = presetRanges[key]
  if (fn) range.value = fn()
}

function pickRange(value: unknown) {
  if (Array.isArray(value) && value.length === 2 && value[0] && value[1]) {
    range.value = [String(value[0]), String(value[1])]
  }
}

const rangeLabel = computed(() => `${range.value[0]} 至 ${range.value[1]}`)
const inThisYear = computed(() => range.value[0].slice(0, 4) === range.value[1].slice(0, 4))
/** 统计期的总天数（含首尾） */
const rangeDays = computed(() => countDays(range.value[0], range.value[1]))
/** 统计期跨过的月份数 */
const monthCount = computed(() => {
  const [s, e] = range.value
  return (Number(e.slice(0, 4)) - Number(s.slice(0, 4))) * 12 + Number(e.slice(5, 7)) - Number(s.slice(5, 7)) + 1
})
/** 统计期跨过的年份数 */
const yearCount = computed(() => Number(range.value[1].slice(0, 4)) - Number(range.value[0].slice(0, 4)) + 1)

// ---------- 趋势粒度 ----------
/** 趋势图按什么汇总：逐日、月度或年度 */
type Granularity = 'day' | 'month' | 'year'
const GRANULARITIES: { value: Granularity; label: string }[] = [
  { value: 'day', label: '逐日' },
  { value: 'month', label: '月度' },
  { value: 'year', label: '年度' },
]
/** 逐日最多展示三个月，再长就看月度 */
const MAX_DAY_POINTS = 92
const granularityAvailable = computed<Record<Granularity, boolean>>(() => ({
  day: rangeDays.value <= MAX_DAY_POINTS,
  month: true,
  year: yearCount.value > 1,
}))
/** 用户手动选择的粒度；为 auto 时按统计期长短自动选择 */
const granularity = ref<Granularity | 'auto'>('auto')
const activeGranularity = computed<Granularity>(() => {
  if (granularity.value !== 'auto' && granularityAvailable.value[granularity.value]) return granularity.value
  if (rangeDays.value <= 62) return 'day'
  return monthCount.value <= 36 ? 'month' : 'year'
})
const GRANULARITY_NAME: Record<Granularity, string> = { day: '逐日趋势', month: '月度趋势', year: '年度趋势' }

interface TrendPoint {
  label: string
  /** 提示框里的完整名称 */
  tip: string
  trips: number
  days: number
}

/**
 * 趋势图的各个数据点。月度、年度的次数与天数取自统计接口；
 * 逐日的天数由明细按天展开得到（跨出统计期的部分不计）
 */
const trend = computed<TrendPoint[]>(() => {
  const g = activeGranularity.value
  const monthly = stats.value?.monthly ?? []
  if (g === 'month') {
    return monthly.map((m) => ({ label: inThisYear.value ? `${Number(m.month.slice(5))}月` : m.month.slice(2), tip: `${m.month.slice(0, 4)} 年 ${Number(m.month.slice(5))} 月`, trips: m.trips, days: m.days }))
  }
  if (g === 'year') {
    const byYear = new Map<string, TrendPoint>()
    for (const m of monthly) {
      const y = m.month.slice(0, 4)
      const p = byYear.get(y) ?? { label: `${y}年`, tip: `${y} 年`, trips: 0, days: 0 }
      p.trips += m.trips
      p.days += m.days
      byYear.set(y, p)
    }
    return Array.from(byYear.values())
  }
  const cover = new Map<string, number>()
  const starts = new Map<string, number>()
  for (const t of trips.value) {
    const a = t.startDate < range.value[0] ? range.value[0] : t.startDate
    const b = t.endDate > range.value[1] ? range.value[1] : t.endDate
    if (a > b) continue
    starts.set(a, (starts.get(a) ?? 0) + 1)
    for (let d = fromIso(a), i = 0; i < MAX_DAY_POINTS && iso(d) <= b; d = addDays(d, 1), i++) {
      const key = iso(d)
      cover.set(key, (cover.get(key) ?? 0) + 1)
    }
  }
  const out: TrendPoint[] = []
  for (let i = 0; i < rangeDays.value; i++) {
    const key = iso(addDays(fromIso(range.value[0]), i))
    out.push({ label: key.slice(5).replace('-', '/'), tip: key, trips: starts.get(key) ?? 0, days: cover.get(key) ?? 0 })
  }
  return out
})
/** 趋势图各数据点的天数之和，应与「出差天数」一致 */
const trendDays = computed(() => trend.value.reduce((sum, p) => sum + p.days, 0))

// ---------- 数据 ----------
const loading = ref(false)
const stats = ref<TripStats | null>(null)
const trips = ref<Trip[]>([])
/** 进行中的，以及 30 天内出发的出差 */
const upcoming = ref<Trip[]>([])
const keyword = ref('')

const shown = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  if (!kw) return trips.value
  return trips.value.filter((t) =>
    [t.destination, t.purpose, t.remark ?? ''].some((s) => s.toLowerCase().includes(kw)),
  )
})

/** 每次加载的序号；日期范围快速切换时，只采用最后一次请求的结果 */
let loadSeq = 0

async function load() {
  const seq = ++loadSeq
  loading.value = true
  try {
    const [s, list, up] = await Promise.all([
      tripStatsApi(range.value[0], range.value[1]),
      tripsApi(range.value[0], range.value[1]),
      tripsApi(today, iso(addDays(new Date(), 30))),
    ])
    if (seq !== loadSeq) return
    stats.value = s
    trips.value = list
    upcoming.value = up.filter((t) => t.endDate >= today)
  } catch {
    /* 请求层已提示错误 */
  } finally {
    if (seq === loadSeq) loading.value = false
  }
}

/** 选择趋势图的汇总方式 */
function pickGranularity(value: string | number | boolean | undefined) {
  const g = String(value) as Granularity
  granularity.value = granularityAvailable.value[g] ? g : 'auto'
}

// 日期范围变化后重新统计；趋势图回到按统计期长短自动选择
watch(range, () => {
  granularity.value = 'auto'
  load()
})

// ---------- 统计卡片 ----------
/** 与上一个等长时间段相比的变化文字 */
function compare(cur: number, prev: number, unit: string) {
  if (cur === prev) return '与上一时段持平'
  const diff = cur - prev
  return `较上一时段${diff > 0 ? '多' : '少'} ${Math.abs(diff)} ${unit}`
}
const workdayRate = computed(() => (stats.value?.days ? Math.round((stats.value.workdays * 100) / stats.value.days) : 0))
/** 统计期里有多大比例的日子在出差 */
const travelRate = computed(() => (stats.value?.days ? Math.round((stats.value.days * 100) / rangeDays.value) : 0))

function statusOf(t: Trip): { text: string; type: 'success' | 'warning' | 'info' } {
  if (t.endDate < today) return { text: '已结束', type: 'info' }
  if (t.startDate > today) return { text: '即将出发', type: 'warning' }
  return { text: '进行中', type: 'success' }
}

/** 进行中的第几天 / 距出发还有几天 */
function countdown(t: Trip) {
  if (t.startDate > today) return `${countDays(today, t.startDate) - 1} 天后出发`
  return `第 ${countDays(t.startDate, today)} 天`
}

// ---------- 图表 ----------
const auth = useAuthStore()
const monthEl = ref<HTMLElement | null>(null)
const calEl = ref<HTMLElement | null>(null)
let monthChart: echarts.ECharts | null = null
let calChart: echarts.ECharts | null = null

const cssVar = (name: string) => getComputedStyle(document.documentElement).getPropertyValue(name).trim()

function renderCharts() {
  if (!stats.value) return
  const text = cssVar('--sp-text-2')
  const axis = cssVar('--sp-text-3')
  const line = cssVar('--sp-border')
  const accent = cssVar('--sp-accent')
  // 趋势图：柱为出差天数，线为出差次数
  monthChart?.dispose()
  if (monthEl.value) {
    monthChart = echarts.init(monthEl.value)
    const points = trend.value
    const daily = activeGranularity.value === 'day'
    monthChart.setOption({
      grid: { left: 44, right: 44, top: 30, bottom: 28 },
      tooltip: {
        trigger: 'axis',
        formatter: (ps: { data: TrendPoint; seriesName: string; value: number }[]) =>
          `${ps[0].data.tip}<br/>` + ps.map((p) => `${p.seriesName}：${p.value}`).join('<br/>'),
      },
      xAxis: {
        type: 'category',
        data: points.map((p) => p.label),
        axisLine: { lineStyle: { color: line } },
        // 点位较多时自动隐藏重叠的刻度文字，鼠标悬停仍能看全
        axisLabel: { color: axis, hideOverlap: true },
      },
      yAxis: [
        { type: 'value', minInterval: 1, splitLine: { lineStyle: { color: line } }, axisLabel: { color: axis } },
        { type: 'value', minInterval: 1, show: false },
      ],
      series: [
        {
          name: daily ? '在途天数' : '出差天数',
          type: 'bar',
          data: points.map((p) => ({ value: p.days, tip: p.tip })),
          barMaxWidth: activeGranularity.value === 'year' ? 48 : 26,
          itemStyle: { color: accent, borderRadius: [4, 4, 0, 0] },
        },
        {
          name: '出差次数',
          type: 'line',
          yAxisIndex: 1,
          data: points.map((p) => ({ value: p.trips, tip: p.tip })),
          smooth: true,
        },
      ],
    })
  }

  // 出差日历：每天在途标记一个色块；跨年时显示最近两个年份
  calChart?.dispose()
  if (calEl.value) {
    calChart = echarts.init(calEl.value)
    const byDate = new Map<string, Set<string>>()
    for (const t of trips.value) {
      const a = t.startDate < range.value[0] ? range.value[0] : t.startDate
      const b = t.endDate > range.value[1] ? range.value[1] : t.endDate
      for (let d = fromIso(a); iso(d) <= b; d = addDays(d, 1)) {
        const key = iso(d)
        if (!byDate.has(key)) byDate.set(key, new Set())
        byDate.get(key)!.add(t.destination)
      }
    }
    calChart.setOption({
      tooltip: {
        formatter: (p: { data: { value: string[]; dest: string[] } }) =>
          `${p.data.value[0]}<br/>在途：${p.data.dest.join('、')}`,
      },
      calendar: calendarYears.value.map((_, i) => ({
        left: 44,
        right: 24,
        top: 12 + i * 168,
        cellSize: ['auto', 14],
        yearLabel: { show: false },
        monthLabel: { color: text },
        dayLabel: { firstDay: 1, color: axis },
        itemStyle: { color: cssVar('--sp-fill'), borderColor: cssVar('--sp-panel'), borderWidth: 2 },
        splitLine: { show: false },
        range: String(calendarYears.value[i]),
      })),
      series: calendarYears.value.map((_, i) => ({
        type: 'heatmap',
        coordinateSystem: 'calendar',
        calendarIndex: i,
        data: Array.from(byDate.entries()).map(([date, dest]) => ({
          value: [date, 1],
          dest: Array.from(dest),
          itemStyle: { color: accent, borderRadius: 3 },
        })),
      })),
    })
  }
}

/** 时间段涉及的年份；跨两个以上年份时只显示最后两年 */
const calendarYears = computed<number[]>(() => {
  const a = Number(range.value[0].slice(0, 4))
  const b = Number(range.value[1].slice(0, 4))
  return b - a >= 1 ? [b - 1, b] : [a]
})
const calendarHeight = computed(() => 30 + calendarYears.value.length * 168)

function resize() {
  monthChart?.resize()
  calChart?.resize()
}

// 主题切换后重新取色绘制
watch(
  () => auth.theme,
  () => nextTick(renderCharts),
)

watch(
  [stats, trips, calendarYears, activeGranularity],
  () => nextTick(renderCharts),
)

onMounted(() => {
  load()
  window.addEventListener('resize', resize)
})
onUnmounted(() => {
  window.removeEventListener('resize', resize)
  monthChart?.dispose()
  calChart?.dispose()
})

// ---------- 记录 / 修改 ----------
const emptyForm = (): TripForm => ({ startDate: '', endDate: '', destination: '', purpose: '', type: 'project', remark: '' })
const dialog = ref(false)
const saving = ref(false)
const editingId = ref<number | null>(null)
const form = ref<TripForm>(emptyForm())
const formRef = ref<FormInstance>()
const dates = computed({
  get: () => (form.value.startDate && form.value.endDate ? [form.value.startDate, form.value.endDate] : []),
  set: (v: unknown) => {
    const pair = Array.isArray(v) ? v.map(String) : []
    form.value.startDate = pair[0] ?? ''
    form.value.endDate = pair[1] ?? ''
  },
})
const rules: FormRules = {
  dates: [
    {
      validator: (_r, _v, cb) => {
        if (!form.value.startDate || !form.value.endDate) return cb(new Error('请选择出发和返回日期'))
        if (form.value.endDate < form.value.startDate) return cb(new Error('返回日期不能早于出发日期'))
        cb()
      },
      trigger: 'change',
    },
  ],
  destination: [{ required: true, message: '请填写出差地点', trigger: 'blur' }],
  purpose: [{ required: true, message: '请填写出差事项', trigger: 'blur' }],
}

/** 表单里选中的日期范围：共几天、其中几个工作日 */
const formSummary = computed(() => {
  const { startDate, endDate } = form.value
  if (!startDate || !endDate || endDate < startDate) return ''
  const n = countDays(startDate, endDate)
  let workdays = 0
  for (let d = fromIso(startDate), i = 0; i < n; i++, d = addDays(d, 1)) {
    const w = d.getDay()
    if (w !== 0 && w !== 6) workdays++
  }
  return `共 ${n} 天，其中工作日 ${workdays} 天、周末 ${n - workdays} 天`
})

function openAdd() {
  editingId.value = null
  form.value = emptyForm()
  dialog.value = true
}

function openEdit(t: Trip) {
  editingId.value = t.id
  form.value = {
    startDate: t.startDate,
    endDate: t.endDate,
    destination: t.destination,
    purpose: t.purpose,
    type: t.type,
    remark: t.remark ?? '',
  }
  dialog.value = true
}

/** 地点输入建议：用过的地方 */
function suggestDestinations(query: string, cb: (items: { value: string }[]) => void) {
  const kw = query.trim().toLowerCase()
  const all = [...new Set([...trips.value, ...upcoming.value].map((t) => t.destination))]
  cb(all.filter((d) => d.toLowerCase().includes(kw)).map((d) => ({ value: d })))
}

async function save() {
  if (!(await formRef.value?.validate().catch(() => false))) return
  saving.value = true
  try {
    const body: TripForm = { ...form.value, destination: form.value.destination.trim(), purpose: form.value.purpose.trim() }
    const res = editingId.value ? await updateTripApi(editingId.value, body) : await addTripApi(body)
    dialog.value = false
    if (res.conflicts.length) {
      const text = res.conflicts
        .slice(0, 3)
        .map((c) => `${c.startDate} 至 ${c.endDate} ${c.destination}`)
        .join('；')
      ElMessage.warning(`已保存，但与 ${res.conflicts.length} 条出差日期重叠：${text}`)
    } else {
      ElMessage.success(editingId.value ? '已修改' : '已记录这次出差')
    }
    load()
  } catch {
    /* 请求层已提示错误 */
  } finally {
    saving.value = false
  }
}

async function remove(t: Trip) {
  try {
    await ElMessageBox.confirm(`删除 ${t.startDate} 至 ${t.endDate}（${t.destination}）这条出差记录？`, '删除出差记录', {
      type: 'warning',
    })
  } catch {
    return
  }
  await deleteTripApi(t.id)
  ElMessage.success('已删除')
  load()
}

async function exportCsv() {
  try {
    const { blob, name } = await exportTripsApi(range.value[0], range.value[1])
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
</script>

<template>
  <div v-loading="loading" class="travel">
    <div class="sp-toolbar">
      <h2>出差助手</h2>
      <el-radio-group :model-value="preset" size="small" @change="pickPreset">
        <el-radio-button v-for="p in PRESETS" :key="p.value" :value="p.value">{{ p.label }}</el-radio-button>
      </el-radio-group>
      <el-date-picker
        :model-value="range"
        type="daterange"
        value-format="YYYY-MM-DD"
        range-separator="至"
        start-placeholder="开始日期"
        end-placeholder="结束日期"
        :clearable="false"
        unlink-panels
        style="width: 270px"
        @update:model-value="pickRange"
      />
      <span class="spacer" />
      <el-button :icon="Download" :disabled="!trips.length" @click="exportCsv">导出记录</el-button>
      <el-button type="primary" :icon="Plus" @click="openAdd">记一次出差</el-button>
    </div>

    <div class="sp-stats">
      <div class="sp-stat sp-card">
        <div class="label">出差次数</div>
        <div class="value">{{ stats?.tripCount ?? 0 }}<small>次</small></div>
        <div class="sub">{{ stats ? compare(stats.tripCount, stats.prev.tripCount, '次') : '' }}</div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">出差天数</div>
        <div class="value">{{ stats?.days ?? 0 }}<small>天</small></div>
        <div class="sub">{{ stats ? compare(stats.days, stats.prev.days, '天') : '' }}</div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">工作日占比</div>
        <div class="value">{{ workdayRate }}<small>%</small></div>
        <div class="sub">
          工作日 {{ stats?.workdays ?? 0 }} 天 · 周末 {{ stats?.weekendDays ?? 0 }} 天
        </div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">平均每次</div>
        <div class="value">{{ stats?.avgDays ?? 0 }}<small>天</small></div>
        <div class="sub">
          <template v-if="stats?.longest">
            最长一次 {{ stats.longest.days }} 天（{{ stats.longest.destination }}）
          </template>
          <template v-else>统计按自然日计算</template>
        </div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">去过的地点</div>
        <div class="value">{{ stats?.destinations ?? 0 }}<small>个</small></div>
        <div class="sub">{{ stats?.topDestinations[0] ? `最常去：${stats.topDestinations[0].destination}` : '' }}</div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">在途占比</div>
        <div class="value">{{ travelRate }}<small>%</small></div>
        <div class="sub">统计期共 {{ rangeDays }} 天，其中出差 {{ stats?.days ?? 0 }} 天</div>
      </div>
    </div>

    <div v-if="upcoming.length" class="sp-card upcoming">
      <div class="upcoming-item" v-for="t in upcoming.slice(0, 6)" :key="t.id">
        <el-tag :type="statusOf(t).type" size="small" effect="plain">{{ statusOf(t).text }}</el-tag>
        <span class="upcoming-dest"><el-icon><Location /></el-icon>{{ t.destination }}</span>
        <span class="upcoming-range sp-mono">{{ t.startDate }} 至 {{ t.endDate }}</span>
        <span class="upcoming-count">{{ countdown(t) }}</span>
      </div>
    </div>

    <div class="charts">
      <div class="sp-card chart">
        <div class="trend-head">
          <div class="chart-title">
            {{ GRANULARITY_NAME[activeGranularity] }}
            <span class="chart-sub">
              {{ rangeLabel }}，共 {{ trendDays }} 天；{{
                activeGranularity === 'day' ? '柱为当天在途的天数，线为当天出发的次数' : '柱为出差天数，线为出差次数'
              }}
            </span>
          </div>
          <el-radio-group :model-value="activeGranularity" size="small" @change="pickGranularity">
            <el-radio-button
              v-for="g in GRANULARITIES"
              :key="g.value"
              :value="g.value"
              :disabled="!granularityAvailable[g.value]"
            >
              {{ g.label }}
            </el-radio-button>
          </el-radio-group>
        </div>
        <div ref="monthEl" class="month-canvas"></div>
      </div>
      <div class="sp-card chart">
        <div class="chart-title">常去地点</div>
        <el-empty v-if="!stats?.topDestinations.length" :image-size="60" description="这段时间没有出差记录" />
        <div v-for="(d, i) in stats?.topDestinations ?? []" :key="d.destination" class="rank-row">
          <span class="rank-no" :class="{ top: i < 3 }">{{ i + 1 }}</span>
          <span class="rank-name" :title="d.destination">{{ d.destination }}</span>
          <span class="rank-bar">
            <i :style="{ width: `${(d.trips / (stats!.topDestinations[0].trips || 1)) * 100}%` }"></i>
          </span>
          <span class="rank-value">{{ d.trips }} 次 · {{ d.days }} 天</span>
        </div>
      </div>
    </div>

    <div class="sp-card chart">
      <div class="chart-title">
        出差日历
        <span class="chart-sub">
          标记的是在途的日期{{ calendarYears.length > 1 ? '（跨年时显示最近两个年份）' : '' }}
        </span>
      </div>
      <div ref="calEl" class="cal-canvas" :style="{ height: `${calendarHeight}px` }"></div>
    </div>

    <div class="sp-card list">
      <div class="list-head">
        <div class="chart-title">
          出差明细<span class="chart-sub">{{ rangeLabel }}，共 {{ trips.length }} 条</span>
        </div>
        <el-input
          v-model="keyword"
          :prefix-icon="Search"
          clearable
          placeholder="搜索地点、事项或备注"
          style="width: 240px"
        />
      </div>
      <el-table :data="shown" style="width: 100%">
        <el-table-column label="出发" width="120" class-name="sp-mono">
          <template #default="{ row }">{{ row.startDate }}</template>
        </el-table-column>
        <el-table-column label="返回" width="120" class-name="sp-mono">
          <template #default="{ row }">{{ row.endDate }}</template>
        </el-table-column>
        <el-table-column label="时长" width="150">
          <template #default="{ row }">
            {{ countDays(row.startDate, row.endDate) }} 天
            <span class="muted">{{ row.startDate < range[0] || row.endDate > range[1] ? '（部分日期在统计期外）' : '' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="destination" label="地点" min-width="130" show-overflow-tooltip />
        <el-table-column prop="purpose" label="事项" min-width="220" show-overflow-tooltip />
        <el-table-column label="类型" width="110">
          <template #default="{ row }">{{ TYPES[row.type] ?? row.type }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="statusOf(row).type" size="small" effect="plain">{{ statusOf(row).text }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-empty v-if="!trips.length" :image-size="80" class="list-empty">
        <template #description>
          <span>{{ inThisYear && range[0] === yearStart() ? '今年还没有出差记录' : '这段时间没有出差记录' }}</span>
        </template>
        <el-button type="primary" :icon="Plus" @click="openAdd">记一次出差</el-button>
      </el-empty>
    </div>

    <el-dialog v-model="dialog" :title="editingId ? '修改出差记录' : '记一次出差'" width="560px" destroy-on-close>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="88px">
        <el-form-item label="出差日期" prop="dates">
          <el-date-picker
            v-model="dates"
            type="daterange"
            value-format="YYYY-MM-DD"
            range-separator="至"
            start-placeholder="出发日期"
            end-placeholder="返回日期"
            unlink-panels
            style="width: 100%"
          />
          <div v-if="formSummary" class="form-summary">
            <el-icon><Timer /></el-icon>{{ formSummary }}
          </div>
        </el-form-item>
        <el-form-item label="出差地点" prop="destination">
          <el-autocomplete
            v-model="form.destination"
            :fetch-suggestions="suggestDestinations"
            :trigger-on-focus="false"
            maxlength="100"
            placeholder="城市或具体地点，如：上海"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="出差事项" prop="purpose">
          <el-input v-model="form.purpose" maxlength="500" show-word-limit placeholder="这次出差要做什么" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="form.type" style="width: 100%">
            <el-option v-for="(label, key) in TYPES" :key="key" :label="label" :value="key" />
          </el-select>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="3" maxlength="2000" show-word-limit placeholder="同行人、行程安排等（选填）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.travel {
  max-width: 1400px;
}
.travel h2 {
  margin: 0;
  font-size: 18px;
}
.charts {
  display: grid;
  grid-template-columns: 2fr 1fr;
  gap: 16px;
  margin-bottom: 16px;
}
.chart {
  padding: 14px 16px;
  margin-bottom: 0;
}
.charts + .chart,
.upcoming + .charts {
  margin-top: 0;
}
.upcoming {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 28px;
  padding: 12px 16px;
  margin-bottom: 16px;
}
.upcoming-item {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}
.upcoming-dest {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-weight: 600;
}
.upcoming-range,
.upcoming-count {
  color: var(--sp-text-2);
}
.month-canvas {
  height: 260px;
}
.cal-canvas {
  width: 100%;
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
.trend-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 6px 12px;
  margin-bottom: 4px;
}
.trend-head .chart-title {
  margin-bottom: 0;
}
.rank-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 7px 0;
}
.rank-no {
  width: 22px;
  text-align: center;
  color: var(--sp-text-2);
  font-weight: 700;
}
.rank-no.top {
  color: #f5b942;
}
.rank-name {
  width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rank-bar {
  flex: 1;
  height: 8px;
  border-radius: 4px;
  background: var(--sp-fill);
  overflow: hidden;
}
.rank-bar i {
  display: block;
  height: 100%;
  background: var(--sp-accent);
  border-radius: 4px;
}
.rank-value {
  width: 92px;
  text-align: right;
  color: var(--sp-text-2);
  font-size: 12px;
}
.list {
  padding: 14px 16px;
}
.list-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.list-empty {
  padding: 30px 0 10px;
}
.muted {
  color: var(--sp-text-3);
  font-size: 12px;
}
.form-summary {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  width: 100%;
  font-size: 12px;
  color: var(--sp-text-2);
}
@media (max-width: 960px) {
  .charts {
    grid-template-columns: 1fr;
  }
}
</style>
