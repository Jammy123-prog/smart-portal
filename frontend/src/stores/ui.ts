import { defineStore } from 'pinia'
import { ref } from 'vue'

/** 界面状态：全局搜索面板、页面间传递的待填入内容 */
export const useUiStore = defineStore('ui', () => {
  const paletteOpen = ref(false)

  /** 其他页面（如指令栏）希望带去 AI 助手输入框的文字 */
  const chatPrefill = ref('')

  function togglePalette(force?: boolean) {
    paletteOpen.value = force ?? !paletteOpen.value
  }

  /** 取出并清空待填入内容 */
  function takeChatPrefill() {
    const t = chatPrefill.value
    chatPrefill.value = ''
    return t
  }

  return { paletteOpen, chatPrefill, togglePalette, takeChatPrefill }
})
