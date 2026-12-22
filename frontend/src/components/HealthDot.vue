<script setup lang="ts">
import { computed } from 'vue'
import { usePortalStore } from '@/stores/portal'

const props = defineProps<{ appId: number; small?: boolean }>()
const portal = usePortalStore()

const h = computed(() => portal.health[props.appId])

const tip = computed(() => {
  const s = h.value
  if (!s) return ''
  const head = s.state === 'UP' ? '访问正常' : s.state === 'DOWN' ? '无法访问' : '未检测'
  return [head, s.code ? `HTTP ${s.code}` : '', s.message ?? '', `${s.costMs}ms`, s.time].filter(Boolean).join(' · ')
})
</script>

<template>
  <span v-if="h" class="dot" :class="[h.state.toLowerCase(), { small }]" :title="tip" />
</template>

<style scoped>
.dot {
  position: absolute;
  right: -3px;
  bottom: -3px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  border: 2px solid var(--sp-panel);
  box-sizing: content-box;
}
.dot.small {
  width: 8px;
  height: 8px;
  right: -2px;
  bottom: -2px;
  border-width: 1.5px;
}
.dot.up {
  background: #34c759;
}
.dot.down {
  background: #ff453a;
}
.dot.unknown {
  background: #98989d;
}
</style>
