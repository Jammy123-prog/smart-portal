<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import * as echarts from 'echarts'
import { usePortalStore } from '@/stores/portal'
import { providersApi, usageStatsApi } from '@/api/model'
import { topAppsApi } from '@/api/portal'
import IconTile from '@/components/IconTile.vue'
import ActivityHeatmap from '@/components/ActivityHeatmap.vue'
import type { TopApp, UsageStats } from '@/types'

defineOptions({ name: 'DashboardView' })

const portal = usePortalStore()
const stats = ref<UsageStats | null>(null)
const top = ref<TopApp[]>([])
const days = ref(7)
const loading = ref(false)
const trendEl = ref<HTMLElement | null>(null)
const providerEl = ref<HTMLElement | null>(null)
let trend: echarts.ECharts | null = null
let provider: echarts.ECharts | null = null

const enabledApps = computed(() => portal.apps.length)
const enabledProviders = computed(() => providersCount.value)
const providersCount = ref(0)
const overview = computed(() => stats.value?.overview)

const money = (n: number | null | undefined) => (n ? String(parseFloat(n.toFixed(4))) : '0')

async function load() {
  loading.value = true
  try {
    const [s, t] = await Promise.all([usageStatsApi(days.value), topAppsApi(), portal.load()])
    stats.value = s
    top.value = t
    providersCount.value = (await providersApi()).filter((x) => x.enabled === 1).length
    render()
  } finally {
    loading.value = false
  }
}

const hasProviderData = computed(() => (stats.value?.byProvider.length ?? 0) > 0)

function render() {
  if (!trendEl.value || !providerEl.value) return
  if (!stats.value) return
  const s = stats.value
  const axis = { axisLine: { lineStyle: { color: '#555d67' } }, axisLabel: { color: '#9aa3ad' } }
  trend?.dispose()
  provider?.dispose()
  trend = echarts.init(trendEl.value)
  trend.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['调用次数', '成功次数'], textStyle: { color: '#9aa3ad' }, top: 0 },
    grid: { left: 40, right: 40, top: 40, bottom: 28 },
    xAxis: { type: 'category', data: s.byDay.map((d) => d.date), ...axis },
    yAxis: [
      { type: 'value', splitLine: { lineStyle: { color: '#262a32' } }, axisLabel: { color: '#9aa3ad' } },
      { type: 'value', name: 'token', splitLine: { show: false }, axisLabel: { color: '#9aa3ad' } },
    ],
    series: [
      { name: '调用次数', type: 'bar', data: s.byDay.map((d) => d.calls), barMaxWidth: 26, itemStyle: { color: '#2f7cf6', borderRadius: [4, 4, 0, 0] } },
      { name: '成功次数', type: 'bar', data: s.byDay.map((d) => d.success), barMaxWidth: 26, itemStyle: { color: '#36cfc9', borderRadius: [4, 4, 0, 0] } },
      { name: 'token', type: 'line', yAxisIndex: 1, smooth: true, data: s.byDay.map((d) => d.tokens), itemStyle: { color: '#f5b942' } },
    ],
  })
  if (!hasProviderData.value || !providerEl.value) return
  provider = echarts.init(providerEl.value)
  provider.setOption({
    tooltip: { trigger: 'item' },
    legend: { bottom: 0, textStyle: { color: '#9aa3ad' } },
    series: [
      {
        type: 'pie',
        radius: ['45%', '70%'],
        center: ['50%', '45%'],
        label: { show: false },
        data: s.byProvider.map((p) => ({ name: p.code, value: p.calls })),
      },
    ],
  })
}

function resize() {
  trend?.resize()
  provider?.resize()
}

onMounted(() => {
  load()
  window.addEventListener('resize', resize)
})
onUnmounted(() => {
  window.removeEventListener('resize', resize)
  trend?.dispose()
  provider?.dispose()
})
</script>

<template>
  <div v-loading="loading" class="dash">
    <div class="sp-toolbar">
      <h2>数据看板</h2>
      <span class="spacer" />
      <el-radio-group v-model="days" size="small" @change="load">
        <el-radio-button :value="7">近 7 天</el-radio-button>
        <el-radio-button :value="30">近 30 天</el-radio-button>
      </el-radio-group>
    </div>

    <ActivityHeatmap />

    <div class="sp-stats">
      <div class="sp-stat sp-card">
        <div class="label">应用 / 分类</div>
        <div class="value">{{ enabledApps }}<small>个应用</small></div>
        <div class="sub">{{ portal.categories.length }} 个分类</div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">启用中的模型供应商</div>
        <div class="value">{{ enabledProviders }}</div>
        <div class="sub">在「模型管理」中接入</div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">近 {{ days }} 天模型调用</div>
        <div class="value">{{ overview?.calls ?? 0 }}<small>次</small></div>
        <div class="sub">累计 {{ stats?.totalCalls ?? 0 }} 次 · 平均耗时 {{ overview?.avgCostMs ?? 0 }} ms</div>
      </div>
      <div class="sp-stat sp-card">
        <div class="label">调用成功率</div>
        <div class="value" :class="{ bad: (overview?.successRate ?? 100) < 90 }">{{ overview?.successRate ?? 0 }}<small>%</small></div>
        <div class="sub">消耗 {{ overview?.tokens ?? 0 }} token · 估算费用 ¥{{ money(overview?.cost) }}</div>
      </div>
    </div>

    <div class="charts">
      <div class="sp-card chart">
        <div class="chart-title">调用趋势</div>
        <div ref="trendEl" class="canvas"></div>
      </div>
      <div class="sp-card chart">
        <div class="chart-title">供应商分布</div>
        <div v-show="hasProviderData" ref="providerEl" class="canvas"></div>
        <el-empty v-if="!hasProviderData" :image-size="80" description="暂无模型调用" class="canvas-empty" />
      </div>
    </div>

    <div v-if="stats?.byProvider.length" class="sp-card rank">
      <div class="chart-title">各模型用量（近 {{ days }} 天）</div>
      <el-table :data="stats.byProvider" size="small">
        <el-table-column prop="code" label="模型" min-width="140" class-name="sp-mono" />
        <el-table-column prop="calls" label="调用次数" width="110" />
        <el-table-column label="成功率" width="100">
          <template #default="{ row }">{{ row.calls ? Math.round((row.success * 100) / row.calls) : 0 }}%</template>
        </el-table-column>
        <el-table-column prop="tokens" label="token" width="120" />
        <el-table-column label="平均耗时" width="120">
          <template #default="{ row }">{{ row.avgCostMs }} ms</template>
        </el-table-column>
        <el-table-column label="费用" width="120">
          <template #default="{ row }">¥{{ money(row.cost) }}</template>
        </el-table-column>
      </el-table>
    </div>

    <div class="sp-card rank">
      <div class="chart-title">热门应用 Top 10（近 30 天）</div>
      <el-empty v-if="top.length === 0" :image-size="60" description="暂无访问记录" />
      <div v-for="(a, i) in top" :key="a.id" class="rank-row">
        <span class="rank-no" :class="{ top: i < 3 }">{{ i + 1 }}</span>
        <IconTile :app="a" :size="28" />
        <span class="rank-name">{{ a.name }}</span>
        <span class="rank-bar"><i :style="{ width: `${(a.visits / top[0].visits) * 100}%` }"></i></span>
        <span class="rank-visits sp-mono">{{ a.visits }} 次</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.dash {
  max-width: 1400px;
}
.dash h2 {
  margin: 0;
  font-size: 18px;
}
.value.bad {
  color: #e6a23c;
}
.charts {
  display: grid;
  grid-template-columns: 2fr 1fr;
  gap: 16px;
  margin-bottom: 16px;
}
.chart {
  padding: 14px 16px;
}
.canvas-empty {
  height: 300px;
  padding-top: 60px;
}
.chart-title {
  font-weight: 600;
  margin-bottom: 4px;
}
.canvas {
  height: 300px;
}
.rank {
  padding: 14px 16px;
}
.rank-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 6px 0;
}
.rank-no {
  width: 22px;
  text-align: center;
  color: var(--sp-text-2);
  font-weight: 700;
}
.rank-no.top {
  color: #f5b942;
}
.rank-name {
  width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.rank-bar {
  flex: 1;
  height: 8px;
  border-radius: 4px;
  background: var(--sp-fill);
  overflow: hidden;
}
.rank-bar i {
  display: block;
  height: 100%;
  background: linear-gradient(90deg, #2f7cf6, #6aa9ff);
  border-radius: 4px;
}
.rank-visits {
  width: 64px;
  text-align: right;
  color: var(--sp-text-2);
}
@media (max-width: 960px) {
  .charts {
    grid-template-columns: 1fr;
  }
}
</style>
