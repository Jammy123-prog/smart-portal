<script setup lang="ts">
import { computed, onActivated, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ChatDotRound,
  Close,
  CopyDocument,
  DataAnalysis,
  Delete,
  Download,
  MoreFilled,
  Paperclip,
  Plus,
  Promotion,
  RefreshLeft,
  Search,
  Tickets,
} from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import hljs from 'highlight.js/lib/common'
import 'highlight.js/styles/atom-one-dark.css'
import {
  chatStreamApi,
  clearConversationsApi,
  compareApi,
  conversationsApi,
  deleteConversationApi,
  historyApi,
  providersApi,
  renameConversationApi,
} from '@/api/model'
import { addWorkLogApi } from '@/api/report'
import type { ChatMessage, CompareRound, Conversation, ModelProvider } from '@/types'
import { useAuthStore } from '@/stores/auth'
import { usePortalStore } from '@/stores/portal'
import { useUiStore } from '@/stores/ui'
import PromptLibrary from '@/components/PromptLibrary.vue'

defineOptions({ name: 'ChatView' })

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const portal = usePortalStore()
const ui = useUiStore()

marked.setOptions({ breaks: true, gfm: true })
hljs.configure({ ignoreUnescapedHTML: true })

/** 对话中的一条消息；switched/used 记录这条回答是否来自备用模型 */
type Msg = ChatMessage & { switched?: boolean; used?: string; elapsed?: string }

const listEl = ref<HTMLElement | null>(null)
const providers = ref<ModelProvider[]>([])
const providerCode = ref('')
const temperature = ref<number | null>(null)
const conversations = ref<Conversation[]>([])
const search = ref('')
const currentId = ref<number | null>(null)
const messages = ref<Msg[]>([])
const lastElapsed = ref('')
const input = ref('')
const streaming = ref(false)
const errorMsg = ref('')
const generating = ref(false)
let abort: AbortController | null = null

// ---------- 智能体 ----------
/** 当前对话使用的智能体；为空表示普通对话 */
const currentAgentId = ref<number | null>(null)
const currentAgent = computed(() => portal.agents.find((a) => a.id === currentAgentId.value) ?? null)

// ---------- 模型对比 ----------
const compareMode = ref(false)
const compareCodes = ref<string[]>([])
const rounds = ref<CompareRound[]>([])
const comparing = ref(false)

const filteredConversations = computed(() => {
  const kw = search.value.trim().toLowerCase()
  return kw ? conversations.value.filter((c) => c.title.toLowerCase().includes(kw)) : conversations.value
})

const currentTitle = computed(() => conversations.value.find((c) => c.id === currentId.value)?.title ?? '新对话')
const providerName = (code: string) => providers.value.find((p) => p.code === code)?.name ?? code

/** 当前实际生效的供应商：使用智能体时由智能体决定 */
const activeCode = computed(() => currentAgent.value?.providerCode || providerCode.value)
const activeProvider = computed(() => providers.value.find((p) => p.code === activeCode.value))
const activeBlocked = computed(() => activeProvider.value?.blocked === true)

const money = (n: number | null | undefined) => {
  if (n === null || n === undefined) return '0'
  return String(parseFloat(n.toFixed(4)))
}

/** 今日费用达到上限 80% 的模型 */
const quotaHints = computed(() =>
  providers.value
    .filter((p) => p.dailyLimit && p.dailyLimit > 0 && p.todayCost / p.dailyLimit >= 0.8)
    .map(
      (p) =>
        `「${p.name}」今日费用 ¥${money(p.todayCost)}，上限 ¥${money(p.dailyLimit)}${
          p.blocked ? '，已停止调用' : ''
        }`,
    ),
)

const inputPlaceholder = computed(() => {
  if (compareMode.value) return `输入问题，同时发给 ${compareCodes.value.length || '多'} 个模型，Enter 发送`
  if (activeBlocked.value) return '该模型今日费用已达上限，暂时无法对话'
  return currentAgent.value
    ? `与「${currentAgent.value.name}」对话，Enter 发送，Shift + Enter 换行，Esc 停止生成`
    : '输入消息，Enter 发送，Shift + Enter 换行，Esc 停止生成'
})

const renderCache = new Map<string, string>()

function render(content: string) {
  const hit = renderCache.get(content)
  if (hit !== undefined) return hit
  const html = marked.parse(content ?? '', { async: false }) as string
  const div = document.createElement('div')
  div.innerHTML = DOMPurify.sanitize(html)
  // 渲染后再做代码高亮
  div.querySelectorAll<HTMLElement>('pre code').forEach((el) => {
    try {
      hljs.highlightElement(el)
    } catch {
      /* 无法识别的语言保持原样 */
    }
  })
  if (renderCache.size > 200) renderCache.clear()
  renderCache.set(content, div.innerHTML)
  return div.innerHTML
}

async function loadProviders() {
  providers.value = (await providersApi()).filter((p) => p.enabled === 1)
  if (!providers.value.some((p) => p.code === providerCode.value)) {
    providerCode.value = (providers.value.find((p) => p.isDefault === 1) ?? providers.value[0])?.code ?? ''
  }
}

async function loadConversations() {
  conversations.value = await conversationsApi()
}

async function scroll() {
  requestAnimationFrame(() => {
    if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight
  })
}

async function newChat() {
  if (streaming.value) stop()
  currentId.value = null
  messages.value = []
  errorMsg.value = ''
  await scroll()
}

async function openConversation(id: number) {
  if (id === currentId.value) return
  if (streaming.value) return
  const h = await historyApi(id)
  currentId.value = id
  messages.value = h.messages.filter((m) => m.role !== 'system')
  if (h.providerCode && providers.value.some((p) => p.code === h.providerCode)) providerCode.value = h.providerCode
  currentAgentId.value = h.agentId ?? null
  errorMsg.value = ''
  await scroll()
}

async function onConvCommand(cmd: string, c: Conversation) {
  if (cmd === 'rename') {
    const { value } = await ElMessageBox.prompt('会话标题', '重命名', { inputValue: c.title })
    await renameConversationApi(c.id, value.trim() || c.title)
    await loadConversations()
  } else if (cmd === 'delete') {
    await ElMessageBox.confirm('删除该会话及其消息？', '提示', { type: 'warning' })
    await deleteConversationApi(c.id)
    if (currentId.value === c.id) await newChat()
    await loadConversations()
  }
}

async function clearAll() {
  await ElMessageBox.confirm('清空全部会话？此操作不可恢复', '提示', { type: 'warning' })
  await clearConversationsApi()
  await newChat()
  await loadConversations()
}

function exportChat() {
  if (messages.value.length === 0) return
  const lines = messages.value.map((m) => `**${m.role === 'user' ? '我' : 'AI'}：**\n\n${m.content}\n`)
  const blob = new Blob([`# ${currentTitle.value}\n\n${lines.join('\n---\n\n')}`], { type: 'text/markdown' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${currentTitle.value}.md`
  a.click()
  URL.revokeObjectURL(url)
}

async function copy(text: string) {
  await navigator.clipboard.writeText(text)
  ElMessage.success('已复制')
}

/** 重新生成：去掉最后一条 AI 回复，把最后一条用户消息重发 */
async function regenerate() {
  if (streaming.value) return
  const last = messages.value[messages.value.length - 1]
  if (!last || last.role !== 'assistant') return
  const lastUser = [...messages.value].reverse().find((m) => m.role === 'user')
  if (!lastUser) return
  messages.value.pop()
  await send(lastUser.content)
}

async function send(text?: string) {
  if (compareMode.value) return sendCompare(text)
  const withImages = images.value.length > 0
  const content = (text ?? input.value).trim() || (withImages ? '请分析这张图片' : '')
  if (!content || streaming.value) return
  if (activeBlocked.value) {
    ElMessage.warning(`「${activeProvider.value?.name}」今日费用已达上限，暂时无法对话`)
    return
  }
  if (!activeCode.value) {
    ElMessage.warning('请先在「模型管理」中配置并启用模型供应商')
    return
  }
  input.value = ''
  errorMsg.value = ''
  const pending = withImages ? images.value : []
  images.value = []
  messages.value.push({ role: 'user', content: withImages ? `${content}\n\n[图片 ×${pending.length}]` : content })
  const reply: Msg = { role: 'assistant', content: '' }
  messages.value.push(reply)
  streaming.value = true
  generating.value = true
  lastElapsed.value = ''
  const started = performance.now()
  abort = new AbortController()
  try {
    await chatStreamApi(
      {
        providerCode: activeCode.value,
        conversationId: currentId.value ?? undefined,
        agentId: currentAgentId.value ?? undefined,
        content,
        temperature: temperature.value ?? undefined,
        images: pending.length ? pending : undefined,
      },
      (f) => {
        if (f.type === 'delta') {
          generating.value = false
          reply.content += (f.data as { content: string }).content
          scroll()
        } else if (f.type === 'reset') {
          // 主模型失败，已切换到备用模型：清空主模型已输出的内容
          reply.content = ''
        } else if (f.type === 'end') {
          const r = f.data as { conversationId: number; switched?: boolean; usedProviderCode?: string }
          if (r.switched) {
            reply.switched = true
            reply.used = providerName(r.usedProviderCode ?? '')
          }
          if (!currentId.value) {
            currentId.value = r.conversationId
            loadConversations()
          }
        } else {
          errorMsg.value = (f.data as { msg: string }).msg
        }
      },
      abort.signal,
    )
  } catch (e) {
    errorMsg.value = (e as Error).message || '连接中断'
  } finally {
    if (!reply.content) messages.value.pop()
    streaming.value = false
    generating.value = false
    if (reply.content) {
      lastElapsed.value = `${((performance.now() - started) / 1000).toFixed(1)} 秒`
      reply.elapsed = lastElapsed.value
    }
    abort = null
    scroll()
  }
}

function stop() {
  abort?.abort()
}

// ---------- 截图提问 ----------

/** 待发送的图片（data URL），最多 4 张 */
const images = ref<string[]>([])
const fileInput = ref<HTMLInputElement | null>(null)
const IMAGE_MAX = 4
const IMAGE_SIDE = 1280

function onFileChange(e: Event) {
  const el = e.target as HTMLInputElement
  addImages(el.files)
  el.value = ''
}

/** 在输入框里直接 Ctrl + V 粘贴截图 */
function onPaste(e: ClipboardEvent) {
  const files = e.clipboardData?.files
  if (files?.length) addImages(files)
}

async function addImages(files: FileList | null | undefined) {
  if (!files?.length) return
  for (const file of Array.from(files)) {
    if (!file.type.startsWith('image/')) {
      ElMessage.warning('只能添加图片')
      continue
    }
    if (images.value.length >= IMAGE_MAX) {
      ElMessage.warning(`一条消息最多 ${IMAGE_MAX} 张图片`)
      break
    }
    if (file.size > 20 * 1024 * 1024) {
      ElMessage.warning(`${file.name} 超过 20MB，无法添加`)
      continue
    }
    try {
      images.value.push(await shrink(file))
    } catch {
      ElMessage.error(`${file.name} 读取失败`)
    }
  }
}

/** 压缩到最长边 1280 像素的 JPEG，控制请求体大小 */
function shrink(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file)
    const img = new Image()
    img.onload = () => {
      URL.revokeObjectURL(url)
      const scale = Math.min(1, IMAGE_SIDE / Math.max(img.width, img.height))
      const canvas = document.createElement('canvas')
      canvas.width = Math.max(1, Math.round(img.width * scale))
      canvas.height = Math.max(1, Math.round(img.height * scale))
      const ctx = canvas.getContext('2d')
      if (!ctx) {
        reject(new Error('canvas unavailable'))
        return
      }
      // 透明区域填白，避免转成 JPEG 后发黑
      ctx.fillStyle = '#ffffff'
      ctx.fillRect(0, 0, canvas.width, canvas.height)
      ctx.drawImage(img, 0, 0, canvas.width, canvas.height)
      resolve(canvas.toDataURL('image/jpeg', 0.88))
    }
    img.onerror = () => {
      URL.revokeObjectURL(url)
      reject(new Error('image load failed'))
    }
    img.src = url
  })
}

// ---------- 记入周报 ----------

/** 把一条回答保存为今天的工作记录，保存前可以修改 */
async function saveToWorkLog(content: string) {
  try {
    const { value } = await ElMessageBox.prompt('保存为今天的工作记录，可先修改内容', '记入今日工作', {
      inputValue: content.length > 1900 ? `${content.slice(0, 1900)}…` : content,
      inputType: 'textarea',
      confirmButtonText: '保存',
      cancelButtonText: '取消',
    })
    await addWorkLogApi(isoToday(), value.trim())
    ElMessage.success('已记入今日工作记录，可在周报助手中查看')
  } catch {
    /* 取消或保存失败（请求层已提示错误） */
  }
}

function isoToday() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

// ---------- 智能体 ----------
async function useAgent(id: number | null) {
  currentAgentId.value = id
  const a = portal.agents.find((x) => x.id === id)
  if (a?.providerCode) providerCode.value = a.providerCode
  await newChat()
}

/** 从工作台等位置以 /chat?agent=ID 进入时，开启与该智能体的新对话 */
async function enterAgent(id: number) {
  await useAgent(id)
  // 清掉地址里的参数，便于再次点击同一个智能体时能重新触发
  if (route.query.agent !== undefined) router.replace({ name: 'chat' })
}

watch(
  () => route.query.agent,
  (v) => {
    const id = Number(v)
    if (v !== undefined && Number.isFinite(id) && id > 0) enterAgent(id)
  },
)

/** 用户手动切换模型即退出智能体，改为普通对话 */
function onModelChange() {
  currentAgentId.value = null
}

// ---------- 模型对比 ----------
function toggleCompare() {
  compareMode.value = !compareMode.value
  if (compareMode.value && compareCodes.value.length < 2) {
    const def = providers.value.find((p) => p.isDefault === 1) ?? providers.value[0]
    const other = providers.value.find((p) => p.code !== def?.code)
    compareCodes.value = [def?.code, other?.code].filter((c): c is string => !!c)
  }
}

async function ask(question: string) {
  const round: CompareRound = { question, results: [] }
  const i = rounds.value.findIndex((r) => r.question === question && r.results.length === 0)
  if (i >= 0) rounds.value[i] = round
  else rounds.value.push(round)
  comparing.value = true
  try {
    const r = await compareApi({ providerCodes: compareCodes.value, content: question })
    const j = rounds.value.indexOf(round)
    if (j >= 0) rounds.value[j] = r
  } catch {
    rounds.value = rounds.value.filter((r) => r !== round)
  } finally {
    comparing.value = false
    scroll()
  }
}

async function sendCompare(text?: string) {
  const content = (text ?? input.value).trim()
  if (!content || comparing.value) return
  if (compareCodes.value.length < 2) {
    ElMessage.warning('请至少选择 2 个模型进行对比')
    return
  }
  input.value = ''
  await ask(content)
}

/** 选定一个模型：退出对比模式，用它开始普通对话 */
async function continueWith(code: string) {
  compareMode.value = false
  providerCode.value = code
  currentAgentId.value = null
  await newChat()
}

function onGlobalKey(e: KeyboardEvent) {
  if (e.key === 'Escape' && streaming.value && !(e.target instanceof HTMLTextAreaElement)) stop()
}

/** 指令栏把一句话带到这里：填入输入框（页面常驻，所以每次激活时都检查一次） */
function applyPrefill() {
  const text = ui.takeChatPrefill()
  if (!text) return
  if (compareMode.value) compareMode.value = false
  input.value = text
}

onMounted(async () => {
  window.addEventListener('sp-new-chat', newChat)
  window.addEventListener('keydown', onGlobalKey)
  await loadProviders()
  await loadConversations()
  if (!portal.loaded) await portal.load().catch(() => undefined)
  const q = Number(route.query.agent)
  if (route.query.agent !== undefined && Number.isFinite(q) && q > 0) enterAgent(q)
  else applyPrefill()
})

onActivated(applyPrefill)

onUnmounted(() => {
  window.removeEventListener('sp-new-chat', newChat)
  window.removeEventListener('keydown', onGlobalKey)
})
</script>

<template>
  <div class="chat">
    <aside class="side sp-card">
      <el-button class="new" type="primary" :icon="Plus" @click="newChat">新对话</el-button>
      <div class="side-tools">
        <span class="count sp-mono">{{ conversations.length }} 个会话</span>
        <el-tooltip v-if="conversations.length" content="清空全部会话" placement="top">
          <el-button text size="small" :icon="Delete" @click="clearAll" />
        </el-tooltip>
      </div>
      <el-input v-model="search" placeholder="搜索会话" clearable size="small" class="conv-search" :prefix-icon="Search" />
      <div class="conv-list">
        <div
          v-for="c in filteredConversations"
          :key="c.id"
          class="conv"
          :class="{ active: c.id === currentId }"
          @click="openConversation(c.id)"
        >
          <el-icon class="conv-icon"><ChatDotRound /></el-icon>
          <span class="t" :title="c.title">{{ c.title }}</span>
          <el-dropdown trigger="click" placement="bottom-end" @command="(cmd: string) => onConvCommand(cmd, c)">
            <span class="more" @click.stop><el-icon><MoreFilled /></el-icon></span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="rename">重命名</el-dropdown-item>
                <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
        <el-empty v-if="filteredConversations.length === 0" :image-size="60" :description="search ? '没有匹配的会话' : '还没有会话'" />
      </div>
    </aside>

    <section class="main sp-card">
      <div class="head">
        <span class="title" :title="currentTitle">
          {{ currentTitle }}
          <el-tag v-if="currentAgent && !compareMode" size="small" effect="plain" round class="agent-tag">
            {{ currentAgent.name }}
          </el-tag>
        </span>

        <div v-if="compareMode" class="head-actions">
          <span class="compare-label">参与对比的模型</span>
          <el-select v-model="compareCodes" multiple collapse-tags collapse-tags-tooltip :multiple-limit="4" style="width: 320px">
            <el-option v-for="p in providers" :key="p.code" :label="`${p.name} · ${p.modelName}`" :value="p.code" />
          </el-select>
          <el-button :icon="DataAnalysis" @click="toggleCompare">退出对比</el-button>
        </div>

        <div v-else class="head-actions">
          <el-select
            v-if="portal.agents.length"
            :model-value="currentAgentId ?? undefined"
            placeholder="普通对话"
            clearable
            class="agent-select"
            @change="(v: number | null | undefined) => useAgent(v ?? null)"
          >
            <el-option v-for="a in portal.agents" :key="a.id" :label="a.name" :value="a.id" />
          </el-select>
          <el-popover width="320" trigger="click" placement="bottom-end">
            <template #reference>
              <el-badge :is-dot="temperature !== null" :hidden="temperature === null">
                <el-button text>生成参数</el-button>
              </el-badge>
            </template>
            <div class="param">
              <div class="param-row">
                <span>随机性（temperature）</span>
                <b class="sp-mono">{{ temperature ?? '默认' }}</b>
              </div>
              <el-slider
                :model-value="temperature ?? 0.7"
                :min="0"
                :max="2"
                :step="0.1"
                @input="(v: number | number[]) => (temperature = v as number)"
              />
              <div class="param-hint">
                <span>0 严谨</span><span>1 平衡</span><span>2 发散</span>
              </div>
              <el-button text size="small" @click="temperature = null">恢复默认值</el-button>
            </div>
          </el-popover>
          <el-button text :icon="Download" :disabled="messages.length === 0" @click="exportChat">导出</el-button>
          <el-tooltip v-if="providers.length >= 2" content="同一个问题发给多个模型并排比较" placement="bottom">
            <el-button :icon="DataAnalysis" @click="toggleCompare">对比</el-button>
          </el-tooltip>
          <el-select
            v-if="!currentAgent"
            v-model="providerCode"
            placeholder="选择模型"
            style="width: 220px"
            @change="onModelChange"
          >
            <el-option v-for="p in providers" :key="p.code" :label="`${p.name} · ${p.modelName}`" :value="p.code">
              <span>{{ p.name }} · {{ p.modelName }}</span>
              <span v-if="p.dailyLimit" class="opt-quota sp-mono">¥{{ money(p.todayCost) }} / {{ money(p.dailyLimit) }}</span>
            </el-option>
          </el-select>
          <span v-else class="agent-model sp-mono" :title="`由智能体「${currentAgent.name}」指定`">
            {{ providerName(activeCode) }}
          </span>
        </div>
      </div>

      <el-alert
        v-for="h in quotaHints"
        :key="h"
        :title="h"
        :type="activeBlocked ? 'error' : 'warning'"
        show-icon
        :closable="false"
        class="quota"
      />

      <div ref="listEl" class="msgs">
        <!-- 模型对比 -->
        <template v-if="compareMode">
          <div v-if="rounds.length === 0" class="empty">
            <div class="empty-icon"><el-icon><DataAnalysis /></el-icon></div>
            <div class="empty-title">模型对比</div>
            <div class="empty-sub">选择 2 到 4 个模型，输入同一个问题，并排比较它们的回答、速度与费用</div>
          </div>
          <div v-for="r in rounds" :key="r.question" class="round">
            <div class="q-row">
              <div class="q-bubble">
                {{ r.question }}
                <el-tooltip content="用当前选中的模型重新提问" placement="top">
                  <el-button
                    class="q-rerun"
                    text
                    size="small"
                    :icon="RefreshLeft"
                    :disabled="comparing"
                    @click="ask(r.question)"
                  />
                </el-tooltip>
              </div>
            </div>
            <div v-if="r.results.length === 0" class="thinking">
              <span class="dots"><i></i><i></i><i></i></span> 正在等待 {{ compareCodes.length }} 个模型回答…
            </div>
            <div v-else class="c-grid">
              <div v-for="it in r.results" :key="it.providerCode" class="c-card" :class="{ bad: !it.ok }">
                <div class="c-head">
                  <b>{{ it.providerName }}</b>
                  <span class="c-model sp-mono">{{ it.modelName }}</span>
                </div>
                <div class="c-meta sp-mono">
                  {{ (it.costMs / 1000).toFixed(1) }} 秒
                  <template v-if="it.ok"> · {{ (it.promptTokens ?? 0) + (it.completionTokens ?? 0) }} token</template>
                  <template v-if="it.ok && it.cost && it.cost > 0"> · ¥{{ money(it.cost) }}</template>
                  <span v-if="it.switched"> · 已切换备用模型</span>
                </div>
                <div v-if="it.ok" class="c-body markdown" v-html="render(it.content ?? '')" />
                <el-alert v-else :title="it.error || '调用失败'" type="error" :closable="false" />
                <div v-if="it.ok" class="c-foot">
                  <el-button size="small" plain @click="continueWith(it.providerCode)">用这个模型继续</el-button>
                </div>
              </div>
            </div>
          </div>
        </template>

        <!-- 普通对话 -->
        <template v-else>
          <div v-if="messages.length === 0" class="empty">
            <div class="empty-icon"><el-icon><ChatDotRound /></el-icon></div>
            <div class="empty-title">
              {{ activeCode ? `与 ${currentAgent ? `「${currentAgent.name}」` : providerName(activeCode)} 开始对话` : '选择模型后开始对话' }}
            </div>
            <div class="empty-sub">
              <template v-if="currentAgent && currentAgent.description">{{ currentAgent.description }}</template>
              <template v-else>支持 Markdown 与代码高亮，Enter 发送，Shift + Enter 换行</template>
            </div>
            <el-button v-if="!providers.length && auth.isAdmin" type="primary" plain @click="router.push('/models')">
              去配置模型供应商
            </el-button>
          </div>

          <div v-for="(m, i) in messages" :key="i" class="msg" :class="m.role">
            <div class="avatar">{{ m.role === 'user' ? '我' : 'AI' }}</div>
            <div class="body">
              <div class="bubble">
                <div v-if="m.role === 'assistant'" class="markdown" v-html="render(m.content)" />
                <div v-else class="plain">{{ m.content }}</div>
                <span v-if="streaming && i === messages.length - 1" class="cursor" />
              </div>
              <div v-if="m.role === 'assistant' && m.switched" class="switched">
                主模型调用失败，这条回答来自备用模型「{{ m.used }}」
              </div>
              <div v-if="m.role === 'assistant' && m.content && !(streaming && i === messages.length - 1)" class="acts">
                <el-tooltip content="复制" placement="top">
                  <el-button text size="small" :icon="CopyDocument" @click="copy(m.content)" />
                </el-tooltip>
                <el-tooltip content="记入今日工作（周报助手）" placement="top">
                  <el-button text size="small" :icon="Tickets" @click="saveToWorkLog(m.content)" />
                </el-tooltip>
                <el-tooltip v-if="i === messages.length - 1" content="重新生成" placement="top">
                  <el-button text size="small" :icon="RefreshLeft" @click="regenerate" />
                </el-tooltip>
                <span v-if="i === messages.length - 1" class="model sp-mono">
                  {{ m.switched ? m.used : providerName(activeCode) }}<template v-if="m.elapsed"> · 用时 {{ m.elapsed }}</template>
                </span>
              </div>
              <div v-if="generating && i === messages.length - 1" class="thinking">
                <span class="dots"><i></i><i></i><i></i></span> 正在思考…
              </div>
            </div>
          </div>

          <el-alert v-if="errorMsg" :title="errorMsg" type="error" show-icon :closable="false" class="err" />
        </template>
      </div>

      <div class="input">
        <input ref="fileInput" type="file" accept="image/*" multiple hidden @change="onFileChange" />
        <div v-if="images.length" class="thumbs">
          <div v-for="(img, i) in images" :key="i" class="thumb">
            <img :src="img" alt="待发送的图片" />
            <el-button class="thumb-rm" text size="small" :icon="Close" @click="images.splice(i, 1)" />
          </div>
          <span v-if="activeProvider && activeProvider.vision !== 1" class="thumb-warn">
            当前模型「{{ activeProvider.name }}」未开启图片输入，发送前请在模型管理中勾选“支持图片输入”
          </span>
        </div>
        <el-input
          v-model="input"
          type="textarea"
          :rows="3"
          resize="none"
          :disabled="!compareMode && activeBlocked"
          :placeholder="inputPlaceholder"
          @keydown.enter.exact.prevent="send()"
          @paste="onPaste"
        />
        <div class="input-bar">
          <el-tooltip v-if="!compareMode" content="上传图片（也可以直接粘贴截图）" placement="top">
            <el-button text :icon="Paperclip" :disabled="images.length >= IMAGE_MAX" @click="fileInput?.click()" />
          </el-tooltip>
          <PromptLibrary v-if="!compareMode" @select="(t: string) => (input = t)" />
          <span class="spacer" />
          <span class="hint sp-mono">{{ input.length }} / 8000</span>
          <el-button v-if="streaming || comparing" @click="stop">停止</el-button>
          <el-button
            v-else
            type="primary"
            :icon="Promotion"
            :disabled="(!input.trim() && !images.length) || (!compareMode && activeBlocked)"
            @click="send()"
          >
            {{ compareMode ? '发送对比' : '发送' }}
          </el-button>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.chat {
  display: grid;
  grid-template-columns: 232px 1fr;
  gap: 16px;
  height: 100%;
  min-height: 0;
}
.side {
  display: flex;
  flex-direction: column;
  padding: 12px;
  min-height: 0;
}
.new {
  margin-bottom: 10px;
}
.side-tools {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 4px 6px;
}
.count {
  color: var(--sp-text-2);
}
.conv-search {
  margin-bottom: 6px;
}
.conv-list {
  overflow: auto;
  flex: 1;
  min-height: 0;
}
.conv {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 8px 8px 10px;
  border-radius: 6px;
  cursor: pointer;
  color: var(--sp-text-2);
}
.conv:hover {
  background: var(--sp-fill);
}
.conv.active {
  background: var(--sp-active);
  color: var(--sp-text);
}
.conv-icon {
  flex-shrink: 0;
}
.conv .t {
  flex: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.conv .more {
  display: none;
  align-items: center;
}
.conv:hover .more {
  display: inline-flex;
}
.main {
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  border-bottom: 1px solid var(--sp-border);
}
.title {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.agent-tag {
  margin-left: 6px;
  font-weight: 400;
}
.head-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
}
.agent-select {
  width: 140px;
}
.agent-model {
  color: var(--sp-text-2);
  padding: 0 8px;
}
.compare-label {
  color: var(--sp-text-2);
  font-size: 13px;
}
.opt-quota {
  float: right;
  color: var(--sp-text-2);
  font-size: 12px;
}
.quota {
  margin: 10px 16px 0;
}
.param-row {
  display: flex;
  justify-content: space-between;
  margin-bottom: 4px;
}
.param-hint {
  display: flex;
  justify-content: space-between;
  color: var(--sp-text-2);
  font-size: 12px;
  margin-bottom: 4px;
}
.msgs {
  flex: 1;
  overflow: auto;
  padding: 20px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.empty {
  margin: auto;
  text-align: center;
  color: var(--sp-text-2);
}
.empty-icon {
  font-size: 44px;
  color: var(--sp-accent);
  margin-bottom: 12px;
}
.empty-title {
  font-size: 16px;
  color: var(--sp-text);
  margin-bottom: 6px;
}
.msg {
  display: flex;
  gap: 10px;
}
.msg.user {
  flex-direction: row-reverse;
}
.avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 700;
  background: var(--sp-accent);
  color: #fff;
}
.msg.assistant .avatar {
  background: #1f6f5c;
}
.body {
  max-width: 78%;
  min-width: 0;
}
.msg.user .body {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
}
.bubble {
  padding: 10px 14px;
  border-radius: 10px;
  line-height: 1.65;
  background: var(--sp-fill);
  overflow-wrap: anywhere;
}
.msg.user .bubble {
  background: var(--sp-accent);
  color: #fff;
}
.plain {
  white-space: pre-wrap;
}
.cursor {
  display: inline-block;
  width: 2px;
  height: 1em;
  margin-left: 2px;
  vertical-align: -2px;
  background: var(--sp-accent);
  animation: blink 1s steps(2) infinite;
}
@keyframes blink {
  to {
    opacity: 0;
  }
}
.acts {
  display: flex;
  align-items: center;
  gap: 2px;
  margin-top: 4px;
  opacity: 0.75;
}
.acts .model {
  margin-left: auto;
  color: var(--sp-text-2);
}
.switched {
  margin-top: 4px;
  font-size: 12px;
  color: var(--sp-text-2);
}
.thinking {
  color: var(--sp-text-2);
  font-size: 13px;
  margin-top: 6px;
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
.err {
  margin-top: 8px;
}
.input {
  padding: 12px 16px;
  border-top: 1px solid var(--sp-border);
}
.thumbs {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 8px;
}
.thumb {
  position: relative;
  width: 56px;
  height: 56px;
  border: 1px solid var(--sp-border);
  border-radius: 6px;
  overflow: hidden;
  background: var(--sp-fill);
}
.thumb img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}
.thumb-rm {
  position: absolute;
  top: 0;
  right: 0;
  padding: 2px;
  background: rgba(0, 0, 0, 0.55);
  color: #fff;
}
.thumb-warn {
  font-size: 12px;
  color: var(--el-color-warning);
}
.input-bar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  margin-top: 8px;
}
.hint {
  color: var(--sp-text-2);
}
.spacer {
  flex: 1;
}

/* 模型对比 */
.round {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.q-row {
  display: flex;
  justify-content: flex-end;
}
.q-bubble {
  max-width: 78%;
  padding: 10px 14px;
  border-radius: 10px;
  line-height: 1.65;
  background: var(--sp-accent);
  color: #fff;
  white-space: pre-wrap;
}
.q-rerun {
  color: #fff;
  margin-left: 6px;
}
.c-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 12px;
  align-items: start;
}
.c-card {
  border: 1px solid var(--sp-border);
  border-radius: 10px;
  padding: 12px 14px;
  min-width: 0;
  background: var(--sp-panel-2);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.c-card.bad {
  border-style: dashed;
}
.c-head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.c-head b {
  flex-shrink: 0;
}
.c-model {
  color: var(--sp-text-2);
  font-size: 12px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.c-meta {
  color: var(--sp-text-2);
  font-size: 12px;
}
.c-body {
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.c-foot {
  display: flex;
  justify-content: flex-end;
}

/* Markdown 内容 */
.markdown :deep(p) {
  margin: 0 0 8px;
}
.markdown :deep(p:last-child) {
  margin-bottom: 0;
}
.markdown :deep(pre) {
  background: #0d1117;
  border: 1px solid var(--sp-border);
  border-radius: 8px;
  padding: 12px;
  overflow: auto;
  font-size: 13px;
  margin: 8px 0;
}
.markdown :deep(code:not(.hljs)) {
  background: rgba(127, 127, 127, 0.18);
  padding: 1px 5px;
  border-radius: 4px;
  font-family: 'JetBrains Mono', Consolas, 'Courier New', monospace;
  font-size: 0.92em;
}
.markdown :deep(ul),
.markdown :deep(ol) {
  padding-left: 22px;
  margin: 4px 0 8px;
}
.markdown :deep(table) {
  border-collapse: collapse;
  margin: 8px 0;
}
.markdown :deep(th),
.markdown :deep(td) {
  border: 1px solid var(--sp-border);
  padding: 4px 10px;
}
.markdown :deep(th) {
  background: var(--sp-fill);
}
.markdown :deep(blockquote) {
  margin: 8px 0;
  padding: 4px 12px;
  border-left: 3px solid var(--sp-accent);
  color: var(--sp-text-2);
}
.markdown :deep(a) {
  color: var(--sp-accent);
  text-decoration: underline;
}
.markdown :deep(h1),
.markdown :deep(h2),
.markdown :deep(h3) {
  margin: 12px 0 8px;
  font-size: 1.1em;
}
</style>
