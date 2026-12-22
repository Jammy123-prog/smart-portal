<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { createUserApi, deleteUserApi, resetPasswordApi, updateUserApi, usersApi } from '@/api/model'
import { useAuthStore } from '@/stores/auth'
import dayjs from 'dayjs'
import type { ManagedUser } from '@/types'

const auth = useAuthStore()
const list = ref<ManagedUser[]>([])
const loading = ref(false)

const visible = ref(false)
const mode = ref<'create' | 'edit'>('create')
const form = reactive({ id: 0, username: '', password: '', nickname: '', role: 'user' })

async function load() {
  loading.value = true
  try {
    list.value = await usersApi()
  } finally {
    loading.value = false
  }
}

function openCreate() {
  Object.assign(form, { id: 0, username: '', password: '', nickname: '', role: 'user' })
  mode.value = 'create'
  visible.value = true
}

function openEdit(u: ManagedUser) {
  Object.assign(form, { id: u.id, username: u.username, password: '', nickname: u.nickname, role: u.role })
  mode.value = 'edit'
  visible.value = true
}

async function submit() {
  if (mode.value === 'edit') {
    await updateUserApi({ id: form.id, nickname: form.nickname, role: form.role })
  } else {
    await createUserApi({ username: form.username, password: form.password, nickname: form.nickname, role: form.role })
  }
  ElMessage.success('已保存')
  visible.value = false
  load()
}

async function resetPwd(u: ManagedUser) {
  const { value } = await ElMessageBox.prompt(`为「${u.nickname || u.username}」设置新密码`, '重置密码', {
    inputPattern: /^.{6,32}$/,
    inputErrorMessage: '密码长度 6-32 位',
    inputType: 'password',
  })
  await resetPasswordApi(u.id, value)
  ElMessage.success('密码已重置')
}

async function toggleStatus(u: ManagedUser) {
  await updateUserApi({ id: u.id, status: u.status === 1 ? 0 : 1 })
  load()
}

async function remove(u: ManagedUser) {
  await ElMessageBox.confirm(`删除用户「${u.nickname || u.username}」？该账号将无法再登录。`, '提示', { type: 'warning' })
  await deleteUserApi(u.id)
  ElMessage.success('已删除')
  load()
}

const fmt = (t: string) => (t ? dayjs(t).format('YYYY-MM-DD HH:mm') : '-')
const isSelf = (u: ManagedUser) => u.id === auth.user?.id

onMounted(load)
</script>

<template>
  <div>
    <div class="sp-toolbar">
      <h2 class="sp-section-title" style="margin: 0">用户管理</h2>
      <span class="spacer" />
      <el-button type="primary" :icon="Plus" @click="openCreate">新增用户</el-button>
    </div>

    <div class="sp-card">
      <el-table v-loading="loading" :data="list">
        <el-table-column label="用户" min-width="220">
          <template #default="{ row }">
            <div class="who">
              <span class="avatar">{{ (row.nickname || row.username).slice(0, 1) }}</span>
              <div>
                <div class="nick">{{ row.nickname }}</div>
                <div class="sub sp-mono">@{{ row.username }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="角色" width="140">
          <template #default="{ row }">
            <el-tag :type="row.role === 'admin' ? 'danger' : 'info'" size="small">
              {{ row.role === 'admin' ? '管理员' : '普通用户' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-switch :model-value="row.status === 1" :disabled="isSelf(row)" @change="toggleStatus(row)" />
          </template>
        </el-table-column>
        <el-table-column label="最近登录" width="170">
          <template #default="{ row }">
            <span class="sp-mono">{{ row.loginTime ? fmt(row.loginTime) : '从未登录' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="170">
          <template #default="{ row }"><span class="sp-mono">{{ fmt(row.createTime) }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="280">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="resetPwd(row)">重置密码</el-button>
            <el-button v-if="!isSelf(row)" link type="danger" @click="remove(row)">删除</el-button>
            <span v-else class="me">当前账号</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="visible" :title="mode === 'edit' ? '编辑用户' : '新增用户'" width="460px">
      <el-form label-width="80px">
        <el-form-item label="用户名" required>
          <el-input v-model="form.username" :disabled="mode === 'edit'" placeholder="3-32 位字母、数字或下划线" />
        </el-form-item>
        <el-form-item v-if="mode === 'create'" label="初始密码" required>
          <el-input v-model="form.password" type="password" show-password placeholder="6-32 位" />
        </el-form-item>
        <el-form-item label="昵称"><el-input v-model="form.nickname" maxlength="32" /></el-form-item>
        <el-form-item label="角色">
          <el-radio-group v-model="form.role">
            <el-radio value="user">普通用户</el-radio>
            <el-radio value="admin">管理员</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visible = false">取消</el-button>
        <el-button type="primary" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.who {
  display: flex;
  align-items: center;
  gap: 10px;
}
.avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  background: var(--sp-accent);
  color: #fff;
  font-weight: 700;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}
.nick {
  font-weight: 600;
}
.sub {
  color: var(--sp-text-2);
}
.me {
  margin-left: 8px;
  color: var(--sp-text-2);
  font-size: 12px;
}
</style>
