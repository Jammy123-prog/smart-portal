<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowDown, ArrowUp, Delete, FolderOpened, Plus, Upload } from '@element-plus/icons-vue'
import {
  analyzeLaunchApi,
  installLaunchDepsApi,
  launchConfigApi,
  saveLaunchConfigApi,
} from '@/api/portal'
import type { LaunchService, PortalApp, ProjectDraft } from '@/types'

const props = defineProps<{ app: PortalApp | null }>()
const emit = defineEmits<{ (e: 'saved'): void; (e: 'close'): void }>()

const visible = computed({
  get: () => props.app !== null,
  set: (v: boolean) => {
    if (!v) emit('close')
  },
})

const KIND: Record<string, string> = {
  node: 'Node.js 项目',
  java: 'Java 项目',
  python: 'Python 项目',
  script: '启动脚本',
  docker: 'Docker Compose',
  unknown: '未识别',
}
const DEP_STATE = (d: ProjectDraft['dependsOn'][number]) =>
  d.listening ? '已在运行' : d.local ? '未启动' : '远程地址'

const services = ref<LaunchService[]>([])
const loading = ref(false)
const saving = ref(false)

// 本机项目分析
const dir = ref('')
const analyzing = ref(false)
const draft = ref<ProjectDraft | null>(null)
const installing = ref(false)

async function load() {
  if (!props.app) return
  loading.value = true
  dir.value = ''
  draft.value = null
  try {
    services.value = (await launchConfigApi(props.app.id)).services ?? []
  } catch {
    services.value = []
  } finally {
    loading.value = false
  }
}
watch(() => props.app?.id, load)

function blank(name = ''): LaunchService {
  return { name, dir: '', command: '', env: {}, healthUrl: '', port: null, waitSeconds: 40, required: true }
}

async function analyze() {
  if (!dir.value.trim()) {
    ElMessage.warning('请填写本机项目目录')
    return
  }
  analyzing.value = true
  try {
    draft.value = await analyzeLaunchApi(dir.value.trim())
  } catch {
    /* 请求层已提示错误 */
  } finally {
    analyzing.value = false
  }
}

async function install() {
  if (!draft.value) return
  installing.value = true
  try {
    await installLaunchDepsApi(draft.value.dir)
    ElMessage.success('已开始安装依赖，可在启动面板中查看进度')
  } catch {
    /* 请求层已提示错误 */
  } finally {
    installing.value = false
  }
}

function addDraft() {
  const d = draft.value
  if (!d) return
  if (services.value.some((s) => s.dir === d.dir && s.name === d.name)) {
    ElMessage.warning('这个项目已经在启动方案里了')
    return
  }
  if (!d.command) {
    ElMessage.warning('没有识别出启动命令，请手动填写')
    return
  }
  services.value.push(blank(d.name))
  const item = services.value[services.value.length - 1]
  item.dir = d.dir
  item.command = d.command
  item.port = d.listenPort
  draft.value = null
}

function move(i: number, step: number) {
  const j = i + step
  if (j < 0 || j >= services.value.length) return
  const list = [...services.value]
  ;[list[i], list[j]] = [list[j], list[i]]
  services.value = list
}

function save() {
  if (!props.app) return
  for (const [i, s] of services.value.entries()) {
    const label = s.name || `第 ${i + 1} 个服务`
    if (!s.name.trim()) return ElMessage.warning(`请填写${label}的名称`)
    if (!s.dir.trim()) return ElMessage.warning(`请填写「${s.name}」的项目目录`)
    if (!s.command.trim()) return ElMessage.warning(`请填写「${s.name}」的启动命令`)
  }
  saving.value = true
  saveLaunchConfigApi(
    props.app.id,
    services.value.map((s) => ({
      ...s,
      name: s.name.trim(),
      dir: s.dir.trim(),
      command: s.command.trim(),
      healthUrl: s.healthUrl?.trim() || null,
    })),
  )
    .then(() => {
      ElMessage.success(services.value.length ? '启动方案已保存' : '启动方案已删除')
      emit('saved')
      visible.value = false
    })
    .catch(() => {
      /* 请求层已提示错误 */
    })
    .finally(() => {
      saving.value = false
    })
}
</script>

<template>
  <el-dialog v-model="visible" :title="`启动方案 · ${app?.name ?? ''}`" width="760px" :close-on-click-modal="false">
    <p class="intro">
      列出这个应用依赖的本机服务，按顺序启动。保存后，任何人在工作台点「启动」即可一次拉起全部服务。目录必须是门户所在电脑上的路径。
    </p>

    <div v-loading="loading" class="body">
      <div class="section-title">分析本机项目</div>
      <div class="analyze">
        <el-input v-model="dir" placeholder="例如 F:/Trace-code/agent/frontend" @keyup.enter="analyze" />
        <el-button type="primary" :loading="analyzing" :icon="FolderOpened" @click="analyze">分析</el-button>
      </div>

      <div v-if="draft" class="draft">
        <div class="draft-head">
          <span class="draft-name">{{ draft.name }}</span>
          <el-tag size="small" type="info">{{ KIND[draft.kind] ?? draft.kind }}</el-tag>
          <span v-if="draft.listenPort" class="mono">端口 {{ draft.listenPort }}</span>
          <span class="spacer" />
          <el-button
            v-if="draft.installNeeded"
            size="small"
            :loading="installing"
            :icon="Upload"
            @click="install"
          >
            安装依赖
          </el-button>
          <el-button size="small" type="primary" :icon="Plus" @click="addDraft">加入启动方案</el-button>
        </div>
        <div class="draft-row">
          <span class="label">启动命令</span>
          <code>{{ draft.command ?? '未识别出启动命令，可手动填写' }}</code>
        </div>
        <div v-if="draft.dependsOn.length" class="draft-row">
          <span class="label">依赖的服务</span>
          <div class="deps">
            <span v-for="d in draft.dependsOn" :key="d.url" class="dep" :class="{ on: d.listening }">
              <code>{{ d.url }}</code>
              <em>{{ DEP_STATE(d) }}</em>
            </span>
          </div>
        </div>
        <div v-for="(n, i) in draft.notes" :key="i" class="note">{{ n }}</div>
        <div class="note">未启动的依赖如果也是本机项目，把它的目录填到上面再分析一次，然后一并加入。</div>
      </div>

      <div class="section-title">
        服务顺序
        <span class="hint">排在前面的先启动；「必须」的服务启动失败时，会停止本次刚启动的其他服务</span>
      </div>
      <div v-if="services.length === 0" class="empty">还没有服务。先在上面分析一个项目，或手动添加。</div>

      <div v-for="(s, i) in services" :key="i" class="svc">
        <div class="row">
          <el-input v-model="s.name" placeholder="名称，如：后端接口" class="w-name" maxlength="32" />
          <el-input v-model="s.dir" placeholder="项目目录" class="grow" />
          <el-switch v-model="s.required" active-text="必须" />
          <el-button text :icon="ArrowUp" :disabled="i === 0" @click="move(i, -1)" />
          <el-button text :icon="ArrowDown" :disabled="i === services.length - 1" @click="move(i, 1)" />
          <el-button text type="danger" :icon="Delete" @click="services.splice(i, 1)" />
        </div>
        <div class="row">
          <el-input v-model="s.command" placeholder="启动命令，如：npm run dev" class="grow" maxlength="500" />
          <el-input-number v-model="s.port" :min="1" :max="65535" :controls="false" placeholder="就绪端口" class="w-num" />
          <el-input v-model="s.healthUrl" placeholder="就绪探测地址（选填）" class="w-url" maxlength="300" />
          <el-input-number v-model="s.waitSeconds" :min="1" :max="300" :controls="false" title="最长等待秒数" class="w-num" />
        </div>
      </div>

      <el-button text :icon="Plus" @click="services.push(blank())">手动添加服务</el-button>
    </div>

    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">
        {{ services.length ? '保存启动方案' : '删除启动方案' }}
      </el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.intro {
  margin: 0 0 14px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
  line-height: 1.7;
}
.body {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.section-title {
  margin-top: 6px;
  font-size: 14px;
  font-weight: 600;
}
.hint {
  margin-left: 8px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  font-weight: 400;
}
.analyze {
  display: flex;
  gap: 8px;
}
.draft {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 8px;
  font-size: 13px;
}
.draft-head {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}
.draft-name {
  font-size: 15px;
  font-weight: 600;
}
.spacer {
  flex: 1;
}
.draft-row {
  display: flex;
  gap: 8px;
  align-items: flex-start;
}
.label {
  flex: none;
  width: 68px;
  color: var(--el-text-color-secondary);
}
.deps {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 12px;
}
.dep {
  display: inline-flex;
  gap: 6px;
  align-items: center;
}
.dep em {
  font-style: normal;
  color: var(--el-text-color-secondary);
}
.dep.on em {
  color: var(--el-color-success);
}
.note {
  color: var(--el-text-color-secondary);
  font-size: 12px;
}
.mono,
code {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
}
.empty {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.svc {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
}
.row {
  display: flex;
  gap: 8px;
  align-items: center;
}
.grow {
  flex: 1;
  min-width: 160px;
}
.w-name {
  width: 150px;
}
.w-num {
  width: 90px;
}
.w-url {
  width: 240px;
}
</style>
