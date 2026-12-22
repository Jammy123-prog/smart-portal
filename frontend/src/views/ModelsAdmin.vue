<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Delete, Edit, Plus } from '@element-plus/icons-vue'
import {
  allAgentsApi,
  deleteAgentApi,
  deleteProviderApi,
  providersApi,
  providerTypesApi,
  fetchModelsApi,
  saveAgentApi,
  saveProviderApi,
  testProviderApi,
} from '@/api/model'
import type { Agent, ModelProvider } from '@/types'

const tab = ref<'providers' | 'agents'>('providers')

// ---------- 供应商 ----------
const list = ref<ModelProvider[]>([])
const types = ref<{ type: string; impl: string }[]>([])
const loading = ref(false)
const testing = ref<number | null>(null)
const fetching = ref(false)
const modelOptions = ref<string[]>([])

const visible = ref(false)
const form = reactive<Partial<ModelProvider>>({})

const money = (n: number | null | undefined) => (n === null || n === undefined ? '0' : String(parseFloat(n.toFixed(4))))

/** 除当前编辑项之外、可作为备用模型的供应商 */
const fallbackOptions = computed(() => list.value.filter((p) => p.id !== form.id && p.enabled === 1))

const fallbackName = (row: ModelProvider) => {
  if (!row.fallbackId) return ''
  return list.value.find((p) => p.id === row.fallbackId)?.name ?? '已删除'
}

async function load() {
  loading.value = true
  try {
    ;[list.value, types.value] = await Promise.all([providersApi(), providerTypesApi()])
  } finally {
    loading.value = false
  }
}

function edit(row?: ModelProvider) {
  Object.assign(
    form,
    row
      ? { ...row, fallbackId: row.fallbackId ?? undefined }
      : {
          type: types.value[0]?.type,
          temperature: 0.7,
          maxTokens: 2048,
          timeoutSeconds: 120,
          enabled: 1,
          isDefault: 0,
          sort: 0,
          systemPrompt: '',
          inputPrice: 0,
          outputPrice: 0,
          dailyLimit: 0,
          limitAction: 'WARN',
          vision: 0,
        },
  )
  visible.value = true
}

async function fetchModels() {
  if (!form.baseUrl) {
    ElMessage.warning('请先填写接口地址')
    return
  }
  fetching.value = true
  try {
    modelOptions.value = await fetchModelsApi({
      type: form.type ?? '',
      baseUrl: form.baseUrl,
      apiKey: form.id ? '******' : form.apiKey || '',
    })
    if (!modelOptions.value.length) ElMessage.info('供应商没有返回模型列表，可手动填写')
  } finally {
    fetching.value = false
  }
}

async function submit() {
  await saveProviderApi({ ...form, fallbackId: form.fallbackId ?? null })
  ElMessage.success('已保存')
  visible.value = false
  load()
}

async function remove(row: ModelProvider) {
  await ElMessageBox.confirm(`删除供应商「${row.name}」？`, '提示', { type: 'warning' })
  await deleteProviderApi(row.id!)
  load()
}

async function test(row: ModelProvider) {
  testing.value = row.id!
  try {
    const r = await testProviderApi(row.id!)
    if (r.ok) ElMessage.success(`连通正常（${r.costMs}ms）${r.reply ? '，回复：' + r.reply : ''}`)
    else ElMessage.error(`连接失败：${r.error}`)
  } finally {
    testing.value = null
  }
}

const PROMPT_PRESETS = [
  { name: '通用助手', text: '你是一个乐于助人的 AI 助手，回答准确、简洁，使用简体中文。' },
  { name: '代码专家', text: '你是资深全栈工程师。回答代码问题时给出完整可运行的代码，并说明关键点与注意事项。' },
  { name: '文档润色', text: '你是专业的中文文档编辑，负责把用户提供的文字改写得通顺、专业、符合公文规范，保留原意。' },
  { name: '严谨模式', text: '回答必须基于确定的事实，不确定时明确说明"不确定"，不要编造数据、引用或来源。' },
]

// ---------- 智能体 ----------
const agents = ref<Agent[]>([])
const agentVisible = ref(false)
const agentForm = reactive<Partial<Agent>>({})

async function loadAgents() {
  agents.value = await allAgentsApi()
}

function editAgent(row?: Agent) {
  Object.assign(
    agentForm,
    row ? { ...row, providerCode: row.providerCode ?? undefined } : { iconBg: '#2f7cf6', status: 1, sort: agents.value.length },
  )
  agentVisible.value = true
}

async function submitAgent() {
  await saveAgentApi({ ...agentForm, providerCode: agentForm.providerCode || null })
  ElMessage.success('已保存')
  agentVisible.value = false
  loadAgents()
}

async function removeAgent(row: Agent) {
  await ElMessageBox.confirm(`删除智能体「${row.name}」？`, '提示', { type: 'warning' })
  await deleteAgentApi(row.id)
  loadAgents()
}

const firstLetter = (a: Agent) => (a.name || '?').slice(0, 1)

onMounted(() => {
  load()
  loadAgents()
})
</script>

<template>
  <div>
    <el-tabs v-model="tab" class="sp-tabs">
      <el-tab-pane label="模型供应商" name="providers" />
      <el-tab-pane label="智能体" name="agents" />
    </el-tabs>

    <!-- 模型供应商 -->
    <template v-if="tab === 'providers'">
      <div class="toolbar">
        <span class="meta sp-mono">
          已接入协议：
          <el-tag v-for="t in types" :key="t.type" size="small" class="sp-mono">{{ t.type }} → {{ t.impl }}</el-tag>
        </span>
        <div class="spacer" />
        <el-button type="primary" :icon="Plus" @click="edit()">新增供应商</el-button>
      </div>

      <div class="sp-card">
        <el-table v-loading="loading" :data="list">
          <el-table-column prop="name" label="名称" min-width="120" />
          <el-table-column prop="modelName" label="模型" min-width="130" />
          <el-table-column prop="baseUrl" label="接口地址" min-width="220" class-name="sp-mono" show-overflow-tooltip />
          <el-table-column label="备用模型" min-width="110">
            <template #default="{ row }">
              <el-tooltip v-if="row.fallbackId" :content="`主模型调用失败时自动切换到「${fallbackName(row)}」`" placement="top">
                <el-tag size="small" type="info">{{ fallbackName(row) }}</el-tag>
              </el-tooltip>
              <span v-else class="muted">未设置</span>
            </template>
          </el-table-column>
          <el-table-column label="今日费用 / 上限" min-width="170">
            <template #default="{ row }">
              <span class="sp-mono">¥{{ money(row.todayCost) }}</span>
              <template v-if="row.dailyLimit">
                <span class="muted"> / ¥{{ money(row.dailyLimit) }}</span>
                <el-tag v-if="row.blocked" size="small" type="danger" class="quota-tag">已停止</el-tag>
                <el-tag v-else-if="row.todayCost / row.dailyLimit >= 0.8" size="small" type="warning" class="quota-tag">接近上限</el-tag>
              </template>
              <div v-if="row.dailyLimit" class="muted small">{{ row.limitAction === 'BLOCK' ? '超限后停止调用' : '超限后仅提醒' }}</div>
            </template>
          </el-table-column>
          <el-table-column label="默认" width="70">
            <template #default="{ row }">
              <el-tag v-if="row.isDefault === 1" size="small" type="success">默认</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="启用" width="70">
            <template #default="{ row }">
              <el-switch :model-value="row.enabled === 1" @change="saveProviderApi({ ...row, enabled: row.enabled === 1 ? 0 : 1 }).then(load)" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="220">
            <template #default="{ row }">
              <el-button link type="primary" :icon="Connection" :loading="testing === row.id" @click="test(row)">测试</el-button>
              <el-button link type="primary" @click="edit(row)">编辑</el-button>
              <el-button link type="danger" @click="remove(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <el-dialog v-model="visible" :title="form.id ? '编辑供应商' : '新增供应商'" width="640px">
        <el-form label-width="110px">
          <el-form-item label="名称" required><el-input v-model="form.name" maxlength="32" /></el-form-item>
          <el-form-item label="标识" required>
            <el-input v-model="form.code" placeholder="如 deepseek / qwen / ollama" />
          </el-form-item>
          <el-form-item label="协议类型" required>
            <el-select v-model="form.type" style="width: 100%">
              <el-option v-for="t in types" :key="t.type" :label="`${t.type}（${t.impl}）`" :value="t.type" />
            </el-select>
          </el-form-item>
          <el-form-item label="接口地址" required>
            <el-input v-model="form.baseUrl" placeholder="https://api.example.com/v1" />
          </el-form-item>
          <el-form-item label="API Key">
            <el-input v-model="form.apiKey" placeholder="sk-…" show-password />
          </el-form-item>
          <el-form-item label="模型名称" required>
            <div class="model-row">
              <el-select
                v-model="form.modelName"
                filterable
                allow-create
                default-first-option
                placeholder="手动输入或从列表选择"
                style="flex: 1"
              >
                <el-option v-for="m in modelOptions" :key="m" :label="m" :value="m" />
              </el-select>
              <el-button :loading="fetching" @click="fetchModels">拉取模型列表</el-button>
            </div>
          </el-form-item>
          <el-form-item label="备用模型">
            <el-select v-model="form.fallbackId" clearable placeholder="不设置（可选）" style="width: 100%">
              <el-option v-for="p in fallbackOptions" :key="p.id" :label="`${p.name} · ${p.modelName}`" :value="p.id" />
            </el-select>
            <div class="tip">主模型连接失败、超时或报错时，自动改用备用模型回答，对话不中断。</div>
          </el-form-item>
          <el-form-item label="系统提示词">
            <el-input
              v-model="form.systemPrompt"
              type="textarea"
              :rows="4"
              maxlength="2000"
              show-word-limit
              placeholder="设定 AI 的角色与回答风格，留空则不添加。对话时会作为最前面的 system 消息发送。"
            />
            <div class="presets">
              <span>快速填入：</span>
              <el-button v-for="p in PROMPT_PRESETS" :key="p.name" text size="small" @click="form.systemPrompt = p.text">{{ p.name }}</el-button>
            </div>
          </el-form-item>
          <el-form-item label="生成参数">
            <div class="params">
              <span>温度</span>
              <el-slider v-model="form.temperature" :min="0" :max="2" :step="0.1" show-input :show-input-controls="false" />
              <span>最大 token</span>
              <el-input-number v-model="form.maxTokens" :min="1" :step="256" />
              <span>超时(s)</span>
              <el-input-number v-model="form.timeoutSeconds" :min="5" :step="5" />
            </div>
          </el-form-item>
          <el-form-item label="费用">
            <div class="prices">
              <span>输入单价</span>
              <el-input-number v-model="form.inputPrice" :min="0" :max="1000000" :step="0.1" :precision="4" :controls="false" />
              <span>输出单价</span>
              <el-input-number v-model="form.outputPrice" :min="0" :max="1000000" :step="0.1" :precision="4" :controls="false" />
              <span class="muted">元 / 千 token，填 0 表示不计费</span>
            </div>
            <div class="prices">
              <span>每日费用上限</span>
              <el-input-number v-model="form.dailyLimit" :min="0" :max="1000000" :step="1" :precision="4" :controls="false" />
              <span class="muted">元，填 0 表示不限制</span>
            </div>
            <el-radio-group v-model="form.limitAction">
              <el-radio value="WARN">超限后仅提醒</el-radio>
              <el-radio value="BLOCK">超限后停止调用</el-radio>
            </el-radio-group>
            <div class="tip">用量达到上限的 80% 时，所有用户都会在页面右上角看到提醒。流式对话不返回 token 用量，费用按文本长度估算。</div>
          </el-form-item>
          <el-form-item label="选项">
            <el-checkbox :model-value="form.enabled === 1" @change="form.enabled = form.enabled === 1 ? 0 : 1">启用</el-checkbox>
            <el-checkbox :model-value="form.isDefault === 1" @change="form.isDefault = form.isDefault === 1 ? 0 : 1">设为默认供应商</el-checkbox>
            <el-checkbox :model-value="form.vision === 1" @change="form.vision = form.vision === 1 ? 0 : 1">支持图片输入</el-checkbox>
            <div class="tip">支持图片输入的模型可以在对话里粘贴或上传截图提问（如通义千问 VL、GLM-4V 等）；普通文本模型请勿勾选。</div>
          </el-form-item>
          <el-form-item label="备注"><el-input v-model="form.remark" maxlength="200" /></el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="visible = false">取消</el-button>
          <el-button type="primary" @click="submit">保存</el-button>
        </template>
      </el-dialog>
    </template>

    <!-- 智能体 -->
    <template v-else>
      <div class="toolbar">
        <span class="muted">智能体是预设了角色设定和模型的对话入口，会显示在所有用户的工作台中，以图标形式点击即用。</span>
        <div class="spacer" />
        <el-button type="primary" :icon="Plus" @click="editAgent()">新增智能体</el-button>
      </div>

      <div class="sp-card">
        <el-table v-loading="loading" :data="agents">
          <el-table-column label="图标" width="64">
            <template #default="{ row }">
              <span class="tile" :style="{ background: row.iconBg || '#2f7cf6' }">
                <img v-if="row.icon" :src="row.icon" alt="" />
                <span v-else>{{ firstLetter(row) }}</span>
              </span>
            </template>
          </el-table-column>
          <el-table-column prop="name" label="名称" min-width="130" />
          <el-table-column prop="description" label="简介" min-width="220" show-overflow-tooltip />
          <el-table-column label="使用的模型" min-width="180">
            <template #default="{ row }">
              <span v-if="row.providerCode">{{ list.find((p: ModelProvider) => p.code === row.providerCode)?.name ?? row.providerCode }}</span>
              <span v-else class="muted">默认模型</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-switch
                :model-value="row.status === 1"
                @change="saveAgentApi({ ...row, status: row.status === 1 ? 0 : 1 }).then(loadAgents)"
              />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="170">
            <template #default="{ row }">
              <el-button link type="primary" :icon="Edit" @click="editAgent(row)">编辑</el-button>
              <el-button link type="danger" :icon="Delete" @click="removeAgent(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>

      <el-dialog v-model="agentVisible" :title="agentForm.id ? '编辑智能体' : '新增智能体'" width="560px">
        <el-form label-width="90px">
          <el-form-item label="名称" required><el-input v-model="agentForm.name" maxlength="20" show-word-limit /></el-form-item>
          <el-form-item label="背景色">
            <el-color-picker v-model="agentForm.iconBg" />
            <span class="muted tip-inline">未上传图标时，显示名称首字母</span>
          </el-form-item>
          <el-form-item label="图标地址">
            <el-input v-model="agentForm.icon" placeholder="可选，图片地址；留空显示首字母" maxlength="500" />
          </el-form-item>
          <el-form-item label="简介">
            <el-input v-model="agentForm.description" maxlength="200" show-word-limit placeholder="一两句话说明它的用途" />
          </el-form-item>
          <el-form-item label="角色设定" required>
            <el-input
              v-model="agentForm.systemPrompt"
              type="textarea"
              :rows="6"
              maxlength="2000"
              show-word-limit
              placeholder="描述这个智能体的身份、职责和回答风格"
            />
            <div class="presets">
              <span>快速填入：</span>
              <el-button v-for="p in PROMPT_PRESETS" :key="p.name" text size="small" @click="agentForm.systemPrompt = p.text">{{ p.name }}</el-button>
            </div>
          </el-form-item>
          <el-form-item label="使用的模型">
            <el-select v-model="agentForm.providerCode" clearable placeholder="默认模型（可选）" style="width: 100%">
              <el-option v-for="p in list.filter((x: ModelProvider) => x.enabled === 1)" :key="p.code" :label="`${p.name} · ${p.modelName}`" :value="p.code" />
            </el-select>
          </el-form-item>
          <el-form-item label="选项">
            <el-checkbox :model-value="agentForm.status === 1" @change="agentForm.status = agentForm.status === 1 ? 0 : 1">启用</el-checkbox>
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="agentVisible = false">取消</el-button>
          <el-button type="primary" @click="submitAgent">保存</el-button>
        </template>
      </el-dialog>
    </template>
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
}
.meta {
  color: var(--sp-text-2);
  display: flex;
  gap: 6px;
  align-items: center;
}
.spacer {
  flex: 1;
}
.muted {
  color: var(--sp-text-2);
}
.muted.small {
  font-size: 12px;
}
.params {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  font-size: 13px;
  color: var(--sp-text-2);
}
.model-row {
  display: flex;
  gap: 8px;
  width: 100%;
}
.presets {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--sp-text-2);
  margin-top: 6px;
}
.params :deep(.el-slider) {
  flex: 1;
}
.prices {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
  font-size: 13px;
  color: var(--sp-text-2);
  margin-bottom: 8px;
}
.prices :deep(.el-input-number) {
  width: 130px;
}
.tip {
  width: 100%;
  font-size: 12px;
  color: var(--sp-text-2);
  line-height: 1.6;
  margin-top: 4px;
}
.tip-inline {
  margin-left: 10px;
  font-size: 12px;
}
.quota-tag {
  margin-left: 6px;
}
.tile {
  width: 36px;
  height: 36px;
  border-radius: 22%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  color: #fff;
  font-weight: 700;
}
.tile img {
  width: 100%;
  height: 100%;
  object-fit: contain;
}
</style>
