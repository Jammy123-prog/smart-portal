<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Lock, User } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const REMEMBER_KEY = 'sp_remember_user'
const form = reactive({ username: localStorage.getItem(REMEMBER_KEY) || '', password: '' })
const remember = ref(!!localStorage.getItem(REMEMBER_KEY))
const loading = ref(false)
const capsOn = ref(false)

function onCaps(e: KeyboardEvent) {
  capsOn.value = e.getModifierState('CapsLock')
}

async function submit() {
  if (loading.value) return
  loading.value = true
  try {
    await auth.login(form.username.trim(), form.password)
    if (remember.value) localStorage.setItem(REMEMBER_KEY, form.username.trim())
    else localStorage.removeItem(REMEMBER_KEY)
    router.push((route.query.redirect as string) || '/workbench')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login">
    <div class="box sp-card">
      <div class="brand"><span class="logo">SP</span>{{ auth.brand }}</div>
      <el-form @submit.prevent="submit">
        <el-form-item>
          <el-input v-model="form.username" placeholder="用户名" size="large" autocomplete="username" clearable>
            <template #prefix><el-icon><User /></el-icon></template>
          </el-input>
        </el-form-item>
        <el-form-item>
          <el-input
            v-model="form.password"
            type="password"
            placeholder="密码"
            size="large"
            show-password
            autocomplete="current-password"
            @keyup.enter="submit"
            @keyup="onCaps"
            @keydown="onCaps"
          >
            <template #prefix><el-icon><Lock /></el-icon></template>
          </el-input>
        </el-form-item>
        <div class="row">
          <el-checkbox v-model="remember" label="记住用户名" />
        </div>
        <el-button
          type="primary"
          size="large"
          class="submit"
          :loading="loading"
          :disabled="!form.username || !form.password"
          @click="submit"
        >
          登录
        </el-button>
        <div v-if="capsOn" class="caps">大写锁定已开启</div>
      </el-form>
      <p class="hint">默认账号 admin / admin123</p>
    </div>
  </div>
</template>

<style scoped>
.login {
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: radial-gradient(ellipse at top, #14202e 0%, var(--sp-bg) 60%);
}
.box {
  width: 360px;
  padding: 36px 36px 24px;
}
.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 20px;
  font-weight: 600;
  margin-bottom: 24px;
}
.logo {
  color: var(--sp-accent);
  font-weight: 900;
}
.submit {
  width: 100%;
}
.row {
  margin: -6px 0 14px;
}
.caps {
  margin-top: 10px;
  text-align: center;
  font-size: 12px;
  color: #e6a23c;
}
.hint {
  color: var(--sp-text-2);
  font-size: 12px;
  text-align: center;
  margin: 14px 0 0;
}
</style>
