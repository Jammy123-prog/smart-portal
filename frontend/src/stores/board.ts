import { defineStore } from 'pinia'
import { ref } from 'vue'
import {
  addTodoApi,
  clearDoneTodosApi,
  deleteTodoApi,
  saveWidgetsApi,
  todosApi,
  updateTodoApi,
  updateWidgetConfigApi,
  widgetsApi,
} from '@/api/portal'
import type { Todo, Widget } from '@/types'

/** 工作台小组件与待办（按用户保存） */
export const useBoardStore = defineStore('board', () => {
  const widgets = ref<Widget[]>([])
  const todos = ref<Todo[]>([])
  const loaded = ref(false)

  async function load() {
    const [w, t] = await Promise.all([widgetsApi(), todosApi().catch(() => [])])
    widgets.value = w
    todos.value = t
    loaded.value = true
  }

  /** 按给定顺序整体保存小组件 */
  async function saveWidgets(list: { type: string; config?: Record<string, unknown> }[]) {
    widgets.value = await saveWidgetsApi(list)
  }

  async function saveWidgetConfig(id: number, config: Record<string, unknown>) {
    const w = widgets.value.find((x) => x.id === id)
    if (w) w.config = { ...w.config, ...config }
    const saved = await updateWidgetConfigApi(id, config)
    const i = widgets.value.findIndex((x) => x.id === id)
    if (i >= 0) widgets.value[i] = saved
  }

  async function addTodo(content: string) {
    const t = await addTodoApi(content)
    todos.value = await todosApi()
    return t
  }

  async function toggleTodo(id: number, done: number) {
    const t = todos.value.find((x) => x.id === id)
    if (!t) return
    const old = t.done
    t.done = done
    try {
      await updateTodoApi(id, { done })
    } catch {
      t.done = old
      throw new Error('待办状态保存失败')
    }
  }

  async function removeTodo(id: number) {
    const old = todos.value
    todos.value = todos.value.filter((t) => t.id !== id)
    try {
      await deleteTodoApi(id)
    } catch {
      todos.value = old
    }
  }

  async function clearDone() {
    const old = todos.value
    todos.value = todos.value.filter((t) => t.done !== 1)
    try {
      await clearDoneTodosApi()
    } catch {
      todos.value = old
    }
  }

  function reset() {
    widgets.value = []
    todos.value = []
    loaded.value = false
  }

  return {
    widgets,
    todos,
    loaded,
    load,
    saveWidgets,
    saveWidgetConfig,
    addTodo,
    toggleTodo,
    removeTodo,
    clearDone,
    reset,
  }
})
