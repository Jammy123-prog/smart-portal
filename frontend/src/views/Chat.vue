<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  ChatDotRound,
  CopyDocument,
  Delete,
  Download,
  MoreFilled,
  Plus,
  Promotion,
  RefreshLeft,
  Search,
} from '@element-plus/icons-vue'
import { marked } from 'marked'
import DOMPurify from 'dompurify'
import hljs from 'highlight.js/lib/common'
import 'highlight.js/styles/atom-one-dark.css'
import {
  chatStreamApi,
  clearConversationsApi,
  conversationsApi,
  deleteConversationApi,
  historyApi,
  providersApi,
  renameConversationApi,
} from '@/api/model'
import type { ChatMessage, Conversation, ModelProvider } from '@/types'
import { useAuthStore } from '@/stores/auth'
import { useRouter } from 'vue-router'
import PromptLibrary from '@/components/PromptLibrary.vue'

defineOptions({ name: 'ChatView' })

const auth = useAuthStore()
const router = useRouter()

marked.setOptions({ breaks: true, gfm: true })
hljs.configure({ ignoreUnescapedHTML: true })

const listEl = ref<HTMLElement | null>(null)
const providers = ref<ModelProvider[]>([])
const providerCode = ref('')
const temperature = ref<number | null>(null)
const conversations = ref<Conversation[]>([])
const search = ref('')
const currentId = ref<number | null>(null)
const messages = ref<ChatMessage[]>([])
const lastElapsed = ref('')
const input = ref('')
const streaming = ref(false)
const errorMsg = ref('')
const generating = ref(false)
let abort: AbortController | null = null

const filteredConversations = computed(() => {
  const kw = search.value.trim().toLowerCase()
  return kw ? conversations.value.filter((c) => c.title.toLowerCase().includes(kw)) : conversations.value
})

const currentTitle = computed(() => conversations.value.find((c) => c.id === currentId.value)?.title ?? '新对话')
const providerName = (code: string) => providers.value.find((p) => p.code === code)?.name ?? code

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
  const content = (text ?? input.value).trim()
  if (!content || streaming.value) return
  if (!providerCode.value) {
    ElMessage.warning('请先在「模型管理」中配置并启用模型供应商')
    return
  }
  input.value = ''
  errorMsg.value = ''
  messages.value.push({ role: 'user', content })
  const reply: ChatMessage = { role: 'assistant', content: '' }
  messages.value.push(reply)
  streaming.value = true
  generating.value = true
  lastElapsed.value = ''
  const started = performance.now()
  abort = new AbortController()
  try {
    await chatStreamApi(
      {
        providerCode: providerCode.value,
        conversationId: currentId.value ?? undefined,
        content,
        temperature: temperature.value ?? undefined,
      },
      (f) => {
        if (f.type === 'delta') {
          generating.value = false
          reply.content += (f.data as { content: string }).content
          scroll()
        } else if (f.type === 'end') {
          const r = f.data as { conversationId: number }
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
    if (reply.content) lastElapsed.value = `${((performance.now() - started) / 1000).toFixed(1)} 秒`
    abort = null
    scroll()
  }
}

function stop() {
  abort?.abort()
}

function onGlobalKey(e: KeyboardEvent) {
  if (e.key === 'Escape' && streaming.value && !(e.target instanceof HTMLTextAreaElement)) stop()
}

onMounted(async () => {
  window.addEventListener('sp-new-chat', newChat)
  window.addEventListener('keydown', onGlobalKey)
  await loadProviders()
  await loadConversations()
})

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
        <el-tooltip content="清空全部会话" placement="top">
          <el-button v-if="conversations.length" text size="small" :icon="Delete" @click="clearAll" />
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
        <span class="title" :title="currentTitle">{{ currentTitle }}</span>
        <div class="head-actions">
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
              <el-button text size="small" @click="temperature = null">恢复供应商默认值</el-button>
            </div>
          </el-popover>
          <el-button text :icon="Download" :disabled="messages.length === 0" @click="exportChat">导出</el-button>
          <el-select v-model="providerCode" placeholder="选择模型" style="width: 220px">
            <el-option v-for="p in providers" :key="p.code" :label="`${p.name} · ${p.modelName}`" :value="p.code" />
          </el-select>
        </div>
      </div>

      <div ref="listEl" class="msgs">
        <div v-if="messages.length === 0" class="empty">
          <div class="empty-icon"><el-icon><ChatDotRound /></el-icon></div>
          <div class="empty-title">{{ providerCode ? `与 ${providerName(providerCode)} 开始对话` : '选择模型后开始对话' }}</div>
          <div class="empty-sub">支持 Markdown 与代码高亮，Enter 发送，Shift + Enter 换行</div>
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
            <div v-if="m.role === 'assistant' && m.content && !(streaming && i === messages.length - 1)" class="acts">
              <el-tooltip content="复制" placement="top">
                <el-button text size="small" :icon="CopyDocument" @click="copy(m.content)" />
              </el-tooltip>
              <el-tooltip v-if="i === messages.length - 1" content="重新生成" placement="top">
                <el-button text size="small" :icon="RefreshLeft" @click="regenerate" />
              </el-tooltip>
              <span v-if="i === messages.length - 1" class="model sp-mono">
                {{ providerName(providerCode) }}<template v-if="lastElapsed"> · 用时 {{ lastElapsed }}</template>
              </span>
            </div>
            <div v-if="generating && i === messages.length - 1" class="thinking">
              <span class="dots"><i></i><i></i><i></i></span> 正在思考…
            </div>
          </div>
        </div>

        <el-alert v-if="errorMsg" :title="errorMsg" type="error" show-icon :closable="false" class="err" />
      </div>

      <div class="input">
        <el-input
          v-model="input"
          type="textarea"
          :rows="3"
          resize="none"
          placeholder="输入消息，Enter 发送，Shift + Enter 换行，Esc 停止生成"
          @keydown.enter.exact.prevent="send()"
        />
        <div class="input-bar">
          <PromptLibrary @select="(t: string) => (input = t)" />
          <span class="spacer" />
          <span class="hint sp-mono">{{ input.length }} / 8000</span>
          <el-button v-if="streaming" @click="stop">停止</el-button>
          <el-button v-else type="primary" :icon="Promotion" :disabled="!input.trim()" @click="send()">发送</el-button>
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
.head-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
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
