<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Connection, Plus } from '@element-plus/icons-vue'
import {
  deleteProviderApi,
  providersApi,
  providerTypesApi,
  fetchModelsApi,
  saveProviderApi,
  testProviderApi,
} from '@/api/model'
import type { ModelProvider } from '@/types'

const list = ref<ModelProvider[]>([])
const types = ref<{ type: string; impl: string }[]>([])
const loading = ref(false)
const testing = ref<number | null>(null)
const fetching = ref(false)
const modelOptions = ref<string[]>([])

const visible = ref(false)
const form = reactive<Partial<ModelProvider>>({})

async function load() {
  loading.value = true
  try {
    ;[list.value, types.value] = await Promise.all([providersApi(), providerTypesApi()])
  } finally {
    loading.value = false
  }
}

function edit(row?: ModelProvider) {
  Object.assign(form, row ? { ...row } : { type: types.value[0]?.type, temperature: 0.7, maxTokens: 2048, timeoutSeconds: 120, enabled: 1, isDefault: 0, sort: 0, systemPrompt: '' })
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
  await saveProviderApi(form)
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

onMounted(load)
</script>

<template>
  <div>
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
        <el-table-column prop="name" label="名称" min-width="130" />
        <el-table-column label="标识 / 协议" min-width="200">
          <template #default="{ row }">
            <span class="sp-mono">{{ row.code }}</span>
            <el-tag size="small" type="info" class="sp-mono" style="margin-left: 8px">{{ row.type }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="modelName" label="模型" min-width="140" />
        <el-table-column prop="baseUrl" label="接口地址" min-width="260" class-name="sp-mono" />
        <el-table-column label="密钥" width="120">
          <template #default="{ row }"><span class="sp-mono">{{ row.apiKey || '未配置' }}</span></template>
        </el-table-column>
        <el-table-column label="默认" width="80">
          <template #default="{ row }">
            <el-tag v-if="row.isDefault === 1" size="small" type="success">默认</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="启用" width="80">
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

    <el-dialog v-model="visible" :title="form.id ? '编辑供应商' : '新增供应商'" width="620px">
      <el-form label-width="100px">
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
        <el-form-item label="选项">
          <el-checkbox :model-value="form.enabled === 1" @change="form.enabled = form.enabled === 1 ? 0 : 1">启用</el-checkbox>
          <el-checkbox :model-value="form.isDefault === 1" @change="form.isDefault = form.isDefault === 1 ? 0 : 1">设为默认供应商</el-checkbox>
        </el-form-item>
        <el-form-item label="备注"><el-input v-model="form.remark" maxlength="200" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>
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
</style>
