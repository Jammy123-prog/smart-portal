import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { launchStatusApi, startLaunchApi, stopLaunchApi } from '@/api/portal'
import type { LaunchStatus, PortalApp } from '@/types'

/**
 * 一键启动面板的全局状态：工作台卡片上点「启动」后打开面板，
 * 面板展示每个服务的状态与日志，启动过程中每秒刷新一次。
 */
export const useLaunchStore = defineStore('launch', () => {
  const app = ref<PortalApp | null>(null)
  const status = ref<LaunchStatus | null>(null)
  const error = ref('')
  const working = ref(false)

  const visible = computed(() => app.value !== null)
  let timer: ReturnType<typeof setTimeout> | null = null

  function schedule(delay: number) {
    if (timer) clearTimeout(timer)
    timer = setTimeout(refresh, delay)
  }

  async function refresh() {
    timer = null
    const current = app.value
    if (!current) return
    try {
      status.value = await launchStatusApi(current.id)
      error.value = ''
    } catch {
      // 请求层已提示错误；稍后再试
    }
    if (app.value) schedule(status.value?.run === 'IDLE' ? 4000 : 1000)
  }

  /** 打开面板；服务没有全部就绪时自动开始启动 */
  async function open(target: PortalApp) {
    if (timer) clearTimeout(timer)
    app.value = target
    status.value = null
    error.value = ''
    working.value = true
    try {
      status.value = await launchStatusApi(target.id)
    } catch {
      error.value = '无法获取启动状态'
      working.value = false
      return
    }
    working.value = false
    if (status.value.configured && !status.value.ready && status.value.run === 'IDLE') {
      await start()
    } else {
      schedule(4000)
    }
  }

  async function start() {
    const current = app.value
    if (!current) return
    working.value = true
    try {
      status.value = await startLaunchApi(current.id)
      error.value = ''
      schedule(1000)
    } catch {
      error.value = '无法开始启动，请确认该应用已配置启动方案'
      working.value = false
    }
  }

  async function stop() {
    const current = app.value
    if (!current) return
    working.value = true
    try {
      status.value = await stopLaunchApi(current.id)
      error.value = ''
    } catch {
      error.value = '停止失败'
    }
    working.value = false
    schedule(1000)
  }

  function close() {
    if (timer) clearTimeout(timer)
    timer = null
    app.value = null
    status.value = null
    error.value = ''
    working.value = false
  }

  return { app, status, error, working, visible, open, start, stop, refresh, close }
})
