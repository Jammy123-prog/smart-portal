<script setup lang="ts">
import { computed, onActivated, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowUp, Grid, MagicStick, Monitor, Star, StarFilled, TopRight, VideoPlay } from '@element-plus/icons-vue'
import IconTile from '@/components/IconTile.vue'
import HealthDot from '@/components/HealthDot.vue'
import WidgetPanel from '@/components/WidgetPanel.vue'
import { useAuthStore } from '@/stores/auth'
import { usePortalStore } from '@/stores/portal'
import { useTabsStore } from '@/stores/tabs'
import { useLaunchStore } from '@/stores/launch'
import { useRouter } from 'vue-router'
import type { Agent, PortalApp } from '@/types'
import { isInternal, openInternal } from '@/utils/app'

defineOptions({ name: 'WorkbenchView' })

const portal = usePortalStore()
const auth = useAuthStore()
const launch = useLaunchStore()
const tabs = useTabsStore()
const router = useRouter()

const FOLD_THRESHOLD = 8
const view = ref<'grid' | 'list'>((localStorage.getItem('sp_view') as 'grid' | 'list') || 'grid')
const category = ref<number | ''>('')
const expanded = ref<Set<number>>(new Set())
const loading = ref(false)
const loadError = ref('')

async function load() {
  loading.value = true
  loadError.value = ''
  try {
    await portal.load()
  } catch {
    loadError.value = '应用数据加载失败，请检查后端服务是否启动'
  } finally {
    loading.value = false
  }
}

function setView(v: 'grid' | 'list') {
  view.value = v
  localStorage.setItem('sp_view', v)
}

const match = (a: PortalApp) =>
  !category.value || a.categoryId === category.value

const groups = computed(() =>
  portal.groups
    .map((g) => ({ ...g, apps: g.apps.filter(match) }))
    .filter((g) => g.apps.length > 0),
)
const favorites = computed(() => portal.favorites.filter(match))
const recent = computed(() =>
  category.value ? portal.recent.filter(match) : portal.recent.filter((a) => !favorites.value.some((f) => f.id === a.id)),
)
const total = computed(() => portal.apps.filter(match).length)

const catName = (id: number) => portal.categories.find((c) => c.id === id)?.name ?? ''

function visible(apps: PortalApp[], id: number) {
  if (expanded.value.has(id) || apps.length <= FOLD_THRESHOLD) return apps
  return apps.slice(0, FOLD_THRESHOLD - 1)
}

function toggle(id: number) {
  const s = new Set(expanded.value)
  if (s.has(id)) s.delete(id)
  else s.add(id)
  expanded.value = s
}

/** 配置了启动方案且服务没有在运行时，卡片上显示「启动」 */
function canLaunch(app: PortalApp) {
  return !!app.launchable && portal.health[app.id]?.state !== 'UP'
}

async function open(app: PortalApp) {
  await portal.recordVisit(app.id)
  if (isInternal(app)) openInternal(router, app)
  else if (app.openMode === 'IFRAME') embed(app)
  else window.open(app.url, '_blank', 'noopener')
}

function embed(app: PortalApp) {
  portal.recordVisit(app.id)
  if (!tabs.embeds.includes(app.id)) tabs.embeds.push(app.id)
  router.push({ name: 'embed', query: { app: app.id } })
}

async function toggleFavorite(app: PortalApp) {
  const on = await portal.toggleFavorite(app.id)
  ElMessage.success(on ? `已将「${app.name}」加入常用` : `已取消常用「${app.name}」`)
}

// ---------- 智能体 ----------
/** 智能体沿用应用图标的显示方式 */
const agentTile = (a: Agent): PortalApp => ({
  id: a.id,
  categoryId: 0,
  name: a.name,
  url: '',
  icon: a.icon,
  iconBg: a.iconBg,
  description: a.description ?? '',
  openMode: 'BLANK',
  sort: 0,
  status: 1,
})

function openAgent(a: Agent) {
  tabs.add({ key: 'chat', path: '/chat', title: 'AI 助手' })
  router.push({ name: 'chat', query: { agent: a.id } })
}

// ---------- 拖拽排序（仅宫格视图，按用户保存） ----------
const dragId = ref<number | null>(null)
type Group = (typeof portal.groups)[number]

function onDrop(g: Group, targetId: number) {
  const from = dragId.value
  dragId.value = null
  if (from === null || from === targetId) return
  const ids = g.apps.map((a) => a.id)
  const fi = ids.indexOf(from)
  const ti = ids.indexOf(targetId)
  if (fi < 0 || ti < 0) return
  ids.splice(fi, 1)
  ids.splice(ti, 0, from)
  portal.saveOrder(ids).catch(() => ElMessage.error('排序保存失败，请检查后端服务'))
}

async function resetOrder(g: Group) {
  await portal.resetOrder(g.id)
  ElMessage.success(`已恢复「${g.name}」的默认顺序`)
}

onMounted(load)
onActivated(() => (portal.loaded ? portal.refreshRecent().catch(() => undefined) : load()))
</script>

<template>
  <div v-loading="loading" class="workbench">
    <div class="head">
      <div class="title">
        <h2>工作台</h2>
        <span class="meta sp-mono">
          {{ groups.length }} 个分组 · {{ total }} 个应用<template v-if="portal.agents.length"> · {{ portal.agents.length }} 个智能体</template>
        </span>
      </div>
      <div class="tools">
        <div class="chips">
          <span class="chip" :class="{ on: category === '' }" @click="category = ''">全部</span>
          <span
            v-for="c in portal.categories.filter((x) => x.status === 1)"
            :key="c.id"
            class="chip"
            :class="{ on: category === c.id }"
            @click="category = category === c.id ? '' : c.id"
          >
            {{ c.name }}
          </span>
        </div>
        <el-radio-group v-model="view" size="small" @change="(v: string | number | boolean | undefined) => setView(v as 'grid' | 'list')">
          <el-radio-button value="grid" title="宫格视图"><el-icon><Grid /></el-icon></el-radio-button>
          <el-radio-button value="list" title="列表视图"><el-icon><Monitor /></el-icon></el-radio-button>
        </el-radio-group>
      </div>
    </div>

    <el-result v-if="loadError" icon="error" title="加载失败" :sub-title="loadError">
      <el-button type="primary" @click="load">重试</el-button>
    </el-result>

    <el-empty v-else-if="!loading && total === 0" description="没有匹配的应用">
      <el-button v-if="auth.isAdmin" type="primary" @click="router.push('/apps')">去添加应用</el-button>
    </el-empty>

    <!-- 小组件：待办、快捷笔记、用量概览 -->
    <WidgetPanel v-if="!loadError" />

    <!-- 智能体 -->
    <section v-if="!category && portal.agents.length" class="group sp-card">
      <div class="group-head">
        <span class="g-title"><el-icon class="agent-icon"><MagicStick /></el-icon>智能体</span>
        <span class="count sp-mono">{{ portal.agents.length }}</span>
        <span class="agent-hint">预设好角色设定的对话入口，点击直接开始</span>
        <el-button v-if="auth.isAdmin" link type="primary" size="small" class="agent-manage" @click="router.push('/models')">
          管理智能体
        </el-button>
      </div>
      <div class="grid" :class="{ list: view === 'list' }">
        <template v-for="a in portal.agents" :key="a.id">
          <div v-if="view === 'grid'" class="card" tabindex="0" role="button" @click="openAgent(a)" @keydown.enter="openAgent(a)">
            <span class="tile-wrap">
              <IconTile :app="agentTile(a)" />
            </span>
            <span class="name">{{ a.name }}</span>
          </div>
          <div v-else class="row" @click="openAgent(a)">
            <IconTile :app="agentTile(a)" :size="32" />
            <span class="r-name">{{ a.name }}</span>
            <span class="r-desc">{{ a.description }}</span>
            <span class="r-cat">智能体</span>
          </div>
        </template>
      </div>
    </section>

    <!-- 我的常用 -->
    <section v-if="!category" class="group sp-card">
      <div class="group-head">
        <span class="g-title"><el-icon class="star"><StarFilled /></el-icon>我的常用</span>
        <span class="count sp-mono">{{ favorites.length }}</span>
      </div>
      <div v-if="favorites.length" class="grid" :class="{ list: view === 'list' }">
        <template v-for="app in favorites" :key="app.id">
          <div v-if="view === 'grid'" class="card" tabindex="0" role="button" @click="open(app)" @keydown.enter="open(app)">
            <span class="tile-wrap">
              <IconTile :app="app" />
              <HealthDot :app-id="app.id" />
            </span>
            <span class="name">{{ app.name }}</span>
            <div class="hover">
              <el-tooltip content="取消常用"><el-button circle size="small" :icon="StarFilled" @click.stop="toggleFavorite(app)" /></el-tooltip>
              <el-tooltip content="站内打开"><el-button circle size="small" :icon="Monitor" @click.stop="embed(app)" /></el-tooltip>
              <el-tooltip v-if="canLaunch(app)" content="一键启动所需服务"><el-button circle size="small" :icon="VideoPlay" @click.stop="launch.open(app)" /></el-tooltip>
            </div>
          </div>
          <div v-else class="row" @click="open(app)">
            <IconTile :app="app" :size="32" />
            <span class="r-name">{{ app.name }}</span>
            <span class="r-desc">{{ app.description }}</span>
            <span class="r-cat">{{ catName(app.categoryId) }}</span>
            <span class="r-acts">
              <el-button link :icon="StarFilled" @click.stop="toggleFavorite(app)" />
              <el-button v-if="!isInternal(app)" link :icon="TopRight" title="新窗口" @click.stop="open({ ...app, openMode: 'BLANK' })" />
              <el-button v-if="app.openMode === 'BLANK'" link :icon="Monitor" title="站内打开" @click.stop="embed(app)" />
              <el-button v-if="canLaunch(app)" link :icon="VideoPlay" title="一键启动" @click.stop="launch.open(app)" />
            </span>
          </div>
        </template>
      </div>
      <div v-else class="hint">在应用卡片上点击 ☆ 即可加入常用，常用应用会固定显示在这里。</div>
    </section>

    <!-- 最近使用：紧凑横向条 -->
    <section v-if="!category && recent.length" class="group sp-card recent">
      <div class="group-head"><span class="g-title">最近使用</span></div>
      <div class="recent-row">
        <div v-for="app in recent" :key="app.id" class="pill" :title="app.description || app.url" @click="open(app)">
          <IconTile :app="app" :size="26" />
          <span class="pill-name">{{ app.name }}</span>
        </div>
      </div>
    </section>

    <!-- 分类 -->
    <section v-for="g in groups" :key="g.id" class="group sp-card">
      <div class="group-head">
        <span class="g-title">{{ g.name }}</span>
        <span class="count sp-mono">{{ g.apps.length }}</span>
        <el-button v-if="view === 'grid'" class="drag-tip" text size="small">拖动图标可调整顺序</el-button>
        <el-button v-if="portal.isCustomized(g.id)" link type="primary" size="small" @click="resetOrder(g)">恢复默认排序</el-button>
      </div>
      <div class="grid" :class="{ list: view === 'list' }">
        <template v-for="app in visible(g.apps, g.id)" :key="app.id">
          <div
            v-if="view === 'grid'"
            class="card"
            :class="{ dragging: dragId === app.id }"
            tabindex="0"
            role="button"
            draggable="true"
            @click="open(app)"
            @keydown.enter="open(app)"
            @dragstart="dragId = app.id"
            @dragover.prevent
            @drop.prevent="onDrop(g, app.id)"
            @dragend="dragId = null"
          >
            <span class="tile-wrap">
              <IconTile :app="app" />
              <HealthDot :app-id="app.id" />
            </span>
            <span class="name">{{ app.name }}</span>
            <div class="hover">
              <el-tooltip :content="portal.favoriteIds.includes(app.id) ? '取消常用' : '设为常用'">
                <el-button circle size="small" :icon="portal.favoriteIds.includes(app.id) ? StarFilled : Star" @click.stop="toggleFavorite(app)" />
              </el-tooltip>
              <el-tooltip v-if="app.openMode === 'IFRAME'" content="新窗口打开">
                <el-button circle size="small" :icon="TopRight" @click.stop="open({ ...app, openMode: 'BLANK' })" />
              </el-tooltip>
              <el-tooltip v-else-if="app.openMode === 'BLANK'" content="站内打开">
                <el-button circle size="small" :icon="Monitor" @click.stop="embed(app)" />
              </el-tooltip>
              <el-tooltip v-if="canLaunch(app)" content="一键启动所需服务">
                <el-button circle size="small" :icon="VideoPlay" @click.stop="launch.open(app)" />
              </el-tooltip>
            </div>
          </div>
          <div v-else class="row" @click="open(app)">
            <span class="tile-wrap">
              <IconTile :app="app" :size="32" />
              <HealthDot :app-id="app.id" :small="true" />
            </span>
            <span class="r-name">{{ app.name }}</span>
            <span class="r-desc">{{ app.description }}</span>
            <span class="r-cat">{{ catName(app.categoryId) }}</span>
            <span class="r-acts">
              <el-button link :icon="portal.favoriteIds.includes(app.id) ? StarFilled : Star" @click.stop="toggleFavorite(app)" />
              <el-button v-if="app.openMode === 'BLANK'" link :icon="Monitor" title="站内打开" @click.stop="embed(app)" />
              <el-button v-if="canLaunch(app)" link :icon="VideoPlay" title="一键启动" @click.stop="launch.open(app)" />
            </span>
          </div>
        </template>
        <div
          v-if="view === 'grid' && g.apps.length > FOLD_THRESHOLD"
          class="card more"
          @click="toggle(g.id)"
        >
          <div class="more-tile">
            <el-icon v-if="expanded.has(g.id)"><ArrowUp /></el-icon>
            <span v-else>+{{ g.apps.length - (FOLD_THRESHOLD - 1) }}</span>
          </div>
          <span class="name">{{ expanded.has(g.id) ? '收起' : '展开全部' }}</span>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.workbench {
  max-width: 1400px;
}
.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 18px;
}
.title {
  display: flex;
  align-items: baseline;
  gap: 14px;
}
.title h2 {
  margin: 0;
  font-size: 18px;
}
.meta {
  color: var(--sp-text-2);
}
.tools {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.chips {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}
.chip {
  padding: 4px 12px;
  border-radius: 14px;
  border: 1px solid var(--sp-border);
  font-size: 12px;
  color: var(--sp-text-2);
  cursor: pointer;
  white-space: nowrap;
}
.chip:hover {
  color: var(--sp-text);
  border-color: var(--sp-text-3);
}
.chip.on {
  color: var(--sp-accent);
  border-color: var(--sp-accent);
  background: var(--sp-accent-soft);
}
.group {
  padding: 16px 20px 8px;
  margin-bottom: 16px;
}
.group-head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 8px;
}
.g-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
}
.star {
  color: #f5b942;
}
.agent-icon {
  color: #8a5cd6;
}
.agent-hint {
  color: var(--sp-text-2);
  font-size: 12px;
  font-weight: 400;
}
.agent-manage {
  margin-left: auto;
}
.count {
  color: var(--sp-text-2);
  padding: 1px 8px;
  border: 1px solid var(--sp-border);
  border-radius: 10px;
}
.grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, 112px);
  justify-content: start;
  gap: 6px;
}
.grid.list {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.card {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 14px 6px;
  border-radius: 10px;
  cursor: pointer;
  transition: background 0.15s, transform 0.15s;
  min-width: 0;
}
.card:hover,
.card:focus-visible {
  background: var(--sp-hover);
  transform: translateY(-2px);
  outline: none;
}
.card:focus-visible .hover {
  opacity: 1;
}
.name {
  font-size: 13px;
  text-align: center;
  line-height: 1.3;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  max-width: 100%;
}
.hover {
  position: absolute;
  top: 6px;
  right: 6px;
  display: flex;
  gap: 4px;
  opacity: 0;
  transition: opacity 0.15s;
}
.card:hover .hover {
  opacity: 1;
}
.hover :deep(.el-button) {
  background: var(--sp-panel-2);
  border-color: var(--sp-border);
}
.more {
  color: var(--sp-text-2);
}
.tile-wrap {
  position: relative;
  display: inline-flex;
  line-height: 0;
}
.card.dragging {
  opacity: 0.4;
}
.card[draggable='true'] {
  -webkit-user-drag: element;
}
.drag-tip {
  color: var(--sp-text-3, var(--sp-text-2));
  font-size: 12px;
  padding: 0 6px;
  opacity: 0;
  transition: opacity 0.15s;
}
.group:hover .drag-tip {
  opacity: 0.9;
}
.more-tile {
  width: 56px;
  height: 56px;
  border-radius: 22%;
  background: var(--sp-fill);
  display: flex;
  align-items: center;
  justify-content: center;
  font-weight: 700;
}
.row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 10px;
  border-radius: 8px;
  cursor: pointer;
}
.row:hover {
  background: var(--sp-hover);
}
.r-name {
  font-weight: 600;
  white-space: nowrap;
}
.r-desc {
  flex: 1;
  color: var(--sp-text-2);
  font-size: 13px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.r-cat {
  color: var(--sp-text-2);
  font-size: 12px;
  border: 1px solid var(--sp-border);
  border-radius: 10px;
  padding: 1px 8px;
}
.r-acts {
  display: flex;
  gap: 0;
}
.recent {
  padding-bottom: 12px;
}
.recent-row {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.pill {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 12px 4px 6px;
  border-radius: 18px;
  border: 1px solid var(--sp-border);
  cursor: pointer;
  font-size: 13px;
  transition: border-color 0.15s, background 0.15s;
}
.pill:hover {
  border-color: var(--sp-accent);
  background: var(--sp-accent-soft);
}
.pill-name {
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.hint {
  color: var(--sp-text-2);
  font-size: 13px;
  padding: 18px 4px 20px;
}
</style>
