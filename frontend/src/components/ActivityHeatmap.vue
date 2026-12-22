<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { activityApi } from '@/api/portal'
import type { Activity } from '@/types'

/** 个人活跃热力图：近 12 周每天打开应用与对话的次数，一列一周，一行一个星期几 */
const activity = ref<Activity | null>(null)

onMounted(async () => {
  activity.value = await activityApi(12).catch(() => null)
})

const WEEKDAY_LABELS = ['', '一', '', '三', '', '五', '']

interface Cell {
  date: string
  label: string
  total: number
  level: number
}

const cells = computed<Cell[]>(() => {
  const a = activity.value
  if (!a) return []
  const byDate = new Map(a.days.map((d) => [d.date, d] as const))
  const out: Cell[] = []
  const start = new Date(`${a.startDate}T00:00:00`)
  for (let i = 0; i < a.weeks * 7; i++) {
    const d = new Date(start)
    d.setDate(start.getDate() + i)
    const iso = isoOf(d)
    const day = byDate.get(iso)
    out.push({
      date: iso,
      label: `${iso}：打开应用 ${day?.opens ?? 0} 次，对话 ${day?.chats ?? 0} 次`,
      total: (day?.opens ?? 0) + (day?.chats ?? 0),
      level: levelOf(day?.opens ?? 0, day?.chats ?? 0),
    })
  }
  return out
})

/** 每列（每周）开头一天的日期，用于标注月份 */
const months = computed(() => {
  const a = activity.value
  if (!a) return []
  const start = new Date(`${a.startDate}T00:00:00`)
  const out: { col: number; text: string }[] = []
  let last = -1
  for (let c = 0; c < a.weeks; c++) {
    const d = new Date(start)
    d.setDate(start.getDate() + c * 7)
    if (d.getMonth() !== last) {
      out.push({ col: c, text: `${d.getMonth() + 1}月` })
      last = d.getMonth()
    }
  }
  // 第一列和第二列落在同一个月时，只保留第二列的标注，避免挤在一起
  return out.filter((_, i) => i !== 0 || out.length < 2 || out[1].col > 1)
})

function levelOf(opens: number, chats: number) {
  const n = opens + chats
  if (n === 0) return 0
  if (n === 1) return 1
  if (n <= 3) return 2
  if (n <= 6) return 3
  return 4
}

function isoOf(d: Date) {
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}
</script>

<template>
  <div class="sp-card heat">
    <div class="heat-head">
      <div>
        <div class="chart-title">我的活跃度</div>
        <div v-if="activity" class="heat-sub">
          近 {{ activity.weeks }} 周共 {{ activity.total }} 次 · 活跃 {{ activity.activeDays }} 天 ·
          <b :class="{ hot: activity.streak >= 3 }">连续 {{ activity.streak }} 天</b>
        </div>
        <div v-else class="heat-sub">暂无活跃记录</div>
      </div>
      <span class="spacer" />
      <span class="legend">
        少
        <i v-for="l in 5" :key="l" class="cell" :class="'lv-' + (l - 1)" />
        多
      </span>
    </div>

    <div class="scroll">
      <div class="grid" :style="{ gridTemplateColumns: `repeat(${activity?.weeks ?? 12}, 13px)` }">
        <div v-for="m in months" :key="m.col" class="month" :style="{ gridColumn: m.col + 1 }">{{ m.text }}</div>
        <div v-for="i in 7" :key="'w' + i" class="weekday" :style="{ gridRow: i + 1 }">
          {{ WEEKDAY_LABELS[i - 1] }}
        </div>
        <div
          v-for="(c, i) in cells"
          :key="c.date"
          class="cell"
          :class="'lv-' + c.level"
          :style="{ gridColumn: Math.floor(i / 7) + 2, gridRow: (i % 7) + 2 }"
          :title="c.label"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.heat {
  padding: 14px 16px;
  margin-bottom: 16px;
}
.heat-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  margin-bottom: 10px;
}
.heat-sub {
  font-size: 12px;
  color: var(--sp-text-2);
  margin-top: 2px;
}
.chart-title {
  font-weight: 600;
}
.heat-sub b.hot {
  color: var(--sp-accent);
}
.spacer {
  flex: 1;
}
.legend {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  font-size: 12px;
  color: var(--sp-text-2);
}
.scroll {
  overflow-x: auto;
  padding-bottom: 4px;
}
/* 第一行月份、第一列星期几；其余为日期格子，按列排布（一列一周） */
.grid {
  display: grid;
  grid-template-rows: 16px repeat(7, 13px);
  gap: 3px;
  width: max-content;
}
.month {
  font-size: 11px;
  color: var(--sp-text-2);
  line-height: 16px;
  white-space: nowrap;
}
.weekday {
  font-size: 11px;
  color: var(--sp-text-3);
  line-height: 13px;
}
.cell {
  width: 13px;
  height: 13px;
  border-radius: 3px;
  background: var(--sp-fill);
}
.lv-1 {
  background: color-mix(in srgb, var(--sp-accent) 35%, transparent);
}
.lv-2 {
  background: color-mix(in srgb, var(--sp-accent) 60%, transparent);
}
.lv-3 {
  background: color-mix(in srgb, var(--sp-accent) 82%, transparent);
}
.lv-4 {
  background: var(--sp-accent);
}
</style>
