<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ArrowLeft,
  ArrowRight,
  Check,
  Close,
  CopyDocument,
  Delete,
  Download,
  EditPen,
  Promotion,
  Refresh,
  Search,
  Tickets,
  UploadFilled,
} from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import { providersApi } from '@/api/model'
import {
  addWorkLogApi,
  deleteReportApi,
  deleteReportTemplateApi,
  deleteWorkLogApi,
  exportReportApi,
  generateReportApi,
  importTodosApi,
  reportTemplateApi,
  reportsApi,
  searchWorkLogsApi,
  updateReportApi,
  updateWorkLogApi,
  uploadReportTemplateApi,
  workLogsApi,
} from '@/api/report'
import type { ModelProvider, ReportItem, ReportTemplateInfo, WorkLog } from '@/types'

defineOptions({ name: 'ReportView' })

/**
 * 周报助手
 * 左侧：按日期记录工作内容（周一为每周第一天，一周内可切换日期查看与补记）
 * 右侧：选定时间段与模型生成周报，可套用 Word 模板，生成后可编辑并导出
 */
marked.setOptions({ breaks: true, gfm: true })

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
const mondayOf = (d: Date) => addDays(d, -((d.getDay() + 6) % 7))
const WEEK = ['一', '二', '三', '四', '五', '六', '日']
const WEEKDAYS = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']
const cnDate = (d: Date, withYear = false) =>
  `${withYear ? `${d.getFullYear()}年` : ''}${d.getMonth() + 1}月${d.getDate()}日`
const cnRange = (start: string, end: string) => {
  const s = fromIso(start)
  const e = fromIso(end)
  return s.getFullYear() === e.getFullYear()
    ? `${cnDate(s, true)} — ${s.getMonth() === e.getMonth() ? e.getDate() + '日' : cnDate(e)}`
    : `${cnDate(s, true)} — ${cnDate(e, true)}`
}

// ---------- 工作记录 ----------
const today = iso(new Date())
const weekStart = ref(mondayOf(new Date()))
const selectedDate = ref(today)
const logs = ref<WorkLog[]>([])
const draft = ref('')
const saving = ref(false)
const editingId = ref<number | null>(null)
const editingText = ref('')

const weekDays = computed(() => [0, 1, 2, 3, 4, 5, 6].map((i) => addDays(weekStart.value, i)))
const weekTitle = computed(() => `${cnDate(weekDays.value[0])} — ${cnDate(weekDays.value[6], true)}`)
const logsByDate = computed(() => {
  const map: Record<string, WorkLog[]> = {}
  for (const l of logs.value) (map[l.workDate] ??= []).push(l)
  return map
})
const dayLogs = computed(() => logsByDate.value[selectedDate.value] ?? [])

// 关键词检索：输入时在全部工作记录中查找，结果取代当日列表
const search = ref('')
const results = ref<WorkLog[]>([])
let searchTimer: ReturnType<typeof setTimeout> | null = null
async function runSearch() {
  const kw = search.value.trim()
  if (!kw) {
    results.value = []
    return
  }
  try {
    results.value = await searchWorkLogsApi(kw)
  } catch {
    /* 请求层已提示错误 */
  }
}
watch(search, () => {
  if (searchTimer) clearTimeout(searchTimer)
  searchTimer = setTimeout(runSearch, 300)
})

/** 当前展示的记录：搜索时为检索结果，否则为选中日期的记录 */
const shown = computed(() => (search.value.trim() ? results.value : dayLogs.value))
const selectedLabel = computed(() => {
  const d = fromIso(selectedDate.value)
  return `${cnDate(d)} ${WEEKDAYS[d.getDay()]}`
})
const listTitle = computed(() =>
  search.value.trim() ? `找到 ${results.value.length} 条相关记录` : selectedLabel.value,
)
const listCount = computed(() => (search.value.trim() ? '' : `${shown.value.length} 条`))
const isThisWeek = computed(() => iso(weekStart.value) === iso(mondayOf(new Date())))

async function loadWeekLogs() {
  try {
    logs.value = await workLogsApi(iso(weekStart.value), iso(weekDays.value[6]))
  } catch {
    /* 请求层已提示错误 */
  }
}

function shiftWeek(n: number) {
  weekStart.value = addDays(weekStart.value, n * 7)
}

function pickDate(day: Date) {
  selectedDate.value = iso(day)
}

async function saveDraft() {
  const content = draft.value.trim()
  if (!content || saving.value) return
  saving.value = true
  try {
    const item = await addWorkLogApi(selectedDate.value, content)
    logs.value = [...logs.value.filter((l) => l.id !== item.id), item].sort(
      (a, b) => a.workDate.localeCompare(b.workDate) || a.id - b.id,
    )
    draft.value = ''
    loadRangeCount()
    runSearch()
  } catch {
    /* 请求层已提示错误 */
  } finally {
    saving.value = false
  }
}

function startEdit(l: WorkLog) {
  editingId.value = l.id
  editingText.value = l.content
}

async function finishEdit() {
  const id = editingId.value
  const content = editingText.value.trim()
  editingId.value = null
  if (!id || !content) return
  const old = logs.value.find((l) => l.id === id)
  if (old && old.content === content) return
  try {
    const item = await updateWorkLogApi(id, content)
    logs.value = logs.value.map((l) => (l.id === id ? item : l))
    results.value = results.value.map((l) => (l.id === id ? item : l))
    loadRangeCount()
  } catch {
    /* 请求层已提示错误 */
  }
}

async function removeLog(l: WorkLog) {
  try {
    await ElMessageBox.confirm('删除这条工作记录？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteWorkLogApi(l.id)
    logs.value = logs.value.filter((x) => x.id !== l.id)
    results.value = results.value.filter((x) => x.id !== l.id)
    loadRangeCount()
  } catch {
    /* 请求层已提示错误 */
  }
}

watch(weekStart, loadWeekLogs)

// ---------- 模型与模板 ----------
const providers = ref<ModelProvider[]>([])
const providerCode = ref('')
const template = ref<ReportTemplateInfo | null>(null)
const templateDialog = ref(false)
const outlineOpen = ref(false)
const uploading = ref(false)

const money = (n: number | null | undefined) => (n ? String(parseFloat(n.toFixed(4))) : '0')

async function loadProviders() {
  providers.value = (await providersApi().catch(() => [])).filter((p) => p.enabled === 1)
  if (!providers.value.some((p) => p.code === providerCode.value)) {
    providerCode.value = (providers.value.find((p) => p.isDefault === 1) ?? providers.value[0])?.code ?? ''
  }
}

async function loadTemplate() {
  template.value = await reportTemplateApi().catch(() => null)
}

async function onUpload(file: File): Promise<boolean> {
  if (!file.name.toLowerCase().endsWith('.docx')) {
    ElMessage.warning('请上传 Word 文档（.docx）')
    return false
  }
  uploading.value = true
  try {
    template.value = await uploadReportTemplateApi(file)
    ElMessage.success('模板已更新，生成周报时会参照它的结构')
    outlineOpen.value = false
    templateDialog.value = false
  } catch {
    /* 请求层已提示错误 */
  } finally {
    uploading.value = false
  }
  // 文件由这里直接上传，不让上传组件再发起请求
  return false
}

async function removeTemplate() {
  try {
    await ElMessageBox.confirm('移除模板后，将按默认结构生成周报', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteReportTemplateApi()
    template.value = null
  } catch {
    /* 请求层已提示错误 */
  }
}

// ---------- 生成周报 ----------
const tab = ref<'generate' | 'history'>('generate')
const range = ref<[string, string]>([iso(weekStart.value), today])
const requirements = ref('')
const rangeCount = ref(0)
const generating = ref(false)

async function loadRangeCount() {
  if (!range.value?.[0] || !range.value[1]) {
    rangeCount.value = 0
    return
  }
  try {
    rangeCount.value = (await workLogsApi(range.value[0], range.value[1])).length
  } catch {
    rangeCount.value = 0
  }
}

const shortcuts = [
  { text: '本周', value: () => [weekStart.value, new Date()] },
  {
    text: '上周',
    value: () => [addDays(weekStart.value, -7), addDays(weekStart.value, -1)],
  },
  { text: '近 14 天', value: () => [addDays(new Date(), -13), new Date()] },
]

const importingTodos = ref(false)

/** 把工作台里这段时间内完成的待办写成工作记录（按完成日期），已带入过的不会重复 */
async function importTodos() {
  if (!range.value?.[0] || !range.value[1] || importingTodos.value) return
  importingTodos.value = true
  try {
    const imported = await importTodosApi(range.value[0], range.value[1])
    if (imported) {
      ElMessage.success(`已带入 ${imported} 条已完成的待办`)
      await loadWeekLogs()
      loadRangeCount()
    } else {
      ElMessage.info('这段时间没有新的已完成待办可带入')
    }
  } catch {
    /* 请求层已提示错误 */
  } finally {
    importingTodos.value = false
  }
}

const canGenerate = computed(() => rangeCount.value > 0 && !!providerCode.value && !generating.value)

async function generate(extra?: { startDate: string; endDate: string; requirements?: string | null; providerCode?: string | null }) {
  const startDate = extra?.startDate ?? range.value[0]
  const endDate = extra?.endDate ?? range.value[1]
  const req = extra ? (extra.requirements ?? '') : requirements.value.trim()
  if (!startDate || !endDate) return
  const code = extra?.providerCode ?? providerCode.value
  generating.value = true
  try {
    current.value = await generateReportApi({ startDate, endDate, providerCode: code, requirements: req })
    mode.value = 'view'
    if (!extra) {
      range.value = [startDate, endDate]
      tab.value = 'generate'
    }
    loadHistory()
  } catch {
    /* 请求层已提示错误 */
  } finally {
    generating.value = false
  }
}

watch(range, loadRangeCount)

// ---------- 周报结果 ----------
const current = ref<ReportItem | null>(null)
const mode = ref<'view' | 'edit'>('view')
const editTitle = ref('')
const editContent = ref('')
const exporting = ref(false)
const history = ref<ReportItem[]>([])

async function loadHistory() {
  try {
    history.value = await reportsApi()
  } catch {
    /* 请求层已提示错误 */
  }
}

const rendered = computed(() => {
  const md = current.value?.content ?? ''
  if (!md) return ''
  return DOMPurify.sanitize(marked.parse(md, { async: false }) as string)
})
const currentMeta = computed(() => {
  const c = current.value
  if (!c) return ''
  const parts = [cnRange(c.startDate, c.endDate), `使用 ${c.logCount} 条记录`]
  if (c.providerName) parts.push(c.providerName)
  if (c.templateName) parts.push(`模板：${c.templateName}`)
  return parts.join(' · ')
})

function startEditReport() {
  if (!current.value) return
  editTitle.value = current.value.title
  editContent.value = current.value.content
  mode.value = 'edit'
}

async function saveReport() {
  if (!current.value || !editContent.value.trim() || !editTitle.value.trim()) {
    ElMessage.warning('标题和内容不能为空')
    return
  }
  try {
    current.value = await updateReportApi(current.value.id, { title: editTitle.value.trim(), content: editContent.value })
    mode.value = 'view'
    loadHistory()
    ElMessage.success('已保存')
  } catch {
    /* 请求层已提示错误 */
  }
}

async function copyReport() {
  if (!current.value) return
  await navigator.clipboard.writeText(current.value.content)
  ElMessage.success('已复制，可直接粘贴到邮件或文档')
}

async function exportReport() {
  if (!current.value) return
  exporting.value = true
  try {
    const { blob, name } = await exportReportApi(current.value.id)
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = name
    a.click()
    URL.revokeObjectURL(url)
  } catch {
    ElMessage.error('导出失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}

async function removeReport() {
  if (!current.value) return
  try {
    await ElMessageBox.confirm('删除这份周报？', '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await deleteReportApi(current.value.id)
    current.value = null
    loadHistory()
  } catch {
    /* 请求层已提示错误 */
  }
}

function regenerate() {
  const c = current.value
  if (!c) return
  generate({ startDate: c.startDate, endDate: c.endDate, requirements: c.requirements })
}

function openReport(r: ReportItem) {
  current.value = r
  mode.value = 'view'
}

onMounted(async () => {
  loadWeekLogs()
  loadHistory()
  await Promise.all([loadProviders(), loadTemplate()])
  loadRangeCount()
})
</script>

<template>
  <div class="report">
    <!-- 左：工作记录 -->
    <aside class="side sp-card">
      <div class="side-head">
        <span class="side-title"><el-icon><Tickets /></el-icon> 工作记录</span>
        <el-date-picker
          v-model="selectedDate"
          type="date"
          value-format="YYYY-MM-DD"
          :clearable="false"
          size="small"
          class="date-pick"
          @change="(v: string) => (weekStart = mondayOf(fromIso(v)))"
        />
      </div>

      <div class="week-nav">
        <el-button text size="small" :icon="ArrowLeft" @click="shiftWeek(-1)" />
        <span class="week-title">{{ weekTitle }}</span>
        <el-button text size="small" :icon="ArrowRight" @click="shiftWeek(1)" />
      </div>
      <div class="days">
        <button
          v-for="d in weekDays"
          :key="iso(d)"
          type="button"
          class="day"
          :class="{ active: iso(d) === selectedDate, today: iso(d) === today, marked: logsByDate[iso(d)]?.length }"
          @click="pickDate(d)"
        >
          <span class="dow">周{{ WEEK[(d.getDay() + 6) % 7] }}</span>
          <span class="dnum">{{ d.getDate() }}</span>
          <span class="dots">{{ logsByDate[iso(d)]?.length || '' }}</span>
        </button>
      </div>
      <el-button v-if="!isThisWeek" link type="primary" size="small" class="back-today" @click="weekStart = mondayOf(new Date()); selectedDate = today">
        回到本周
      </el-button>

      <el-input v-model="search" size="small" clearable placeholder="搜索全部工作记录" :prefix-icon="Search" class="log-search" />

      <div class="selected">
        <span class="sel-date">{{ listTitle }}</span>
        <span class="sel-count">{{ listCount }}</span>
      </div>

      <div class="composer">
        <textarea
          v-model="draft"
          maxlength="2000"
          rows="3"
          :placeholder="`记下 ${selectedLabel} 做的事：任务、进展、数据、问题…（Ctrl + Enter 记录）`"
          @keydown.ctrl.enter.prevent="saveDraft"
          @keydown.meta.enter.prevent="saveDraft"
        />
        <div class="composer-bar">
          <span class="hint sp-mono">{{ draft.length }} / 2000</span>
          <el-button type="primary" size="small" :icon="Promotion" :loading="saving" :disabled="!draft.trim()" @click="saveDraft">
            记录
          </el-button>
        </div>
      </div>

      <div class="log-list">
        <div v-for="l in shown" :key="l.id" class="log">
          <template v-if="editingId === l.id">
            <textarea v-model="editingText" rows="3" maxlength="2000" @keydown.ctrl.enter.prevent="finishEdit" />
            <div class="log-acts">
              <el-button size="small" :icon="Check" @click="finishEdit">保存</el-button>
              <el-button size="small" :icon="Close" @click="editingId = null">取消</el-button>
            </div>
          </template>
          <template v-else>
            <div class="log-head">
              <span v-if="search" class="log-time">{{ l.workDate.slice(5) }}</span>
              <span class="log-time sp-mono">{{ (l.createTime || '').slice(11, 16) }}</span>
              <el-tag v-if="l.sourceId" size="small" type="info" effect="plain">来自待办</el-tag>
              <span class="spacer" />
              <el-button text size="small" :icon="EditPen" @click="startEdit(l)" />
              <el-button text size="small" :icon="Delete" @click="removeLog(l)" />
            </div>
            <div class="log-text">{{ l.content }}</div>
          </template>
        </div>
        <div v-if="shown.length === 0" class="log-empty">
          {{ search.trim() ? '没有找到相关记录' : '这一天还没有记录，写在上面即可' }}
        </div>
      </div>
    </aside>

    <!-- 右：生成与历史 -->
    <section class="main sp-card">
      <div class="main-head">
        <el-radio-group v-model="tab" size="default">
          <el-radio-button value="generate">生成周报</el-radio-button>
          <el-radio-button value="history">历史周报{{ history.length ? `（${history.length}）` : '' }}</el-radio-button>
        </el-radio-group>
        <span class="spacer" />
        <span class="model-label">模型</span>
        <el-select v-model="providerCode" placeholder="选择模型" style="width: 230px">
          <el-option v-for="p in providers" :key="p.code" :label="`${p.name} · ${p.modelName}`" :value="p.code">
            <span>{{ p.name }} · {{ p.modelName }}</span>
            <span v-if="p.dailyLimit" class="opt-quota sp-mono">¥{{ money(p.todayCost) }} / {{ money(p.dailyLimit) }}</span>
          </el-option>
        </el-select>
      </div>

      <!-- 生成 -->
      <div v-show="tab === 'generate'" class="gen">
        <div class="gen-form">
          <div class="field">
            <label>时间段</label>
            <el-date-picker
              v-model="range"
              type="daterange"
              value-format="YYYY-MM-DD"
              range-separator="至"
              start-placeholder="开始日期"
              end-placeholder="结束日期"
              :shortcuts="shortcuts"
              :clearable="false"
              unlink-panels
              style="width: 100%"
            />
            <div class="field-hint" :class="{ warn: rangeCount === 0 }">
              <template v-if="rangeCount">
                这段时间有 <b>{{ rangeCount }}</b> 条工作记录
              </template>
              <template v-else>这段时间没有工作记录，请先在左侧记录</template>
              <el-button
                class="import-todos"
                link
                type="primary"
                size="small"
                :icon="Download"
                :loading="importingTodos"
                @click="importTodos"
              >
                从待办带入
              </el-button>
            </div>
          </div>

          <div class="field">
            <label>补充要求 <span class="opt">选填</span></label>
            <el-input
              v-model="requirements"
              type="textarea"
              :rows="4"
              maxlength="500"
              show-word-limit
              placeholder="例如：面向部门领导，突出项目进度；控制在 500 字以内；不要写“下一步计划”"
            />
          </div>

          <div class="field">
            <label>Word 模板 <span class="opt">选填</span></label>
            <div v-if="template" class="tpl">
              <div class="tpl-head">
                <el-icon><UploadFilled /></el-icon>
                <span class="tpl-name" :title="template.fileName">{{ template.fileName }}</span>
                <span class="spacer" />
                <el-button link size="small" @click="outlineOpen = !outlineOpen">{{ outlineOpen ? '收起大纲' : '查看大纲' }}</el-button>
                <el-button link size="small" type="primary" @click="templateDialog = true">更换</el-button>
                <el-button link size="small" type="danger" @click="removeTemplate">移除</el-button>
              </div>
              <div class="tpl-hint">生成时参照模板的栏目结构，导出时沿用模板的字体、标题样式与页眉页脚</div>
              <ol v-if="outlineOpen" class="tpl-outline">
                <li v-for="(line, i) in template.outline" :key="i">{{ line }}</li>
              </ol>
            </div>
            <div v-else class="tpl empty">
              <span>没有模板时，按「本周工作 / 问题与风险 / 下周计划」的通用结构生成</span>
              <el-button size="small" plain :icon="UploadFilled" @click="templateDialog = true">上传公司模板</el-button>
            </div>
          </div>

          <el-button
            type="primary"
            size="large"
            class="gen-btn"
            :icon="Promotion"
            :loading="generating"
            :disabled="!canGenerate"
            @click="generate()"
          >
            {{ generating ? '正在整理周报…' : '生成周报' }}
          </el-button>
          <div v-if="!providers.length" class="field-hint warn">还没有可用的模型，请先在「模型管理」中配置</div>
        </div>

        <div class="preview">
          <el-empty v-if="!current" description="左侧选择时间段后点击「生成周报」，结果会显示在这里" :image-size="90" />
          <template v-else>
            <div class="preview-meta">{{ currentMeta }}</div>
            <div class="preview-bar">
              <template v-if="mode === 'edit'">
                <el-button size="small" :icon="Check" @click="saveReport">保存</el-button>
                <el-button size="small" @click="mode = 'view'">取消</el-button>
              </template>
              <template v-else>
                <el-button size="small" :icon="EditPen" @click="startEditReport">编辑</el-button>
                <el-button size="small" :icon="CopyDocument" @click="copyReport">复制</el-button>
                <el-button size="small" :icon="Refresh" :loading="generating" @click="regenerate">重新生成</el-button>
                <el-button size="small" type="primary" :icon="Download" :loading="exporting" @click="exportReport">导出 Word</el-button>
                <el-button size="small" text :icon="Delete" @click="removeReport" />
              </template>
            </div>
            <div v-if="mode === 'edit'" class="edit">
              <el-input v-model="editTitle" maxlength="100" placeholder="周报标题" class="edit-title" />
              <el-input v-model="editContent" type="textarea" :rows="22" class="edit-body" />
              <div class="field-hint">使用 Markdown 编辑：以 # 开头是标题，以 - 开头是列表项，竖线分隔的内容会导出为表格</div>
            </div>
            <article v-else class="markdown report-body" v-html="rendered" />
          </template>
        </div>
      </div>

      <!-- 历史 -->
      <div v-show="tab === 'history'" class="hist">
        <div class="hist-list">
          <div v-if="history.length === 0" class="log-empty">还没有生成过周报</div>
          <button
            v-for="r in history"
            :key="r.id"
            type="button"
            class="hist-item"
            :class="{ active: current?.id === r.id }"
            @click="openReport(r)"
          >
            <span class="h-title">{{ r.title }}</span>
            <span class="h-meta">{{ cnRange(r.startDate, r.endDate) }} · {{ (r.createTime || '').slice(0, 10) }}</span>
            <span class="h-meta">{{ r.providerName || '模型' }}<template v-if="r.templateName"> · 套用模板</template></span>
          </button>
        </div>
        <div class="preview">
          <el-empty v-if="!current" description="选择左侧的一份周报查看" :image-size="90" />
          <template v-else>
            <div class="preview-meta">{{ currentMeta }}</div>
            <div class="preview-bar">
              <template v-if="mode === 'edit'">
                <el-button size="small" :icon="Check" @click="saveReport">保存</el-button>
                <el-button size="small" @click="mode = 'view'">取消</el-button>
              </template>
              <template v-else>
                <el-button size="small" :icon="EditPen" @click="startEditReport">编辑</el-button>
                <el-button size="small" :icon="CopyDocument" @click="copyReport">复制</el-button>
                <el-button size="small" type="primary" :icon="Download" :loading="exporting" @click="exportReport">导出 Word</el-button>
                <el-button size="small" text :icon="Delete" @click="removeReport" />
              </template>
            </div>
            <div v-if="mode === 'edit'" class="edit">
              <el-input v-model="editTitle" maxlength="100" placeholder="周报标题" class="edit-title" />
              <el-input v-model="editContent" type="textarea" :rows="22" class="edit-body" />
            </div>
            <article v-else class="markdown report-body" v-html="rendered" />
          </template>
        </div>
      </div>
    </section>

    <!-- 模板上传 -->
    <el-dialog v-model="templateDialog" title="上传周报模板" width="460px" append-to-body>
      <el-upload drag accept=".docx" :show-file-list="false" :before-upload="onUpload" :disabled="uploading">
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">把 Word 模板拖到这里，或 <em>点击选择</em></div>
        <template #tip>
          <div class="el-upload__tip">
            支持 .docx，单个文件不超过 5MB。模板中的标题会作为周报的栏目，表格类模板目前按文字内容参照。
          </div>
        </template>
      </el-upload>
    </el-dialog>
  </div>
</template>

<style scoped>
.report {
  display: grid;
  grid-template-columns: 340px 1fr;
  gap: 16px;
  height: 100%;
  min-height: 0;
}

/* 左侧 */
.side {
  display: flex;
  flex-direction: column;
  padding: 14px;
  min-height: 0;
}
.side-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 8px;
}
.side-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
}
.date-pick {
  width: 124px;
}
.week-nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}
.week-title {
  font-size: 13px;
  color: var(--sp-text-2);
}
.days {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 4px;
}
.day {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: 6px 0 5px;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--sp-text-2);
  cursor: pointer;
  font: inherit;
}
.day:hover {
  background: var(--sp-fill);
}
.day.active {
  border-color: var(--sp-accent);
  color: var(--sp-text);
  background: var(--sp-active);
}
.day.today .dnum {
  color: var(--sp-accent);
  font-weight: 700;
}
.dow {
  font-size: 11px;
}
.dnum {
  font-size: 16px;
  font-family: 'JetBrains Mono', Consolas, monospace;
}
.dots {
  min-height: 12px;
  font-size: 10px;
  color: var(--sp-accent);
}
.back-today {
  align-self: center;
}
.log-search {
  margin-bottom: 4px;
}
.selected {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 8px 0 6px;
}
.sel-date {
  font-weight: 600;
}
.sel-count {
  font-size: 12px;
  color: var(--sp-text-2);
}
.composer textarea,
.log textarea,
.edit :deep(textarea) {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid var(--sp-border);
  border-radius: 8px;
  background: var(--sp-fill);
  color: var(--sp-text);
  padding: 8px 10px;
  font: inherit;
  font-size: 13px;
  line-height: 1.6;
  resize: vertical;
  outline: none;
}
.composer textarea:focus,
.log textarea:focus {
  border-color: var(--sp-accent);
}
.composer-bar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 10px;
  margin-top: 6px;
}
.hint {
  font-size: 12px;
  color: var(--sp-text-3);
}
.log-list {
  flex: 1;
  min-height: 0;
  overflow: auto;
  margin-top: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.log {
  border: 1px solid var(--sp-border);
  border-radius: 8px;
  padding: 6px 8px 8px;
  background: var(--sp-panel-2);
}
.log-head {
  display: flex;
  align-items: center;
  gap: 2px;
}
.log-time {
  font-size: 11px;
  color: var(--sp-text-3);
}
.log-text {
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.log-acts {
  display: flex;
  gap: 6px;
  margin-top: 6px;
}
.log-empty {
  padding: 20px 0;
  text-align: center;
  font-size: 13px;
  color: var(--sp-text-3);
}
.spacer {
  flex: 1;
}

/* 右侧 */
.main {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
}
.main-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--sp-border);
}
.model-label {
  font-size: 13px;
  color: var(--sp-text-2);
}
.opt-quota {
  float: right;
  color: var(--sp-text-2);
  font-size: 12px;
}
.gen,
.hist {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: 360px 1fr;
}
.hist {
  grid-template-columns: 280px 1fr;
}
.gen-form {
  padding: 16px;
  overflow: auto;
  border-right: 1px solid var(--sp-border);
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.field > label {
  font-size: 13px;
  font-weight: 600;
}
.opt {
  font-weight: 400;
  font-size: 12px;
  color: var(--sp-text-3);
}
.field-hint {
  font-size: 12px;
  color: var(--sp-text-2);
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.field-hint.warn {
  color: var(--el-color-warning);
}
.import-todos {
  margin-left: auto;
}
.tpl {
  border: 1px solid var(--sp-border);
  border-radius: 8px;
  padding: 8px 10px;
  background: var(--sp-panel-2);
  font-size: 12px;
}
.tpl.empty {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
  color: var(--sp-text-2);
}
.tpl-head {
  display: flex;
  align-items: center;
  gap: 6px;
}
.tpl-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 600;
  font-size: 13px;
}
.tpl-hint {
  color: var(--sp-text-3);
  margin-top: 4px;
  line-height: 1.5;
}
.tpl-outline {
  margin: 8px 0 0;
  padding-left: 18px;
  max-height: 200px;
  overflow: auto;
  line-height: 1.7;
  color: var(--sp-text-2);
}
.gen-btn {
  margin-top: auto;
  width: 100%;
}
.hist-list {
  overflow: auto;
  border-right: 1px solid var(--sp-border);
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.hist-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
  text-align: left;
  border: 1px solid transparent;
  border-radius: 8px;
  background: transparent;
  color: var(--sp-text);
  padding: 8px 10px;
  cursor: pointer;
  font: inherit;
}
.hist-item:hover {
  background: var(--sp-fill);
}
.hist-item.active {
  border-color: var(--sp-accent);
  background: var(--sp-active);
}
.h-title {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.h-meta {
  font-size: 12px;
  color: var(--sp-text-2);
}
.preview {
  min-width: 0;
  min-height: 0;
  overflow: auto;
  padding: 12px 20px 20px;
  display: flex;
  flex-direction: column;
}
.preview-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.preview-meta {
  font-size: 12px;
  color: var(--sp-text-3);
  margin-bottom: 6px;
}
.edit {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-height: 0;
}
.edit-body {
  flex: 1;
}
.edit :deep(.el-textarea__inner) {
  font-family: 'JetBrains Mono', Consolas, 'Courier New', monospace;
  font-size: 13px;
  line-height: 1.7;
}
.report-body {
  flex: 1;
  line-height: 1.8;
  overflow-wrap: anywhere;
  color: var(--sp-text);
}
.report-body :deep(h1) {
  font-size: 22px;
  text-align: center;
  margin: 4px 0 16px;
}
.report-body :deep(h2) {
  font-size: 17px;
  margin: 20px 0 8px;
  padding-left: 10px;
  border-left: 3px solid var(--sp-accent);
}
.report-body :deep(h3) {
  font-size: 15px;
  margin: 14px 0 6px;
}
.report-body :deep(p) {
  margin: 0 0 8px;
}
.report-body :deep(ul),
.report-body :deep(ol) {
  padding-left: 22px;
  margin: 4px 0 8px;
}
.report-body :deep(li) {
  margin: 2px 0;
}
.report-body :deep(table) {
  border-collapse: collapse;
  margin: 10px 0;
  width: 100%;
}
.report-body :deep(th),
.report-body :deep(td) {
  border: 1px solid var(--sp-border);
  padding: 6px 10px;
  text-align: left;
}
.report-body :deep(th) {
  background: var(--sp-fill);
}
.report-body :deep(blockquote) {
  margin: 8px 0;
  padding: 4px 12px;
  border-left: 3px solid var(--sp-border);
  color: var(--sp-text-2);
}
.report-body :deep(code) {
  background: var(--sp-fill);
  padding: 1px 5px;
  border-radius: 4px;
  font-size: 0.92em;
}
.report-body :deep(hr) {
  border: 0;
  border-top: 1px solid var(--sp-border);
  margin: 14px 0;
}
</style>
