<script setup lang="ts">
import { useRoute } from 'vue-router'
import { usePortalStore } from '@/stores/portal'
import { useTabsStore } from '@/stores/tabs'

/** 站内嵌入应用：每个应用一个常驻 iframe，切换页签不重新加载 */
defineOptions({ name: 'EmbedHost' })

const tabs = useTabsStore()
const portal = usePortalStore()
const route = useRoute()

function openNew(id: number) {
  window.open(portal.appOf(id)?.url, '_blank', 'noopener')
}
function reload(id: number) {
  const f = document.querySelector<HTMLIFrameElement>(`iframe[data-app="${id}"]`)
  if (f) f.src = f.src
}
</script>

<template>
  <div class="embed">
    <div v-if="tabs.embeds.length === 0" class="none">
      <el-empty description="没有打开的应用，请从工作台选择“站内打开”的应用" />
    </div>
    <div
      v-for="id in tabs.embeds"
      v-show="String(route.query.app) === String(id)"
      :key="id"
      class="pane"
    >
      <div class="bar">
        <span class="name">{{ portal.appOf(id)?.name }}</span>
        <span class="url sp-mono">{{ portal.appOf(id)?.url }}</span>
        <el-button text size="small" @click="reload(id)">刷新</el-button>
        <el-button text size="small" @click="openNew(id)">新窗口打开</el-button>
      </div>
      <iframe :data-app="id" :src="portal.appOf(id)?.url" class="frame" sandbox="allow-scripts allow-same-origin allow-forms allow-popups" />
    </div>
  </div>
</template>

<style scoped>
.embed {
  height: 100%;
  min-height: 520px;
}
.none {
  padding-top: 10vh;
}
.pane {
  display: flex;
  flex-direction: column;
  height: 100%;
}
.bar {
  display: flex;
  align-items: center;
  gap: 12px;
  padding-bottom: 8px;
}
.name {
  font-weight: 600;
}
.url {
  flex: 1;
  color: var(--sp-text-2);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.frame {
  flex: 1;
  width: 100%;
  border: 1px solid var(--sp-border);
  border-radius: 8px;
  background: #fff;
}
</style>
