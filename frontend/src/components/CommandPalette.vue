<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { ChatDotRound, Grid, Promotion, Search, Setting, Sunny, Moon, SwitchButton, TrendCharts, User } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { usePortalStore } from '@/stores/portal'
import { useTabsStore } from '@/stores/tabs'
import { useUiStore } from '@/stores/ui'
import type { PortalApp } from '@/types'

interface Item {
  key: string
  label: string
  hint?: string
  icon: unknown
  run: () => void
}

const ui = useUiStore()
const auth = useAuthStore()
const portal = usePortalStore()
const tabs = useTabsStore()
const router = useRouter()
const inputEl = ref<HTMLInputElement | null>(null)
const keyword = ref('')
const active = ref(0)

function openApp(app: PortalApp) {
  ui.togglePalette(false)
  portal.recordVisit(app.id)
  if (app.openMode === 'IFRAME') {
    if (!tabs.embeds.includes(app.id)) tabs.embeds.push(app.id)
    router.push({ name: 'embed', query: { app: app.id } })
  } else {
    window.open(app.url, '_blank', 'noopener')
  }
}

function go(name: string) {
  ui.togglePalette(false)
  router.push({ name })
}

const actions = computed<Item[]>(() => {
  const list: Item[] = [
    { key: 'nav-chat', label: '打开 AI 助手', hint: '页面', icon: ChatDotRound, run: () => go('chat') },
    { key: 'nav-dashboard', label: '打开数据看板', hint: '页面', icon: TrendCharts, run: () => go('dashboard') },
    { key: 'theme', label: auth.theme === 'dark' ? '切换到浅色主题' : '切换到深色主题', hint: '操作', icon: auth.theme === 'dark' ? Sunny : Moon, run: () => { auth.toggleTheme(); ui.togglePalette(false) } },
    { key: 'new-chat', label: '新对话', hint: '操作', icon: Promotion, run: () => { tabs.add({ key: 'chat', path: '/chat', title: 'AI 助手' }); window.dispatchEvent(new CustomEvent('sp-new-chat')); go('chat') } },
  ]
  if (auth.isAdmin) {
    list.push(
      { key: 'nav-apps', label: '应用管理', hint: '页面', icon: Grid, run: () => go('apps') },
      { key: 'nav-models', label: '模型管理', hint: '页面', icon: Setting, run: () => go('models') },
      { key: 'nav-users', label: '用户管理', hint: '页面', icon: User, run: () => go('users') },
    )
  }
  list.push({ key: 'logout', label: '退出登录', hint: '操作', icon: SwitchButton, run: () => { auth.logout(); router.push('/login') } })
  return list
})

const items = computed<Item[]>(() => {
  const kw = keyword.value.trim().toLowerCase()
  const apps = portal.apps
    .filter((a) => !kw || a.name.toLowerCase().includes(kw) || (a.description ?? '').toLowerCase().includes(kw) || a.url.toLowerCase().includes(kw))
    .slice(0, 8)
    .map<Item>((a) => ({ key: `app-${a.id}`, label: a.name, hint: a.openMode === 'IFRAME' ? '站内打开' : '新窗口', icon: Promotion, run: () => openApp(a) }))
  const acts = actions.value.filter((a) => !kw || a.label.toLowerCase().includes(kw))
  return [...apps, ...acts]
})

function run(item: Item) {
  item.run()
}

function onKey(e: KeyboardEvent) {
  if (!ui.paletteOpen) return
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    active.value = (active.value + 1) % items.value.length
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    active.value = (active.value - 1 + items.value.length) % items.value.length
  } else if (e.key === 'Enter') {
    e.preventDefault()
    const it = items.value[active.value]
    if (it) run(it)
    else ElMessage.info('没有匹配的结果')
  } else if (e.key === 'Escape') {
    ui.togglePalette(false)
  }
}

watch(keyword, () => (active.value = 0))
watch(
  () => ui.paletteOpen,
  async (open) => {
    if (open) {
      keyword.value = ''
      active.value = 0
      await nextTick()
      inputEl.value?.focus()
    }
  },
)

</script>

<template>
  <teleport to="body">
    <transition name="sp-fade">
      <div v-if="ui.paletteOpen" class="palette-mask" @click="ui.togglePalette(false)" @keydown="onKey" @keydown.esc="ui.togglePalette(false)">
        <div class="palette" @click.stop>
          <div class="search-row">
            <el-icon class="search-icon"><Search /></el-icon>
            <input ref="inputEl" v-model="keyword" placeholder="搜索应用或输入操作，回车打开" />
            <span class="kbd">Esc</span>
          </div>
          <div class="result">
            <div v-if="items.length === 0" class="none">没有找到“{{ keyword }}”相关内容</div>
            <div
              v-for="(it, i) in items"
              :key="it.key"
              class="item"
              :class="{ hover: i === active }"
              @mouseenter="active = i"
              @click="run(it)"
            >
              <el-icon><component :is="it.icon" /></el-icon>
              <span class="label">{{ it.label }}</span>
              <span class="hint">{{ it.hint }}</span>
            </div>
          </div>
          <div class="tips">
            <span><span class="kbd">↑</span><span class="kbd">↓</span> 选择</span>
            <span><span class="kbd">Enter</span> 打开</span>
            <span><span class="kbd">Esc</span> 关闭</span>
          </div>
        </div>
      </div>
    </transition>
  </teleport>
</template>

<style scoped>
.palette-mask {
  position: fixed;
  inset: 0;
  z-index: 2000;
  background: var(--el-mask-color, rgba(0, 0, 0, 0.5));
  display: flex;
  justify-content: center;
  align-items: flex-start;
  padding-top: 12vh;
}
.palette {
  width: 560px;
  max-width: calc(100vw - 32px);
  background: var(--sp-panel);
  border: 1px solid var(--sp-border);
  border-radius: 12px;
  box-shadow: 0 18px 50px rgba(0, 0, 0, 0.45);
  overflow: hidden;
}
.search-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-bottom: 1px solid var(--sp-border);
}
.search-icon {
  color: var(--sp-text-2);
}
.search-row input {
  flex: 1;
  border: none;
  outline: none;
  background: transparent;
  color: var(--sp-text);
  font-size: 15px;
}
.kbd {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 11px;
  padding: 1px 6px;
  border: 1px solid var(--sp-border);
  border-bottom-width: 2px;
  border-radius: 4px;
  color: var(--sp-text-2);
}
.result {
  max-height: 360px;
  overflow: auto;
  padding: 6px;
}
.item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 9px 12px;
  border-radius: 8px;
  cursor: pointer;
  color: var(--sp-text);
}
.item.hover {
  background: var(--sp-active);
}
.item .label {
  flex: 1;
}
.item .hint {
  color: var(--sp-text-2);
  font-size: 12px;
}
.none {
  padding: 24px;
  text-align: center;
  color: var(--sp-text-2);
}
.tips {
  display: flex;
  gap: 16px;
  padding: 8px 14px;
  border-top: 1px solid var(--sp-border);
  color: var(--sp-text-2);
  font-size: 12px;
}
.tips .kbd {
  margin-right: 2px;
}
</style>
