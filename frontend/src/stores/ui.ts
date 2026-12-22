import { defineStore } from 'pinia'
import { ref } from 'vue'

/** 界面状态：全局搜索面板 */
export const useUiStore = defineStore('ui', () => {
  const paletteOpen = ref(false)

  function togglePalette(force?: boolean) {
    paletteOpen.value = force ?? !paletteOpen.value
  }

  return { paletteOpen, togglePalette }
})
