import { createRouter, createWebHistory } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { usePortalStore } from '@/stores/portal'
import { useTabsStore } from '@/stores/tabs'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('@/views/Login.vue'), meta: { public: true } },
    {
      path: '/',
      component: () => import('@/layout/AppLayout.vue'),
      children: [
        { path: '', redirect: '/workbench' },
        { path: 'workbench', name: 'workbench', component: () => import('@/views/Workbench.vue'), meta: { title: '工作台', icon: 'Monitor' } },
        { path: 'dashboard', name: 'dashboard', component: () => import('@/views/Dashboard.vue'), meta: { title: '数据看板', icon: 'TrendCharts' } },
        { path: 'chat', name: 'chat', component: () => import('@/views/Chat.vue'), meta: { title: 'AI 助手', icon: 'ChatDotRound' } },
        { path: 'report', name: 'report', component: () => import('@/views/Report.vue'), meta: { title: '周报助手', icon: 'Tickets' } },
        { path: 'travel', name: 'travel', component: () => import('@/views/Travel.vue'), meta: { title: '出差助手', icon: 'Suitcase' } },
        { path: 'projects', name: 'projects', component: () => import('@/views/Projects.vue'), meta: { title: '项目管理助手', icon: 'Briefcase' } },
        { path: 'apps', name: 'apps', component: () => import('@/views/AppsAdmin.vue'), meta: { title: '应用管理', icon: 'Grid', admin: true } },
        { path: 'models', name: 'models', component: () => import('@/views/ModelsAdmin.vue'), meta: { title: '模型管理', icon: 'Setting', admin: true } },
        { path: 'users', name: 'users', component: () => import('@/views/UsersAdmin.vue'), meta: { title: '用户管理', icon: 'User', admin: true } },
        {
          path: 'embed',
          name: 'embed',
          component: () => import('@/views/EmbedHost.vue'),
          meta: { title: '应用', hidden: true },
        },
      ],
    },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  auth.loadSite()
  if (to.meta.public) {
    if (to.name === 'login' && auth.token) return { path: '/workbench' }
    return true
  }
  if (!auth.token) return { path: '/login', query: { redirect: to.fullPath } }
  if (!auth.user) {
    const ok = await auth.loadMe()
    if (!ok) return { path: '/login' }
  }
  if (to.meta.admin && !auth.isAdmin) {
    ElMessage.warning('该页面仅管理员可访问')
    return { path: '/workbench' }
  }
  return true
})

router.afterEach((to) => {
  document.title = to.meta.title ? `${String(to.meta.title)} - ${useAuthStore().brand}` : useAuthStore().brand
  if (to.meta.public || !to.name) return
  const tabs = useTabsStore()
  let key = String(to.name)
  let title = String(to.meta.title ?? '')
  if (to.name === 'embed') {
    const id = Number(to.query.app)
    key = `embed-${id}`
    title = usePortalStore().appOf(id)?.name ?? '应用'
  }
  tabs.add({ key, path: to.fullPath, title })
})

export default router
