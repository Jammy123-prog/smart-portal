<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import {
  Bell,
  ChatDotRound,
  Expand,
  Fold,
  FullScreen,
  Grid,
  Monitor,
  Moon,
  Search,
  Setting,
  Sunny,
  SwitchButton,
  TrendCharts,
  User,
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { usePortalStore } from '@/stores/portal'
import { useTabsStore } from '@/stores/tabs'
import { useUiStore } from '@/stores/ui'
import { useQuotaStore } from '@/stores/quota'
import { useBoardStore } from '@/stores/board'
import TabBar from '@/components/TabBar.vue'
import CommandPalette from '@/components/CommandPalette.vue'
import ProfileDialog from '@/components/ProfileDialog.vue'
import LaunchPanel from '@/components/LaunchPanel.vue'

const auth = useAuthStore()
const tabs = useTabsStore()
const portal = usePortalStore()
const ui = useUiStore()
const quota = useQuotaStore()
const board = useBoardStore()
const router = useRouter()
const route = useRoute()

const profileVisible = ref(false)
const collapsed = ref(localStorage.getItem('sp_sidebar') === '1')

const money = (n: number) => String(parseFloat(n.toFixed(4)))

const menuGroups = computed(() => {
  const groups = [
    {
      title: '门户',
      items: [
        { path: '/workbench', label: '工作台', icon: Monitor },
        { path: '/dashboard', label: '数据看板', icon: TrendCharts },
        { path: '/chat', label: 'AI 助手', icon: ChatDotRound },
      ],
    },
  ]
  if (auth.isAdmin) {
    groups.push({
      title: '系统管理',
      items: [
        { path: '/apps', label: '应用管理', icon: Grid },
        { path: '/models', label: '模型管理', icon: Setting },
        { path: '/users', label: '用户管理', icon: User },
      ],
    })
  }
  return groups
})

function toggleSidebar() {
  collapsed.value = !collapsed.value
  localStorage.setItem('sp_sidebar', collapsed.value ? '1' : '0')
}

function fullscreen() {
  if (document.fullscreenElement) document.exitFullscreen()
  else document.documentElement.requestFullscreen()
}

function isCtrlK(e: KeyboardEvent) {
  return (e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k'
}

function onKey(e: KeyboardEvent) {
  if (isCtrlK(e)) {
    e.preventDefault()
    ui.togglePalette()
  }
}

async function logout() {
  await ElMessageBox.confirm('确定退出登录？', '提示', { type: 'warning' })
  auth.logout()
  tabs.reset()
  portal.reset()
  board.reset()
  quota.reset()
  router.push('/login')
}

onMounted(() => {
  window.addEventListener('keydown', onKey)
  quota.start()
})
onUnmounted(() => {
  window.removeEventListener('keydown', onKey)
  quota.stop()
})
</script>

<template>
  <div class="layout" :class="{ collapsed }">
    <header class="header">
      <div class="brand" @click="router.push('/workbench')">
        <span class="logo">SP</span>
        <span class="name">{{ auth.brand }}</span>
      </div>
      <div class="search" @click="ui.togglePalette(true)">
        <el-icon><Search /></el-icon>
        <span class="ph">搜索应用、跳转页面</span>
        <span class="kbd">Ctrl K</span>
      </div>
      <div class="right">
        <el-popover v-if="quota.alerts.length" placement="bottom-end" width="340" trigger="click">
          <template #reference>
            <el-badge :value="quota.alerts.length" :max="9" class="alert-badge">
              <el-button text :icon="Bell" title="模型费用提醒" />
            </el-badge>
          </template>
          <div class="alert-title">模型今日费用提醒</div>
          <div v-for="a in quota.alerts" :key="a.code" class="alert-row">
            <div class="alert-name">
              <b>{{ a.name }}</b>
              <el-tag v-if="a.blocked" size="small" type="danger">已停止调用</el-tag>
            </div>
            <div class="alert-line sp-mono">
              ¥{{ money(a.todayCost) }} / ¥{{ money(a.dailyLimit) }}（{{ a.percent }}%）
            </div>
            <el-progress
              :percentage="Math.min(a.percent, 100)"
              :show-text="false"
              :stroke-width="6"
              :color="a.blocked ? '#f56c6c' : '#e6a23c'"
            />
          </div>
          <el-button v-if="auth.isAdmin" link type="primary" size="small" @click="router.push('/models')">调整费用上限</el-button>
        </el-popover>
        <el-tooltip :content="auth.theme === 'dark' ? '切换浅色' : '切换深色'">
          <el-button text :icon="auth.theme === 'dark' ? Sunny : Moon" @click="auth.toggleTheme" />
        </el-tooltip>
        <el-tooltip content="全屏">
          <el-button text :icon="FullScreen" @click="fullscreen" />
        </el-tooltip>
        <el-dropdown>
          <span class="user">
            <span class="avatar">{{ (auth.user?.nickname || auth.user?.username || 'U').slice(0, 1) }}</span>
            <span class="nick">{{ auth.user?.nickname || auth.user?.username }}</span>
          </span>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item :icon="User" @click="profileVisible = true">个人中心</el-dropdown-item>
              <el-dropdown-item :icon="SwitchButton" divided @click="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </div>
    </header>

    <TabBar />

    <aside class="sidebar">
      <div class="groups">
        <template v-for="g in menuGroups" :key="g.title">
          <div v-if="!collapsed" class="group-title">{{ g.title }}</div>
          <router-link
            v-for="it in g.items"
            :key="it.path"
            :to="it.path"
            class="menu-item"
            :class="{ active: route.path === it.path }"
            :title="it.label"
          >
            <el-icon><component :is="it.icon" /></el-icon>
            <span v-if="!collapsed">{{ it.label }}</span>
          </router-link>
        </template>
      </div>
      <div class="collapse-btn" @click="toggleSidebar">
        <el-icon><Expand v-if="collapsed" /><Fold v-else /></el-icon>
      </div>
    </aside>

    <main class="main">
      <router-view v-slot="{ Component }">
        <keep-alive :include="['ChatView', 'EmbedHost', 'ReportView']">
          <component :is="Component" />
        </keep-alive>
      </router-view>
    </main>

    <footer class="footer">Copyright © 2026 {{ auth.brand }}</footer>

    <nav class="mobile-nav">
      <router-link to="/workbench" class="m-item" :class="{ active: route.path === '/workbench' }">
        <el-icon><Monitor /></el-icon><span>工作台</span>
      </router-link>
      <router-link to="/chat" class="m-item" :class="{ active: route.path === '/chat' }">
        <el-icon><ChatDotRound /></el-icon><span>AI 助手</span>
      </router-link>
      <router-link to="/dashboard" class="m-item" :class="{ active: route.path === '/dashboard' }">
        <el-icon><TrendCharts /></el-icon><span>看板</span>
      </router-link>
      <a class="m-item" @click="profileVisible = true">
        <el-icon><User /></el-icon><span>我的</span>
      </a>
    </nav>

    <CommandPalette />
    <ProfileDialog v-model="profileVisible" />
    <LaunchPanel />
  </div>
</template>

<style scoped>
.layout {
  --side-w: 180px;
  display: grid;
  height: 100%;
  /* 第一列必须定宽：auto 会被横跨两列的页签栏撑宽，在侧边栏右侧留出空白 */
  grid-template-columns: var(--side-w) 1fr;
  grid-template-rows: 48px 36px 1fr 24px;
  grid-template-areas:
    'header header'
    'tabs tabs'
    'sidebar main'
    'footer footer';
}
.header {
  grid-area: header;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 16px 0 12px;
  background: var(--sp-header);
  border-bottom: 1px solid var(--sp-border);
  gap: 16px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  cursor: pointer;
  flex-shrink: 0;
}
.logo {
  font-weight: 900;
  font-size: 22px;
  color: var(--sp-accent);
  letter-spacing: -1px;
}
.name {
  font-size: 16px;
  white-space: nowrap;
}
.search {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 300px;
  height: 30px;
  padding: 0 10px;
  border: 1px solid var(--sp-border);
  border-radius: 15px;
  color: var(--sp-text-2);
  cursor: pointer;
  background: var(--sp-fill);
  transition: border-color 0.15s;
}
.search:hover {
  border-color: var(--sp-accent);
}
.search .ph {
  flex: 1;
  font-size: 13px;
}
.kbd {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 11px;
  padding: 0 6px;
  border: 1px solid var(--sp-border);
  border-radius: 4px;
}
.right {
  display: flex;
  align-items: center;
  gap: 4px;
}
.alert-badge {
  margin-right: 6px;
}
.alert-title {
  font-weight: 600;
  margin-bottom: 8px;
}
.alert-row {
  padding: 8px 0;
  border-bottom: 1px solid var(--sp-border);
  margin-bottom: 8px;
}
.alert-name {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 4px;
}
.alert-line {
  color: var(--sp-text-2);
  font-size: 12px;
  margin-bottom: 6px;
}
.user {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
  color: var(--sp-text);
  padding: 0 6px;
}
.avatar {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: var(--sp-accent);
  color: #fff;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
}
.sidebar {
  grid-area: sidebar;
  width: var(--side-w);
  background: var(--sp-header);
  border-right: 1px solid var(--sp-border);
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  transition: width 0.15s;
  overflow: hidden;
}
.collapsed {
  --side-w: 56px;
}
.group-title {
  font-size: 11px;
  color: var(--sp-text-3);
  padding: 14px 16px 6px;
}
.menu-item {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 36px;
  padding: 0 14px;
  color: var(--sp-text-2);
  margin: 2px 8px;
  border-radius: 6px;
  font-size: 13px;
  white-space: nowrap;
}
.menu-item:hover {
  background: var(--sp-hover);
  color: var(--sp-text);
}
.menu-item.active {
  background: var(--sp-active);
  color: var(--sp-text);
  box-shadow: inset 3px 0 0 var(--sp-accent);
}
.collapse-btn {
  padding: 10px;
  display: flex;
  justify-content: center;
  color: var(--sp-text-3);
  cursor: pointer;
}
.main {
  grid-area: main;
  overflow: auto;
  padding: 20px 24px;
}
.main > * {
  min-height: 100%;
}
.footer {
  grid-area: footer;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  color: var(--sp-text-3);
  border-top: 1px solid var(--sp-border);
}
.mobile-nav {
  display: none;
}

@media (max-width: 768px) {
  .layout {
  grid-template-columns: 1fr;
  grid-template-rows: 48px 1fr;
    grid-template-areas:
      'header'
      'main';
  }
  .sidebar,
  .footer,
  :deep(.tabbar) {
    display: none;
  }
  .layout :deep(.tabbar) {
    display: none;
  }
  .search {
    width: auto;
    flex: 1;
  }
  .search .ph {
    display: none;
  }
  .name,
  .nick {
    display: none;
  }
  .main {
    padding: 14px 14px 70px;
  }
  .mobile-nav {
    display: flex;
    position: fixed;
    left: 0;
    right: 0;
    bottom: 0;
    height: 56px;
    background: var(--sp-header);
    border-top: 1px solid var(--sp-border);
    z-index: 100;
  }
  .m-item {
    flex: 1;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 2px;
    font-size: 11px;
    color: var(--sp-text-2);
  }
  .m-item.active {
    color: var(--sp-accent);
  }
}
</style>
