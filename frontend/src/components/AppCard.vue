<script setup lang="ts">
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import type { PortalApp } from '@/types'
import IconTile from './IconTile.vue'
import { isInternal, openInternal } from '@/utils/app'

const props = defineProps<{ app: PortalApp }>()
const router = useRouter()

function open() {
  if (isInternal(props.app)) openInternal(router, props.app)
  else if (props.app.openMode === 'IFRAME') {
    router.push({ name: 'embed', params: { id: props.app.id } })
  } else {
    window.open(props.app.url, '_blank', 'noopener')
  }
}
const tip = computed(() => props.app.description || props.app.url)
</script>

<template>
  <div class="app-card" :title="tip" @click="open">
    <IconTile :app="app" />
    <span class="name">{{ app.name }}</span>
  </div>
</template>

<style scoped>
.app-card {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
  padding: 14px 6px;
  border-radius: 10px;
  cursor: pointer;
  transition: background 0.15s;
  min-width: 0;
}
.app-card:hover {
  background: rgba(255, 255, 255, 0.05);
}
.name {
  font-size: 13px;
  color: var(--sp-text);
  text-align: center;
  line-height: 1.3;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
</style>
