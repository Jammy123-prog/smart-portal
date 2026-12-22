<script setup lang="ts">
import { computed } from 'vue'
import type { PortalApp } from '@/types'

const props = defineProps<{ app: PortalApp; size?: number }>()

const px = computed(() => `${props.size ?? 56}px`)

const letter = computed(() => (props.app.name || '?').slice(0, 1))
const bg = computed(() => props.app.iconBg || '#2f7cf6')
</script>

<template>
  <div
    class="tile"
    :style="{ width: px, height: px, background: app.icon ? 'transparent' : bg }"
  >
    <img v-if="app.icon" :src="app.icon" :alt="app.name" loading="lazy" />
    <span v-else>{{ letter }}</span>
  </div>
</template>

<style scoped>
.tile {
  border-radius: 22%;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  flex-shrink: 0;
  color: #fff;
  font-weight: 700;
  font-size: 22px;
  user-select: none;
}
.tile img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}
</style>
