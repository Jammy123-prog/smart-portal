import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  appHealthApi,
  categoriesApi,
  enabledAppsApi,
  favoriteIdsApi,
  myOrderApi,
  recentApi,
  resetOrderApi,
  saveOrderApi,
  toggleFavoriteApi,
  visitApi,
  checkHealthApi,
} from '@/api/portal'
import type { Agent, AppHealth, Category, PortalApp } from '@/types'
import { agentsApi } from '@/api/model'

/** 门户数据：应用、分类、收藏、最近使用、可用性、个人排序、智能体 */
export const usePortalStore = defineStore('portal', () => {
  const apps = ref<PortalApp[]>([])
  const categories = ref<Category[]>([])
  const favoriteIds = ref<number[]>([])
  const recent = ref<PortalApp[]>([])
  const loaded = ref(false)
  /** 应用可用性：appId -> 最近探测结果 */
  const health = ref<Record<string, AppHealth>>({})
  /** 当前用户手动调整过的顺序：appId -> 序号 */
  const order = ref<Record<string, number>>({})
  /** 启用中的智能体 */
  const agents = ref<Agent[]>([])

  const appMap = computed(() => new Map(apps.value.map((a) => [a.id, a])))
  const favorites = computed(() =>
    favoriteIds.value.map((id) => appMap.value.get(id)).filter((a): a is PortalApp => !!a),
  )
  /** 排序位置：手动排过的在前，其余按默认顺序排在后面 */
  const posOf = (a: PortalApp, i: number) => {
    const p = order.value[a.id]
    return p === undefined ? 1e6 + i : p
  }
  const groups = computed(() =>
    categories.value
      .filter((c) => c.status === 1)
      .map((c) => ({
        ...c,
        apps: apps.value
          .map((a, i) => ({ a, i }))
          .filter(({ a }) => a.categoryId === c.id)
          .map(({ a, i }) => ({ a, p: posOf(a, i) }))
          .sort((x, y) => x.p - y.p)
          .map(({ a }) => a),
      })),
  )
  const isCustomized = (categoryId: number) =>
    apps.value.some((a) => a.categoryId === categoryId && order.value[a.id] !== undefined)

  async function load() {
    const [a, c, f, r, h, o, g] = await Promise.all([
      enabledAppsApi(),
      categoriesApi(),
      favoriteIdsApi(),
      recentApi(8),
      appHealthApi().catch(() => ({})),
      myOrderApi().catch(() => ({})),
      agentsApi().catch(() => []),
    ])
    apps.value = a
    categories.value = c
    favoriteIds.value = f
    recent.value = r
    health.value = h
    order.value = o
    agents.value = g
    loaded.value = true
  }

  /** 保存某个分组内的应用顺序（立即生效，失败时回滚） */
  async function saveOrder(appIds: number[]) {
    const old = order.value
    order.value = { ...old }
    appIds.forEach((id, i) => (order.value[id] = i))
    try {
      await saveOrderApi(appIds)
    } catch {
      order.value = old
      throw new Error('排序保存失败')
    }
  }

  async function resetOrder(categoryId: number) {
    await resetOrderApi(categoryId)
    const next = { ...order.value }
    apps.value.filter((a) => a.categoryId === categoryId).forEach((a) => delete next[a.id])
    order.value = next
  }

  /** 探测应用可用性（管理员），并更新本地状态 */
  async function checkHealth(ids?: number[]) {
    health.value = await checkHealthApi(ids)
  }

  async function refreshRecent() {
    recent.value = await recentApi(8)
  }

  async function toggleFavorite(id: number) {
    const r = await toggleFavoriteApi(id)
    favoriteIds.value = r.favorite ? [...favoriteIds.value, id] : favoriteIds.value.filter((x) => x !== id)
    return r.favorite
  }

  /** 记录一次访问并刷新“最近使用” */
  async function recordVisit(id: number) {
    await visitApi(id)
    await refreshRecent()
  }

  /** 退出登录时调用，避免换账号后看到上一位用户的收藏与最近使用 */
  function reset() {
    apps.value = []
    categories.value = []
    favoriteIds.value = []
    recent.value = []
    health.value = {}
    order.value = {}
    agents.value = []
    loaded.value = false
  }

  function appOf(id: number) {
    return appMap.value.get(id)
  }

  return {
    apps,
    categories,
    favoriteIds,
    recent,
    loaded,
    health,
    groups,
    favorites,
    isCustomized,
    agents,
    load,
    refreshRecent,
    reset,
    toggleFavorite,
    recordVisit,
    appOf,
    saveOrder,
    resetOrder,
    checkHealth,
  }
})
