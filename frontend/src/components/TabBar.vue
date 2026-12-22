<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowDown, Close } from '@element-plus/icons-vue'
import { useTabsStore } from '@/stores/tabs'

const tabs = useTabsStore()
const route = useRoute()
const router = useRouter()

const currentKey = computed(() => (route.name === 'embed' ? `embed-${route.query.app}` : String(route.name)))

function go(path: string) {
  if (route.fullPath !== path) router.push(path)
}

function close(key: string, ev: Event) {
  ev.stopPropagation()
  const next = tabs.close(key)
  if (next && currentKey.value === key) router.push(next)
}
</script>

<template>
  <div v-if="tabs.tabs.length" class="tabbar">
    <div
      v-for="t in tabs.tabs"
      :key="t.key"
      class="tab"
      :class="{ active: t.key === currentKey, home: t.key === 'workbench' }"
      @click="go(t.path)"
      @auxclick="(e: MouseEvent) => e.button === 1 && close(t.key, e)"
    >
      <span class="dot-mark"></span>
      <span class="label">{{ t.title }}</span>
      <el-icon v-if="t.key !== 'workbench'" class="close" @click="close(t.key, $event)"><Close /></el-icon>
    </div>
    <el-dropdown v-if="tabs.tabs.length > 1" trigger="click" class="more">
      <span class="more-btn"><el-icon><ArrowDown /></el-icon></span>
      <template #dropdown>
        <el-dropdown-menu>
          <el-dropdown-item @click="tabs.closeOthers(currentKey)">关闭其他页签</el-dropdown-item>
        </el-dropdown-menu>
      </template>
    </el-dropdown>
  </div>
</template>

<style scoped>
.tabbar {
  display: flex;
  align-items: center;
  height: 36px;
  padding: 0 12px;
  gap: 4px;
  background: var(--sp-header);
  border-bottom: 1px solid var(--sp-border);
  overflow-x: auto;
  flex-shrink: 0;
}
.tab {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 26px;
  padding: 0 8px 0 10px;
  border-radius: 6px;
  font-size: 12px;
  color: var(--sp-text-2);
  cursor: pointer;
  white-space: nowrap;
  border: 1px solid transparent;
}
.tab:hover {
  color: var(--sp-text);
}
.tab.active {
  color: var(--sp-text);
  background: var(--sp-active);
  border-color: var(--sp-border);
}
.dot-mark {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--sp-text-3);
}
.tab.active .dot-mark {
  background: var(--sp-accent);
}
.close {
  border-radius: 4px;
  font-size: 12px;
  padding: 2px;
}
.close:hover {
  background: var(--sp-fill);
  color: var(--sp-text);
}
.more {
  margin-left: auto;
  flex-shrink: 0;
}
.more-btn {
  display: inline-flex;
  padding: 4px;
  cursor: pointer;
  color: var(--sp-text-2);
}
</style>
