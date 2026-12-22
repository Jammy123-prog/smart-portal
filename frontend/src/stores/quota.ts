import { defineStore } from 'pinia'
import { ref } from 'vue'
import { quotaAlertsApi } from '@/api/model'
import type { QuotaAlert } from '@/types'

const REFRESH_MS = 5 * 60 * 1000

/** 模型费用与配额提醒：今日用量达到上限 80% 的供应商 */
export const useQuotaStore = defineStore('quota', () => {
  const alerts = ref<QuotaAlert[]>([])
  const loaded = ref(false)
  let timer: ReturnType<typeof setInterval> | null = null

  async function refresh() {
    try {
      alerts.value = await quotaAlertsApi()
      loaded.value = true
    } catch {
      /* 提醒拉取失败不影响主流程 */
    }
  }

  /** 首次加载后每 5 分钟刷新一次 */
  function start() {
    if (timer) return
    refresh()
    timer = setInterval(refresh, REFRESH_MS)
  }

  function stop() {
    if (timer) clearInterval(timer)
    timer = null
  }

  function reset() {
    stop()
    alerts.value = []
    loaded.value = false
  }

  return { alerts, loaded, refresh, start, stop, reset }
})
