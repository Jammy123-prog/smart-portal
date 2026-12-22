<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import {
  appHealthApi,
  appsApi,
  categoriesApi,
  deleteAppApi,
  deleteCategoryApi,
  exportPortalApi,
  importPortalApi,
  saveAppApi,
  saveCategoryApi,
  uploadApi,
} from '@/api/portal'
import IconTile from '@/components/IconTile.vue'
import HealthDot from '@/components/HealthDot.vue'
import LaunchConfigDialog from '@/components/LaunchConfigDialog.vue'
import { usePortalStore } from '@/stores/portal'
import type { Category, PortalApp } from '@/types'

const portal = usePortalStore()
const checking = ref(false)

/** 检测全部启用应用的可用性（约需数秒） */
async function checkAll() {
  checking.value = true
  try {
    await portal.checkHealth()
    const list = Object.values(portal.health)
    const down = list.filter((h) => h.state !== 'UP').length
    ElMessage.success(down ? `检测完成：${list.length} 个应用，${down} 个异常` : `检测完成：${list.length} 个应用全部正常`)
  } finally {
    checking.value = false
  }
}

const categories = ref<Category[]>([])
const apps = ref<PortalApp[]>([])
const filterCat = ref<number | ''>('')
const loading = ref(false)

const appVisible = ref(false)
const appForm = reactive<Partial<PortalApp>>({})

/** 正在配置启动方案的应用 */
const launchApp = ref<PortalApp | null>(null)
async function onLaunchSaved() {
  await load()
  portal.load()
}

const catVisible = ref(false)
const catForm = reactive<Partial<Category>>({})

async function exportApps() {
  const blob = new Blob([JSON.stringify(await exportPortalApi(), null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `portal-apps-${new Date().toISOString().slice(0, 10)}.json`
  a.click()
  URL.revokeObjectURL(url)
}

async function importApps(file: UploadFile) {
  const text = await (file.raw as File).text()
  const r = await importPortalApi(JSON.parse(text))
  ElMessage.success(`导入完成：新增 ${r.created} 项，更新 ${r.updated} 项`)
  load()
}

async function load() {
  loading.value = true
  try {
    ;[categories.value, apps.value] = await Promise.all([categoriesApi(), appsApi()])
    // 直接进入本页时门户数据尚未加载，补充拉取最近一次的探测结果
    if (!Object.keys(portal.health).length) portal.health = await appHealthApi().catch(() => ({}))
  } finally {
    loading.value = false
  }
}

const filtered = () => (filterCat.value === '' ? apps.value : apps.value.filter((a) => a.categoryId === filterCat.value))
const catName = (id: number) => categories.value.find((c) => c.id === id)?.name ?? '-'

function editApp(row?: PortalApp) {
  Object.assign(appForm, row ? { ...row } : { categoryId: filterCat.value || categories.value[0]?.id, openMode: 'BLANK', status: 1, sort: 0, iconBg: '#2f7cf6' })
  appVisible.value = true
}

async function submitApp() {
  await saveAppApi(appForm)
  ElMessage.success('已保存')
  appVisible.value = false
  load()
}

async function removeApp(row: PortalApp) {
  await ElMessageBox.confirm(`删除应用「${row.name}」？`, '提示', { type: 'warning' })
  await deleteAppApi(row.id)
  load()
}

async function onIcon(file: UploadFile) {
  if (!(file.raw as File).type.startsWith('image/')) return
  appForm.icon = await uploadApi(file.raw as File)
}

function editCat(row?: Category) {
  Object.assign(catForm, row ? { ...row } : { status: 1, sort: 0 })
  catVisible.value = true
}

async function submitCat() {
  await saveCategoryApi(catForm)
  ElMessage.success('已保存')
  catVisible.value = false
  load()
}

async function removeCat(row: Category) {
  await ElMessageBox.confirm(`删除分类「${row.name}」？`, '提示', { type: 'warning' })
  await deleteCategoryApi(row.id)
  load()
}

onMounted(load)
</script>

<template>
  <div>
    <div class="toolbar">
      <el-select v-model="filterCat" placeholder="全部分类" clearable style="width: 180px">
        <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <div class="spacer" />
      <el-button :loading="checking" @click="checkAll">检测可用性</el-button>
      <el-button @click="exportApps">导出</el-button>
      <el-upload :show-file-list="false" :auto-upload="false" accept=".json" :on-change="importApps">
        <el-button>导入</el-button>
      </el-upload>
      <el-button @click="editCat()">分类管理</el-button>
      <el-button type="primary" :icon="Plus" @click="editApp()">新增应用</el-button>
    </div>

    <div class="sp-card">
      <el-table v-loading="loading" :data="filtered()" :show-header="false">
        <el-table-column width="72">
          <template #default="{ row }">
            <span class="tile-wrap"><IconTile :app="row" :size="36" /><HealthDot :app-id="row.id" /></span>
          </template>
        </el-table-column>
        <el-table-column label="名称" min-width="180">
          <template #default="{ row }">
            <span>{{ row.name }}</span>
            <el-tag v-if="row.launchable" size="small" effect="plain" class="launch-tag">可一键启动</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="分类" width="120">
          <template #default="{ row }">{{ catName(row.categoryId) }}</template>
        </el-table-column>
        <el-table-column label="地址" min-width="240">
          <template #default="{ row }">
            <a class="link sp-mono" :href="row.url" target="_blank" rel="noopener">{{ row.url }}</a>
          </template>
        </el-table-column>
        <el-table-column label="打开方式" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="row.openMode === 'INTERNAL' ? 'success' : 'info'">{{ row.openMode === 'IFRAME' ? '站内嵌入' : row.openMode === 'INTERNAL' ? '门户页面' : '新窗口' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="可用性" width="150">
          <template #default="{ row }">
            <span v-if="!portal.health[row.id]" class="muted">未检测</span>
            <template v-else-if="portal.health[row.id].state === 'UP'">
              <el-tag size="small" type="success">正常</el-tag>
              <span class="muted sp-mono">{{ portal.health[row.id].costMs }}ms</span>
            </template>
            <el-tooltip v-else :content="portal.health[row.id].message || '不可用'">
              <el-tag size="small" :type="portal.health[row.id].state === 'DOWN' ? 'danger' : 'info'">
                {{ portal.health[row.id].state === 'DOWN' ? '无法访问' : '未知' }}
              </el-tag>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" @change="saveAppApi({ ...row, status: row.status === 1 ? 0 : 1 }).then(load)" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230">
          <template #default="{ row }">
            <el-button link type="primary" @click="editApp(row)">编辑</el-button>
            <el-button link :type="row.launchable ? 'success' : 'primary'" @click="launchApp = row">启动方案</el-button>
            <el-button link type="danger" @click="removeApp(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="appVisible" :title="appForm.id ? '编辑应用' : '新增应用'" width="560px">
      <el-form label-width="90px">
        <el-form-item label="名称" required><el-input v-model="appForm.name" maxlength="32" /></el-form-item>
        <el-form-item label="分类" required>
          <el-select v-model="appForm.categoryId" style="width: 100%">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="跳转地址" required><el-input v-model="appForm.url" placeholder="https://…" /></el-form-item>
        <el-form-item label="图标">
          <div class="icon-row">
            <IconTile :app="(appForm as PortalApp)" :size="48" />
            <el-upload :show-file-list="false" :auto-upload="false" accept="image/*" :on-change="onIcon">
              <el-button>上传图标</el-button>
            </el-upload>
            <el-input v-model="appForm.icon" placeholder="或填写图片地址" style="width: 240px" clearable />
          </div>
        </el-form-item>
        <el-form-item label="图标底色"><el-color-picker v-model="appForm.iconBg" /></el-form-item>
        <el-form-item label="打开方式">
          <el-radio-group v-model="appForm.openMode">
            <el-radio value="BLANK">新窗口打开</el-radio>
            <el-radio value="IFRAME">站内嵌入（对方允许 iframe 时可用）</el-radio>
            <el-radio value="INTERNAL">门户页面（地址填门户内的路径，如 /report）</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="描述"><el-input v-model="appForm.description" maxlength="200" /></el-form-item>
        <el-form-item label="排序"><el-input-number v-model="appForm.sort" :min="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="appVisible = false">取消</el-button>
        <el-button type="primary" @click="submitApp">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="catVisible" :title="catForm.id ? '编辑分类' : '新增分类'" width="480px">
      <el-form label-width="80px">
        <el-form-item label="编码" required><el-input v-model="catForm.code" placeholder="如 personal" /></el-form-item>
        <el-form-item label="名称" required><el-input v-model="catForm.name" maxlength="32" /></el-form-item>
        <el-form-item label="描述"><el-input v-model="catForm.description" maxlength="200" /></el-form-item>
        <el-form-item label="排序"><el-input-number v-model="catForm.sort" :min="0" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="catVisible = false">取消</el-button>
        <el-button v-if="catForm.id" type="danger" plain @click="removeCat(catForm as Category)">删除分类</el-button>
        <el-button type="primary" @click="submitCat">保存</el-button>
      </template>
    </el-dialog>

    <LaunchConfigDialog :app="launchApp" @close="launchApp = null" @saved="onLaunchSaved" />
  </div>
</template>

<style scoped>
.toolbar {
  display: flex;
  gap: 10px;
  align-items: center;
  margin-bottom: 14px;
}
.spacer {
  flex: 1;
}
.link {
  color: var(--sp-accent);
}
.icon-row {
  display: flex;
  align-items: center;
  gap: 12px;
  width: 100%;
}
.tile-wrap {
  position: relative;
  display: inline-flex;
  line-height: 0;
}
.muted {
  color: var(--sp-text-2);
  font-size: 12px;
}
.launch-tag {
  margin-left: 6px;
}
</style>
