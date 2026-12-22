<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import {
  ChatDotRound,
  Grid,
  MagicStick,
  Moon,
  Promotion,
  Search,
  Setting,
  Sunny,
  SwitchButton,
  Tickets,
  TrendCharts,
  User,
} from '@element-plus/icons-vue'
import { commandApi } from '@/api/model'
import { useAuthStore } from '@/stores/auth'
import { usePortalStore } from '@/stores/portal'
import { useTabsStore } from '@/stores/tabs'
import { useUiStore } from '@/stores/ui'
import type { Agent, CommandResult, PortalApp } from '@/types'
import { isInternal, openInternal } from '@/utils/app'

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
/** 正在请模型理解指令 */
const aiBusy = ref(false)
/** 模型对指令的直接回复（如用量统计结果） */
const aiAnswer = ref('')

function openApp(app: PortalApp) {
  ui.togglePalette(false)
  portal.recordVisit(app.id)
  if (isInternal(app)) openInternal(router, app)
  else if (app.openMode === 'IFRAME') {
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

function openAgent(a: Agent) {
  ui.togglePalette(false)
  tabs.add({ key: 'chat', path: '/chat', title: 'AI 助手' })
  router.push({ name: 'chat', query: { agent: a.id } })
}

const actions = computed<Item[]>(() => {
  const list: Item[] = [
    { key: 'nav-chat', label: '打开 AI 助手', hint: '页面', icon: ChatDotRound, run: () => go('chat') },
    { key: 'nav-dashboard', label: '打开数据看板', hint: '页面', icon: TrendCharts, run: () => go('dashboard') },
    { key: 'nav-report', label: '打开周报助手', hint: '页面', icon: Tickets, run: () => go('report') },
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

const localItems = computed<Item[]>(() => {
  const kw = keyword.value.trim().toLowerCase()
  const apps = portal.apps
    .filter((a) => !kw || a.name.toLowerCase().includes(kw) || (a.description ?? '').toLowerCase().includes(kw) || a.url.toLowerCase().includes(kw))
    .slice(0, 8)
    .map<Item>((a) => ({ key: `app-${a.id}`, label: a.name, hint: a.openMode === 'IFRAME' ? '站内打开' : isInternal(a) ? '门户页面' : '新窗口', icon: Promotion, run: () => openApp(a) }))
  const agents = portal.agents
    .filter((a) => !kw || a.name.toLowerCase().includes(kw) || (a.description ?? '').toLowerCase().includes(kw))
    .slice(0, 5)
    .map<Item>((a) => ({ key: `agent-${a.id}`, label: a.name, hint: '智能体', icon: MagicStick, run: () => openAgent(a) }))
  const acts = actions.value.filter((a) => !kw || a.label.toLowerCase().includes(kw))
  return [...apps, ...agents, ...acts]
})

/** 有输入内容时提供“交给 AI 理解”的入口；本地的匹配结果为空时它排在第一位 */
const items = computed<Item[]>(() => {
  const text = keyword.value.trim()
  const local = localItems.value
  if (!text) return local
  const ai: Item = {
    key: 'ai',
    label: `用一句话告诉 AI：${text}`,
    hint: 'Tab 由 AI 执行',
    icon: MagicStick,
    run: runCommand,
  }
  return local.length ? [...local, ai] : [ai]
})

function run(item: Item) {
  item.run()
}

/** 执行模型或本地解析出的操作 */
async function execute(a: CommandResult['action']) {
  switch (a.kind) {
    case 'open_app': {
      const app = a.appId ? portal.appOf(a.appId) : undefined
      if (app) openApp(app)
      break
    }
    case 'search':
      keyword.value = a.keyword ?? keyword.value
      active.value = 0
      break
    case 'chat':
      ui.chatPrefill = a.prompt ?? ''
      tabs.add({ key: 'chat', path: '/chat', title: 'AI 助手' })
      go('chat')
      break
    default:
      // 无需跳转的操作（如查用量）：结果留在面板里展示
      ui.togglePalette(false)
      break
  }
}

async function runCommand() {
  const text = keyword.value.trim()
  if (!text || aiBusy.value) return
  aiBusy.value = true
  aiAnswer.value = ''
  try {
    const r = await commandApi(text)
    await execute(r.action)
    if (!r.message) return
    // 搜索结果留在面板里展示，其余操作的结果用轻提示展示
    if (r.action.kind === 'search') {
      await nextTick()
      aiAnswer.value = r.message
    } else {
      ElMessage.success(r.message)
    }
  } catch {
    /* 请求层已提示错误 */
  } finally {
    aiBusy.value = false
  }
}

function onKey(e: KeyboardEvent) {
  if (!ui.paletteOpen) return
  if (e.key === 'ArrowDown') {
    e.preventDefault()
    active.value = (active.value + 1) % items.value.length
  } else if (e.key === 'ArrowUp') {
    e.preventDefault()
    active.value = (active.value - 1 + items.value.length) % items.value.length
  } else if (e.key === 'Tab' && keyword.value.trim()) {
    // Tab：把当前输入当作一句话指令交给 AI
    e.preventDefault()
    runCommand()
  } else if (e.key === 'Enter') {
    e.preventDefault()
    const it = items.value[active.value]
    if (it) run(it)
    else ElMessage.info('没有匹配的结果')
  } else if (e.key === 'Escape') {
    ui.togglePalette(false)
  }
}

watch(keyword, () => {
  active.value = 0
  aiAnswer.value = ''
})
watch(
  () => ui.paletteOpen,
  async (open) => {
    if (open) {
      keyword.value = ''
      active.value = 0
      aiAnswer.value = ''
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
            <input ref="inputEl" v-model="keyword" placeholder="搜索应用、跳转页面，或直接说一句话，如“打开 GitLab”“新增待办：写周报”" />
            <span class="kbd">Esc</span>
          </div>
          <div class="result">
            <div v-if="aiAnswer" class="answer">{{ aiAnswer }}</div>
            <div v-if="aiBusy" class="busy"><span class="dots"><i></i><i></i><i></i></span> 正在理解你的指令…</div>
            <div v-if="items.length === 0" class="none">没有找到“{{ keyword }}”相关内容</div>
            <div
              v-for="(it, i) in items"
              :key="it.key"
              class="item"
              :class="{ hover: i === active, ai: it.key === 'ai' }"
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
            <span><span class="kbd">Tab</span> 交给 AI</span>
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
  width: 600px;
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
  max-height: 420px;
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
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.item .hint {
  color: var(--sp-text-2);
  font-size: 12px;
  white-space: nowrap;
}
.item.ai {
  margin-top: 4px;
  border-top: 1px dashed var(--sp-border);
  border-radius: 0 0 8px 8px;
  color: var(--sp-accent);
}
.item.ai:first-child {
  margin-top: 0;
  border-top: none;
  border-radius: 8px;
}
.answer {
  margin: 6px 6px 4px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--sp-accent-soft);
  color: var(--sp-text);
  font-size: 13px;
  line-height: 1.6;
}
.busy {
  padding: 14px 12px;
  color: var(--sp-text-2);
  font-size: 13px;
}
.dots i {
  display: inline-block;
  width: 5px;
  height: 5px;
  margin: 0 1px;
  border-radius: 50%;
  background: var(--sp-text-2);
  animation: bounce 1.2s infinite;
}
.dots i:nth-child(2) {
  animation-delay: 0.15s;
}
.dots i:nth-child(3) {
  animation-delay: 0.3s;
}
@keyframes bounce {
  0%,
  60%,
  100% {
    transform: translateY(0);
  }
  30% {
    transform: translateY(-4px);
  }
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
