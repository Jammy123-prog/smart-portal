import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { ElNotification } from 'element-plus'
import { allNoticesApi, notificationsApi, readAllNoticesApi, readNoticesApi } from '@/api/portal'
import type { NoticeItem, NotificationItem } from '@/types'

const REFRESH_MS = 60 * 1000
const SEEN_KEY = 'sp_notice_seen'

/**
 * 通知中心：公告（已读状态保存在服务端）+ 费用预警与应用异常（实时计算，关闭后在本次登录内不再提醒）。
 * 登录后首次加载只记住已有的公告，之后出现的新公告会弹窗提醒。
 */
export const useNoticeStore = defineStore('notice', () => {
  const items = ref<NotificationItem[]>([])
  const loaded = ref(false)
  /** 管理员使用的全部公告列表（含已撤下） */
  const managed = ref<NoticeItem[]>([])
  let timer: ReturnType<typeof setInterval> | null = null
  /** 本次登录内已关闭的实时提醒 */
  const dismissed = new Set<string>()
  let seen = new Set<number>(readSeen())

  const unread = computed(() => items.value.filter((i) => !i.read).length)

  const isNotice = (i: NotificationItem) => i.kind === 'notice'

  async function loadManaged() {
    try {
      managed.value = await allNoticesApi()
    } catch {
      /* 请求层已提示错误 */
    }
  }

  /** 本次登录内不再显示一条提醒 */
  function dismiss(key: string) {
    dismissed.add(key)
    items.value = items.value.filter((i) => i.key !== key)
  }

  async function refresh() {
    try {
      const feed = await notificationsApi()
      const visible = feed.items.filter((i) => isNotice(i) || !dismissed.has(i.key))
      const fresh = visible.filter((i) => isNotice(i) && i.refId != null && !seen.has(i.refId))
      if (fresh.length) {
        fresh.forEach((n) => seen.add(n.refId as number))
        writeSeen(seen)
        // 已加载过一次之后才弹窗，避免刚登录时把历史公告全部弹出来
        if (loaded.value) fresh.forEach(popup)
      }
      items.value = visible
      loaded.value = true
    } catch {
      /* 通知拉取失败不影响主流程 */
    }
  }

  function popup(n: NotificationItem) {
    ElNotification({
      title: n.title,
      message: n.content || '点击查看',
      type: levelOf(n.level),
      duration: 8000,
      onClick: () => open(n),
    })
  }

  /** 打开一条通知：公告标记为已读并跳转到它的链接 */
  async function open(n: NotificationItem) {
    if (isNotice(n) && !n.read) await markRead([n.refId as number])
    if (n.link) {
      if (n.link.startsWith('/')) {
        const { default: router } = await import('@/router')
        router.push(n.link)
      } else {
        window.open(n.link, '_blank', 'noopener')
      }
    }
  }

  async function markRead(ids: number[]) {
    if (!ids.length) return
    const set = new Set(ids)
    items.value.forEach((i) => {
      if (isNotice(i) && i.refId != null && set.has(i.refId)) i.read = true
    })
    try {
      await readNoticesApi(ids)
    } catch {
      /* 请求层已提示错误 */
    }
  }

  /** 全部已读：公告写入已读状态，实时提醒在本次登录内关闭 */
  async function markAllRead() {
    items.value.forEach((i) => {
      if (isNotice(i)) i.read = true
      else dismissed.add(i.key)
    })
    try {
      await readAllNoticesApi()
      await refresh()
    } catch {
      /* 请求层已提示错误 */
    }
  }

  function start() {
    if (timer) return
    refresh()
    timer = setInterval(refresh, REFRESH_MS)
  }

  function stop() {
    if (timer) clearInterval(timer)
    timer = null
  }

  /** 退出登录时清空：下次登录重新记一遍已有公告 */
  function reset() {
    stop()
    items.value = []
    managed.value = []
    loaded.value = false
    dismissed.clear()
    seen = new Set<number>()
    localStorage.removeItem(SEEN_KEY)
  }

  return { items, loaded, unread, managed, refresh, open, markRead, markAllRead, dismiss, loadManaged, start, stop, reset }
})

function levelOf(level: string): 'success' | 'warning' | 'info' | 'error' {
  return level === 'success' || level === 'warning' || level === 'error' ? level : 'info'
}

function readSeen(): number[] {
  try {
    const v: unknown = JSON.parse(localStorage.getItem(SEEN_KEY) ?? '[]')
    return Array.isArray(v) ? v.filter((x): x is number => typeof x === 'number') : []
  } catch {
    return []
  }
}

function writeSeen(set: Set<number>) {
  // 只保留最近 200 条，避免无限增长
  localStorage.setItem(SEEN_KEY, JSON.stringify([...set].slice(-200)))
}
