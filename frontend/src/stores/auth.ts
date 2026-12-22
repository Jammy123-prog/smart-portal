import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { loginApi, meApi, siteApi, updateProfileApi } from '@/api/portal'
import type { UserInfo } from '@/types'

const THEME_KEY = 'sp_theme'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem('sp_token') ?? '')
  const user = ref<UserInfo | null>(null)
  const brand = ref('Smart Portal')
  const theme = ref(localStorage.getItem(THEME_KEY) || 'dark')

  const isAdmin = computed(() => user.value?.role === 'admin')

  function applyTheme() {
    document.documentElement.classList.toggle('dark', theme.value === 'dark')
    localStorage.setItem(THEME_KEY, theme.value)
  }

  function toggleTheme() {
    theme.value = theme.value === 'dark' ? 'light' : 'dark'
    applyTheme()
  }

  async function loadSite() {
    brand.value = (await siteApi()).brand
  }

  async function loadMe() {
    if (!token.value) return false
    try {
      user.value = await meApi()
      return true
    } catch {
      return false
    }
  }

  async function login(username: string, password: string) {
    const r = await loginApi({ username, password })
    token.value = r.token
    user.value = r.user
    localStorage.setItem('sp_token', r.token)
  }

  async function saveProfile(data: { nickname?: string; oldPassword?: string; newPassword?: string }) {
    user.value = await updateProfileApi(data)
  }

  function logout() {
    token.value = ''
    user.value = null
    localStorage.removeItem('sp_token')
  }

  applyTheme()

  return { token, user, brand, theme, isAdmin, loadSite, loadMe, login, saveProfile, logout, toggleTheme }
})
