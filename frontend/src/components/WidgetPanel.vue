<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Close, Notebook, Plus, Tickets, TrendCharts } from '@element-plus/icons-vue'
import { usageStatsApi } from '@/api/model'
import { useBoardStore } from '@/stores/board'
import type { UsageStats, Widget } from '@/types'

/** 工作台小组件：待办、快捷笔记、用量概览，可增删和拖动排序 */
const board = useBoardStore()

const META: Record<string, { title: string; icon: unknown }> = {
  todo: { title: '待办', icon: Tickets },
  note: { title: '快捷笔记', icon: Notebook },
  usage: { title: '用量概览', icon: TrendCharts },
}

const stats = ref<UsageStats | null>(null)
const newTodo = ref('')
const noteState = ref<'' | 'saving' | 'saved'>('')
let noteTimer: ReturnType<typeof setTimeout> | null = null
let dragIndex: number | null = null

const addable = computed(() => Object.keys(META).filter((t) => !board.widgets.some((w) => w.type === t)))

async function loadStats() {
  stats.value = await usageStatsApi(7).catch(() => null)
}

function add(type: string) {
  board.saveWidgets([...board.widgets.map(payload), { type }]).catch(() => ElMessage.error('添加失败，请检查后端服务'))
}

function remove(index: number) {
  board
    .saveWidgets(board.widgets.filter((_, i) => i !== index).map(payload))
    .catch(() => ElMessage.error('移除失败，请检查后端服务'))
}

function payload(w: Widget) {
  return { type: w.type, config: w.config }
}

function onDrop(target: number) {
  const from = dragIndex
  dragIndex = null
  if (from === null || from === target) return
  const list = [...board.widgets]
  const [moved] = list.splice(from, 1)
  list.splice(target, 0, moved)
  board.saveWidgets(list.map(payload)).catch(() => ElMessage.error('排序保存失败，请检查后端服务'))
}

async function addTodo() {
  const content = newTodo.value.trim()
  if (!content) return
  try {
    const t = await board.addTodo(content)
    newTodo.value = ''
    if (!board.widgets.some((w) => w.type === 'todo')) {
      await board.saveWidgets([...board.widgets.map(payload), { type: 'todo' }])
    }
    return t
  } catch {
    /* 请求层已提示错误 */
    return null
  }
}

function onNoteInput(w: Widget, e: Event) {
  const content = (e.target as HTMLTextAreaElement).value
  w.config = { ...w.config, content }
  noteState.value = 'saving'
  if (noteTimer) clearTimeout(noteTimer)
  noteTimer = setTimeout(() => {
    board
      .saveWidgetConfig(w.id, { content })
      .then(() => (noteState.value = 'saved'))
      .catch(() => (noteState.value = ''))
  }, 700)
}

const money = (n: number | null | undefined) => (n ? String(parseFloat(n.toFixed(4))) : '0')

onMounted(async () => {
  await board.load().catch(() => undefined)
  if (board.widgets.some((w) => w.type === 'usage')) loadStats()
})
</script>

<template>
  <div class="widgets">
    <div
      v-for="(w, i) in board.widgets"
      :key="w.id"
      class="widget sp-card"
      :class="{ dragging: dragIndex === i }"
      draggable="true"
      @dragstart="dragIndex = i"
      @dragover.prevent
      @drop.prevent="onDrop(i)"
      @dragend="dragIndex = null"
    >
      <div class="w-head">
        <el-icon class="w-icon"><component :is="META[w.type]?.icon ?? Notebook" /></el-icon>
        <span class="w-title">{{ META[w.type]?.title ?? w.type }}</span>
        <span class="spacer" />
        <span v-if="w.type === 'note' && noteState" class="w-state">{{ noteState === 'saving' ? '保存中…' : '已保存' }}</span>
        <el-tooltip content="移除小组件" placement="top">
          <el-button text size="small" :icon="Close" @click="remove(i)" />
        </el-tooltip>
      </div>

      <div v-if="w.type === 'todo'" class="w-body">
        <div class="todo-add">
          <input v-model="newTodo" maxlength="200" placeholder="添加一条待办，回车确认" @keydown.enter.prevent="addTodo" />
        </div>
        <div v-if="board.todos.length" class="todo-list">
          <div v-for="t in board.todos" :key="t.id" class="todo" :class="{ done: t.done === 1 }">
            <el-checkbox :model-value="t.done === 1" @change="board.toggleTodo(t.id, t.done === 1 ? 0 : 1)" />
            <span class="todo-text">{{ t.content }}</span>
            <el-button class="todo-del" text size="small" :icon="Close" @click="board.removeTodo(t.id)" />
          </div>
        </div>
        <div v-else class="w-empty">暂无待办</div>
        <el-button v-if="board.todos.some((t) => t.done === 1)" link type="primary" size="small" class="todo-clear" @click="board.clearDone">
          清除已完成
        </el-button>
      </div>

      <div v-else-if="w.type === 'note'" class="w-body">
        <textarea
          class="note"
          :value="w.config.content ?? ''"
          maxlength="10000"
          placeholder="随手记一条：临时链接、思路、账号备注……内容会自动保存"
          @input="(e: Event) => onNoteInput(w, e)"
        />
      </div>

      <div v-else-if="w.type === 'usage'" class="w-body">
        <template v-if="stats">
          <div class="u-grid">
            <div class="u-item">
              <div class="u-value sp-mono">{{ stats.overview.calls }}</div>
              <div class="u-label">近 7 天调用</div>
            </div>
            <div class="u-item">
              <div class="u-value sp-mono">{{ stats.overview.successRate }}<small>%</small></div>
              <div class="u-label">成功率</div>
            </div>
            <div class="u-item">
              <div class="u-value sp-mono">{{ stats.overview.tokens >= 10000 ? (stats.overview.tokens / 10000).toFixed(1) + ' 万' : stats.overview.tokens }}</div>
              <div class="u-label">消耗 token</div>
            </div>
            <div class="u-item">
              <div class="u-value sp-mono">¥{{ money(stats.overview.cost) }}</div>
              <div class="u-label">估算费用</div>
            </div>
          </div>
          <div class="u-foot">
            <span v-for="p in stats.byProvider.slice(0, 3)" :key="p.code" class="u-bar">
              <i :style="{ width: `${(p.calls / Math.max(stats.overview.calls, 1)) * 100}%` }" />
              <span class="sp-mono">{{ p.code }} {{ p.calls }}</span>
            </span>
          </div>
        </template>
        <div v-else class="w-empty">暂无调用数据</div>
      </div>

      <div v-else class="w-body"><div class="w-empty">未知的小组件</div></div>
    </div>

    <el-dropdown v-if="addable.length" trigger="click" placement="bottom-start" @command="add">
      <button class="add-btn" type="button">
        <el-icon><Plus /></el-icon>
        <span>添加小组件</span>
      </button>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item v-for="t in addable" :key="t" :command="t">{{ META[t].title }}</el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
  </div>
</template>

<style scoped>
.widgets {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 12px;
  margin-bottom: 16px;
  align-items: stretch;
}
.widget {
  display: flex;
  flex-direction: column;
  padding: 10px 14px 12px;
  min-height: 150px;
  min-width: 0;
}
.widget.dragging {
  opacity: 0.4;
}
.w-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-bottom: 6px;
  margin-bottom: 6px;
  border-bottom: 1px solid var(--sp-border);
}
.w-icon {
  color: var(--sp-accent);
}
.w-title {
  font-weight: 600;
  font-size: 14px;
}
.w-state {
  color: var(--sp-text-2);
  font-size: 12px;
}
.spacer {
  flex: 1;
}
.w-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.w-empty {
  color: var(--sp-text-2);
  font-size: 13px;
  padding: 16px 0;
  text-align: center;
}
.add-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 56px;
  border: 1px dashed var(--sp-border);
  border-radius: var(--sp-radius);
  background: transparent;
  color: var(--sp-text-2);
  cursor: pointer;
  font-size: 13px;
}
.add-btn:hover {
  color: var(--sp-accent);
  border-color: var(--sp-accent);
}

/* 待办 */
.todo-add input {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid var(--sp-border);
  border-radius: 6px;
  background: var(--sp-fill);
  color: var(--sp-text);
  padding: 6px 10px;
  outline: none;
}
.todo-add input:focus {
  border-color: var(--sp-accent);
}
.todo-list {
  margin-top: 4px;
  max-height: 180px;
  overflow: auto;
}
.todo {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 2px 0;
}
.todo-text {
  flex: 1;
  font-size: 13px;
  overflow-wrap: anywhere;
}
.todo.done .todo-text {
  color: var(--sp-text-3);
  text-decoration: line-through;
}
.todo-del {
  opacity: 0;
}
.todo:hover .todo-del {
  opacity: 1;
}
.todo-clear {
  align-self: flex-end;
  margin-top: 4px;
}

/* 快捷笔记 */
.note {
  width: 100%;
  box-sizing: border-box;
  flex: 1;
  min-height: 96px;
  border: none;
  resize: none;
  outline: none;
  background: transparent;
  color: var(--sp-text);
  font-size: 13px;
  line-height: 1.6;
}

/* 用量概览 */
.u-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 8px;
}
.u-item {
  min-width: 0;
}
.u-value {
  font-size: 16px;
  color: var(--sp-text);
}
.u-value small {
  font-size: 11px;
  margin-left: 1px;
}
.u-label {
  font-size: 12px;
  color: var(--sp-text-2);
  margin-top: 2px;
}
.u-foot {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin-top: 10px;
  font-size: 12px;
  color: var(--sp-text-2);
}
.u-bar {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}
.u-bar i {
  display: inline-block;
  height: 4px;
  min-width: 3px;
  border-radius: 2px;
  background: var(--sp-accent);
}
</style>
