<script setup lang="ts">
import { computed, nextTick, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Refresh, SwitchButton, VideoPlay } from '@element-plus/icons-vue'
import { useLaunchStore } from '@/stores/launch'
import { usePortalStore } from '@/stores/portal'
import { isInternal, openInternal } from '@/utils/app'
import type { LaunchServiceStatus } from '@/types'

const launch = useLaunchStore()
const portal = usePortalStore()
const router = useRouter()

const STATE: Record<string, { text: string; type: 'success' | 'warning' | 'danger' | 'info' }> = {
  RUNNING: { text: '运行中', type: 'success' },
  STARTING: { text: '启动中', type: 'warning' },
  FAILED: { text: '失败', type: 'danger' },
  STOPPED: { text: '未运行', type: 'info' },
}
const RUN: Record<string, string> = { IDLE: '', STARTING: '正在启动', STOPPING: '正在停止' }

function stateOf(s: LaunchServiceStatus) {
  return STATE[s.state] ?? { text: s.state, type: 'info' as const }
}

const app = computed(() => launch.app)
const status = computed(() => launch.status)
const title = computed(() => (app.value ? `启动「${app.value.name}」` : '启动应用'))
const starting = computed(() => status.value?.run !== 'IDLE')
/** 有门户托管的进程在运行时才能停止 */
const canStop = computed(() => (status.value?.services ?? []).some((s) => s.pid !== null))

// 失败的服务默认展开日志
const openLogs = ref<string[]>([])
watch(status, (s) => {
  const failed = (s?.services ?? []).filter((x) => x.state === 'FAILED' && x.log.length > 0).map((x) => x.name)
  openLogs.value = [...new Set([...openLogs.value, ...failed])]
})

const body = ref<HTMLElement>()
async function scrollToBottom() {
  await nextTick()
  if (body.value) body.value.scrollTop = body.value.scrollHeight
}
watch(() => status.value?.run, scrollToBottom)

function openApp() {
  const a = app.value
  if (!a) return
  portal.recordVisit(a.id)
  portal.checkHealth([a.id]).catch(() => undefined)
  if (isInternal(a)) {
    openInternal(router, a)
    launch.close()
  } else if (a.openMode === 'IFRAME') {
    router.push({ name: 'embed', params: { id: a.id } })
    launch.close()
  } else {
    window.open(a.url, '_blank', 'noopener')
  }
}
</script>

<template>
  <el-dialog
    :model-value="launch.visible"
    :title="title"
    width="720px"
    :close-on-click-modal="false"
    append-to-body
    @update:model-value="(v: boolean) => !v && launch.close()"
    @closed="launch.close()"
  >
    <div ref="body" class="launch-body">
      <el-alert v-if="launch.error" type="error" :closable="false" show-icon :title="launch.error" />
      <el-alert
        v-else-if="status && !status.configured"
        type="warning"
        :closable="false"
        show-icon
        title="这个应用还没有配置启动方案"
        description="请管理员在「应用管理」中为它添加启动方案。"
      />

      <template v-if="status?.configured">
        <div class="summary">
          <span class="state" :class="{ busy: starting }">{{ RUN[status.run] || status.message || '等待操作' }}</span>
          <span v-if="starting && status.message" class="msg">{{ status.message }}</span>
        </div>

        <div v-for="s in status.services" :key="s.name" class="svc" :class="s.state.toLowerCase()">
          <div class="svc-head">
            <span class="svc-name">{{ s.name }}</span>
            <el-tag size="small" :type="stateOf(s).type" effect="dark" round>{{ stateOf(s).text }}</el-tag>
            <span class="svc-msg">{{ s.message }}</span>
            <span v-if="s.pid" class="pid sp-mono">PID {{ s.pid }}</span>
          </div>
          <el-collapse v-if="s.log.length" v-model="openLogs" class="log-wrap">
            <el-collapse-item :name="s.name" :title="`日志（最近 ${s.log.length} 行）`">
              <pre class="log">{{ s.log.join('\n') }}</pre>
            </el-collapse-item>
          </el-collapse>
        </div>

        <div v-for="t in status.tasks" :key="t.dir" class="svc task">
          <div class="svc-head">
            <span class="svc-name">安装依赖</span>
            <el-tag size="small" :type="t.running ? 'warning' : t.exitCode === 0 ? 'success' : 'danger'" effect="dark" round>
              {{ t.running ? '进行中' : t.exitCode === 0 ? '已完成' : '失败' }}
            </el-tag>
            <span class="svc-msg sp-mono">{{ t.dir }}</span>
          </div>
          <pre v-if="t.log.length" class="log">{{ t.log.slice(-12).join('\n') }}</pre>
        </div>
      </template>
      <div v-else-if="launch.working" class="loading">正在获取启动状态…</div>
    </div>

    <template #footer>
      <el-button v-if="status?.configured && !launch.working" text :icon="Refresh" @click="launch.refresh">刷新</el-button>
      <el-button v-if="canStop && !starting" text :icon="SwitchButton" @click="launch.stop">停止服务</el-button>
      <el-button v-if="status?.configured && !status.ready && !starting" text :icon="VideoPlay" @click="launch.start">
        {{ status.services.some((s) => s.pid !== null) ? '继续启动' : '重新启动' }}
      </el-button>
      <el-button type="primary" :disabled="!status?.ready" @click="openApp">打开应用</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.launch-body {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 60vh;
  overflow: auto;
}
.summary {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}
.state {
  color: var(--el-color-primary);
  font-weight: 600;
}
.state.busy::after {
  content: '';
  display: inline-block;
  width: 6px;
  height: 6px;
  margin-left: 6px;
  border-radius: 50%;
  background: currentColor;
  animation: blink 1s infinite;
}
@keyframes blink {
  50% {
    opacity: 0.2;
  }
}
.msg,
.svc-msg {
  color: var(--el-text-color-secondary);
}
.svc {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 10px 12px;
}
.svc.failed {
  border-color: var(--el-color-danger-light-5);
}
.svc-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
}
.svc-name {
  font-weight: 600;
}
.svc-msg {
  flex: 1;
  min-width: 120px;
}
.pid {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
.log-wrap {
  border: none;
  margin-top: 6px;
}
.log {
  margin: 6px 0 0;
  padding: 8px 10px;
  max-height: 220px;
  overflow: auto;
  border-radius: 6px;
  background: var(--el-fill-color-dark);
  color: var(--el-text-color-regular);
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}
.loading {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
</style>
