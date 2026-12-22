<script setup lang="ts">
import { reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const visible = defineModel<boolean>({ default: false })
const auth = useAuthStore()
const formRef = ref<FormInstance>()
const saving = ref(false)

const form = reactive({ nickname: '', oldPassword: '', newPassword: '', confirm: '' })

const rules: FormRules = {
  nickname: [{ required: true, message: '昵称不能为空', trigger: 'blur' }],
  newPassword: [
    { validator: (_r, v: string, cb) => (!v || v.length >= 6 ? cb() : cb(new Error('新密码至少 6 位'))), trigger: 'blur' },
  ],
  confirm: [
    {
      validator: (_r, v: string, cb) => (!form.newPassword || v === form.newPassword ? cb() : cb(new Error('两次输入的新密码不一致'))),
      trigger: 'blur',
    },
  ],
}

function onOpen() {
  Object.assign(form, { nickname: auth.user?.nickname ?? '', oldPassword: '', newPassword: '', confirm: '' })
}

async function submit() {
  if (!(await formRef.value?.validate().catch(() => false))) return
  if (form.newPassword && !form.oldPassword) {
    ElMessage.warning('修改密码需要填写当前密码')
    return
  }
  saving.value = true
  try {
    await auth.saveProfile(
      form.newPassword
        ? { nickname: form.nickname, oldPassword: form.oldPassword, newPassword: form.newPassword }
        : { nickname: form.nickname },
    )
    ElMessage.success('资料已更新')
    visible.value = false
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <el-dialog v-model="visible" title="个人中心" width="440px" @open="onOpen">
    <div class="who">
      <span class="avatar">{{ (auth.user?.nickname || auth.user?.username || 'U').slice(0, 1) }}</span>
      <div>
        <div class="nick">{{ auth.user?.nickname }}</div>
        <div class="meta sp-mono">@{{ auth.user?.username }} · {{ auth.isAdmin ? '管理员' : '普通用户' }}</div>
      </div>
    </div>
    <el-form ref="formRef" :model="form" :rules="rules" label-width="90px" label-position="left">
      <el-divider content-position="left">昵称</el-divider>
      <el-form-item label="昵称" prop="nickname"><el-input v-model="form.nickname" maxlength="32" /></el-form-item>
      <el-divider content-position="left">修改密码（不需要修改请留空）</el-divider>
      <el-form-item label="当前密码" prop="oldPassword"><el-input v-model="form.oldPassword" type="password" show-password /></el-form-item>
      <el-form-item label="新密码" prop="newPassword"><el-input v-model="form.newPassword" type="password" show-password /></el-form-item>
      <el-form-item label="确认新密码" prop="confirm"><el-input v-model="form.confirm" type="password" show-password /></el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.who {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 4px 0 14px;
}
.avatar {
  width: 44px;
  height: 44px;
  border-radius: 50%;
  background: var(--sp-accent);
  color: #fff;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 18px;
}
.nick {
  font-weight: 600;
}
.meta {
  color: var(--sp-text-2);
}
</style>
