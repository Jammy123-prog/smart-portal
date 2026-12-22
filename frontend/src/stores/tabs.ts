import { defineStore } from 'pinia'
import { ref } from 'vue'

export interface Tab {
  key: string
  path: string
  title: string
  icon?: string
}

/** 多页签 + 站内嵌入的应用 iframe 列表 */
export const useTabsStore = defineStore('tabs', () => {
  const tabs = ref<Tab[]>([])
  /** 已打开的站内嵌入应用 id（iframe 常驻，切换页签不重载） */
  const embeds = ref<number[]>([])

  function add(tab: Tab) {
    if (!tabs.value.some((t) => t.key === tab.key)) tabs.value.push(tab)
  }

  function close(key: string, home = '/workbench'): string | null {
    const i = tabs.value.findIndex((t) => t.key === key)
    if (i < 0) return null
    tabs.value.splice(i, 1)
    embeds.value = embeds.value.filter((id) => `embed-${id}` !== key)
    const neighbor = tabs.value[Math.min(i, tabs.value.length - 1)]
    return neighbor?.path ?? home
  }

  function closeOthers(key: string) {
    tabs.value = tabs.value.filter((t) => t.key === key)
    embeds.value = embeds.value.filter((id) => `embed-${id}` === key)
  }

  function reset() {
    tabs.value = []
    embeds.value = []
  }

  return { tabs, embeds, add, close, closeOthers, reset }
})
