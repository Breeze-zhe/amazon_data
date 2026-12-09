<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const form = reactive({ username: '', password: '' })
const loading = ref(false)
const errorMessage = ref('')

async function submit() {
  if (loading.value) return
  errorMessage.value = ''
  if (!form.username.trim() || !form.password) {
    errorMessage.value = '请输入用户名和密码'
    return
  }
  loading.value = true
  try {
    const user = await auth.login(form.username.trim(), form.password)
    ElMessage.success(`欢迎回来，${user.real_name || user.username}`)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/overview'
    await router.replace(redirect.startsWith('/') ? redirect : '/overview')
  } catch (error) {
    errorMessage.value = (error as Error).message
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="login-page">
    <div class="login-card">
      <div class="brand">
        <span class="brand-mark">AMZ</span>
        <div>
          <h1>Amazon Data</h1>
          <p>运营数据分析平台</p>
        </div>
      </div>

      <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" class="login-error" />

      <el-form label-position="top" class="login-form" @submit.prevent="submit">
        <el-form-item label="用户名">
          <el-input v-model="form.username" size="large" placeholder="请输入登录账号" autocomplete="username" @keyup.enter="submit" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            size="large"
            type="password"
            show-password
            placeholder="请输入密码"
            autocomplete="current-password"
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-button type="primary" size="large" class="login-submit" :loading="loading" @click="submit">登录</el-button>
      </el-form>

      <p class="login-hint">账号由管理员在「基础设置 → 用户管理」中分配，忘记密码请联系管理员重置。</p>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100vh;
  background: radial-gradient(circle at 20% 20%, #2c3a4f 0%, #161d27 55%, #0d1218 100%);
}

.login-card {
  width: 380px;
  padding: 32px 32px 24px;
  background: #fff;
  border-radius: 14px;
  box-shadow: 0 24px 60px rgba(8, 12, 20, 0.45);
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 20px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 44px;
  height: 32px;
  border-radius: 7px;
  background: #2f6fed;
  color: #fff;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.5px;
}

.brand h1 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1f2733;
}

.brand p {
  margin: 2px 0 0;
  font-size: 12px;
  color: #909399;
}

.login-error {
  margin-bottom: 12px;
}

.login-form :deep(.el-form-item__label) {
  font-size: 13px;
  color: #606266;
}

.login-submit {
  width: 100%;
  margin-top: 6px;
}

.login-hint {
  margin: 18px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: #a8abb2;
}
</style>