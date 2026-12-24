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

const features = [
  { icon: '▦', label: '数据概览' },
  { icon: 'B', label: '基本信息' },
  { icon: '▩', label: '备货发运' },
  { icon: 'O', label: '订单列表' },
  { icon: '▤', label: '操作日志' },
]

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
    <!-- 背景层：网格 + 光晕 + 粒子 -->
    <div class="bg-grid" aria-hidden="true"></div>
    <div class="orb orb-a" aria-hidden="true"></div>
    <div class="orb orb-b" aria-hidden="true"></div>
    <div class="orb orb-c" aria-hidden="true"></div>
    <span v-for="n in 9" :key="n" :class="['particle', `p${n}`]" aria-hidden="true"></span>

    <div class="login-shell">
      <!-- 左侧：品牌与数据可视化 -->
      <section class="visual" aria-hidden="true">
        <div class="visual-brand">
          <span class="brand-mark">AMZ</span>
          <div>
            <h1>Amazon Data</h1>
            <p>运营数据分析平台</p>
          </div>
        </div>

        <h2 class="visual-title">让每一个运营决策<br />都有数据支撑</h2>

        <svg class="chart" viewBox="0 0 520 300" fill="none" xmlns="http://www.w3.org/2000/svg">
          <!-- 坐标网格 -->
          <g stroke="rgba(94,234,212,0.10)" stroke-width="1">
            <line x1="40" y1="40" x2="500" y2="40" />
            <line x1="40" y1="95" x2="500" y2="95" />
            <line x1="40" y1="150" x2="500" y2="150" />
            <line x1="40" y1="205" x2="500" y2="205" />
            <line x1="40" y1="260" x2="500" y2="260" />
          </g>
          <!-- 柱状图 -->
          <g>
            <rect class="bar b1" x="56" y="188" width="26" height="72" rx="4" />
            <rect class="bar b2" x="106" y="152" width="26" height="108" rx="4" />
            <rect class="bar b3" x="156" y="120" width="26" height="140" rx="4" />
            <rect class="bar b4" x="206" y="164" width="26" height="96" rx="4" />
            <rect class="bar b5" x="256" y="96" width="26" height="164" rx="4" />
            <rect class="bar b6" x="306" y="128" width="26" height="132" rx="4" />
            <rect class="bar b7" x="356" y="64" width="26" height="196" rx="4" />
            <rect class="bar b8" x="406" y="104" width="26" height="156" rx="4" />
          </g>
          <!-- 趋势线 -->
          <polyline
            class="trend"
            points="69,150 119,120 169,132 219,104 269,84 319,96 369,52 419,76 469,44"
            stroke="url(#lineGrad)"
            stroke-width="3"
            stroke-linecap="round"
            stroke-linejoin="round"
          />
          <!-- 折线端点 -->
          <circle class="dot d1" cx="69" cy="150" r="5" />
          <circle class="dot d2" cx="169" cy="132" r="5" />
          <circle class="dot d3" cx="269" cy="84" r="5" />
          <circle class="dot d4" cx="369" cy="52" r="5" />
          <circle class="dot d5" cx="469" cy="44" r="5" />
          <defs>
            <linearGradient id="lineGrad" x1="40" y1="0" x2="500" y2="0" gradientUnits="userSpaceOnUse">
              <stop stop-color="#38bdf8" />
              <stop offset="1" stop-color="#34d399" />
            </linearGradient>
            <linearGradient id="barGrad" x1="0" y1="0" x2="0" y2="1">
              <stop stop-color="#38bdf8" />
              <stop offset="1" stop-color="#2563eb" />
            </linearGradient>
          </defs>
          <!-- 扫描线 -->
          <line class="scan" x1="40" y1="30" x2="500" y2="30" stroke="rgba(56,189,248,0.55)" stroke-width="1.5" />
        </svg>

        <div class="feature-chips">
          <span v-for="f in features" :key="f.label" class="chip">
            <i>{{ f.icon }}</i>{{ f.label }}
          </span>
        </div>
      </section>

      <!-- 右侧：登录卡片 -->
      <section class="login-card">
        <div class="card-glow" aria-hidden="true"></div>
        <h2 class="card-title">欢迎回来</h2>
        <p class="card-subtitle">登录你的账号，继续数据分析工作</p>

        <el-alert v-if="errorMessage" :title="errorMessage" type="error" show-icon :closable="false" class="login-error" />

        <el-form label-position="top" class="login-form" @submit.prevent="submit">
          <el-form-item label="用户名">
            <div class="field">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" class="field-icon">
                <path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2" />
                <circle cx="12" cy="7" r="4" />
              </svg>
              <el-input v-model="form.username" size="large" placeholder="请输入登录账号" autocomplete="username" @keyup.enter="submit" />
            </div>
          </el-form-item>
          <el-form-item label="密码">
            <div class="field">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" class="field-icon">
                <rect x="3" y="11" width="18" height="11" rx="2" />
                <path d="M7 11V7a5 5 0 0 1 10 0v4" />
              </svg>
              <el-input
                v-model="form.password"
                size="large"
                type="password"
                show-password
                placeholder="请输入密码"
                autocomplete="current-password"
                @keyup.enter="submit"
              />
            </div>
          </el-form-item>
          <button type="submit" class="login-submit" :disabled="loading">
            <span v-if="!loading">登 录</span>
            <span v-else class="spinner" aria-label="登录中"></span>
          </button>
        </el-form>

        <p class="login-hint">账号由管理员在「基础设置 → 用户管理」中分配<br />忘记密码请联系管理员重置</p>
      </section>
    </div>
  </div>
</template>

<style scoped>
/* ============ 页面与背景 ============ */
.login-page {
  position: relative;
  display: flex;
  align-items: center;
  justify-content: center;
  height: 100vh;
  overflow: hidden;
  background: linear-gradient(135deg, #070d1a 0%, #0d1b33 45%, #0a2b4a 100%);
}

/* 科技感网格 */
.bg-grid {
  position: absolute;
  inset: -60px;
  background-image:
    linear-gradient(rgba(56, 189, 248, 0.07) 1px, transparent 1px),
    linear-gradient(90deg, rgba(56, 189, 248, 0.07) 1px, transparent 1px);
  background-size: 44px 44px;
  transform: perspective(600px) rotateX(38deg) scale(1.4);
  transform-origin: center 120%;
  mask-image: radial-gradient(ellipse 70% 60% at 50% 45%, #000 30%, transparent 75%);
  -webkit-mask-image: radial-gradient(ellipse 70% 60% at 50% 45%, #000 30%, transparent 75%);
  opacity: 0.55;
}

/* 光晕 */
.orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(80px);
  pointer-events: none;
}

.orb-a {
  width: 420px;
  height: 420px;
  left: -120px;
  top: -140px;
  background: radial-gradient(circle, rgba(37, 99, 235, 0.5), transparent 65%);
  animation: float-a 14s ease-in-out infinite alternate;
}

.orb-b {
  width: 360px;
  height: 360px;
  right: -100px;
  bottom: -120px;
  background: radial-gradient(circle, rgba(45, 212, 191, 0.35), transparent 65%);
  animation: float-b 16s ease-in-out infinite alternate;
}

.orb-c {
  width: 260px;
  height: 260px;
  left: 46%;
  top: 8%;
  background: radial-gradient(circle, rgba(56, 189, 248, 0.28), transparent 65%);
  animation: float-a 12s ease-in-out infinite alternate-reverse;
}

@keyframes float-a {
  from { transform: translate(0, 0) scale(1); }
  to { transform: translate(60px, 40px) scale(1.12); }
}

@keyframes float-b {
  from { transform: translate(0, 0) scale(1); }
  to { transform: translate(-50px, -36px) scale(1.1); }
}

/* 漂浮粒子 */
.particle {
  position: absolute;
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: #67e8f9;
  box-shadow: 0 0 8px rgba(103, 232, 249, 0.9);
  opacity: 0.7;
  animation: rise linear infinite;
}

.p1 { left: 12%; animation-duration: 13s; animation-delay: 0s; }
.p2 { left: 24%; animation-duration: 17s; animation-delay: 2s; }
.p3 { left: 33%; animation-duration: 11s; animation-delay: 4s; }
.p4 { left: 47%; animation-duration: 19s; animation-delay: 1s; }
.p5 { left: 58%; animation-duration: 14s; animation-delay: 6s; }
.p6 { left: 66%; animation-duration: 12s; animation-delay: 3s; }
.p7 { left: 74%; animation-duration: 18s; animation-delay: 5s; }
.p8 { left: 85%; animation-duration: 15s; animation-delay: 2.5s; }
.p9 { left: 93%; animation-duration: 16s; animation-delay: 7s; }

@keyframes rise {
  0% { transform: translateY(105vh) scale(0.6); opacity: 0; }
  12% { opacity: 0.75; }
  88% { opacity: 0.55; }
  100% { transform: translateY(-8vh) scale(1.15); opacity: 0; }
}

/* ============ 布局 ============ */
.login-shell {
  position: relative;
  z-index: 1;
  display: flex;
  align-items: stretch;
  gap: 56px;
  max-width: 1080px;
  width: calc(100% - 48px);
}

/* ============ 左侧可视化 ============ */
.visual {
  flex: 1.15;
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-width: 0;
}

.visual-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 34px;
}

.brand-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 46px;
  height: 34px;
  border-radius: 8px;
  background: linear-gradient(135deg, #2563eb, #22d3ee);
  color: #fff;
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.5px;
  box-shadow: 0 0 18px rgba(34, 211, 238, 0.45);
}

.visual-brand h1 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: 0.5px;
  color: #f1f5f9;
}

.visual-brand p {
  margin: 2px 0 0;
  font-size: 12px;
  color: #7d93b5;
}

.visual-title {
  margin: 0 0 26px;
  font-size: 30px;
  font-weight: 700;
  line-height: 1.45;
  letter-spacing: 1px;
  background: linear-gradient(90deg, #e2e8f0, #7dd3fc 55%, #34d399);
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

/* 图表动画 */
.chart {
  width: 100%;
  max-width: 520px;
  height: auto;
}

.bar {
  fill: url(#barGrad);
  opacity: 0.85;
  transform-origin: center bottom;
  transform: scaleY(0);
  animation: grow 0.9s cubic-bezier(0.22, 1, 0.36, 1) forwards;
}

.b1 { animation-delay: 0.1s; }
.b2 { animation-delay: 0.2s; }
.b3 { animation-delay: 0.3s; }
.b4 { animation-delay: 0.4s; }
.b5 { animation-delay: 0.5s; }
.b6 { animation-delay: 0.6s; }
.b7 { animation-delay: 0.7s; }
.b8 { animation-delay: 0.8s; }

@keyframes grow {
  from { transform: scaleY(0); }
  to { transform: scaleY(1); }
}

.trend {
  stroke-dasharray: 700;
  stroke-dashoffset: 700;
  animation: draw 1.6s ease-out 0.6s forwards;
}

@keyframes draw {
  to { stroke-dashoffset: 0; }
}

.dot {
  fill: #0d1b33;
  stroke: #38bdf8;
  stroke-width: 3;
  opacity: 0;
  animation: pop 0.4s ease-out forwards;
}

.d1 { animation-delay: 0.9s; }
.d2 { animation-delay: 1.05s; }
.d3 { animation-delay: 1.2s; }
.d4 { animation-delay: 1.35s; }
.d5 { animation-delay: 1.5s; }

@keyframes pop {
  from { opacity: 0; transform: scale(0.2); }
  to { opacity: 1; transform: scale(1); }
}

.scan {
  animation: scan 3.2s ease-in-out infinite;
  opacity: 0.75;
}

@keyframes scan {
  0%, 100% { transform: translateY(0); opacity: 0.15; }
  50% { transform: translateY(226px); opacity: 0.8; }
}

.feature-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 26px;
}

.chip {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  padding: 6px 14px;
  font-size: 12px;
  letter-spacing: 0.5px;
  color: #9fb6d9;
  background: rgba(56, 189, 248, 0.08);
  border: 1px solid rgba(56, 189, 248, 0.25);
  border-radius: 999px;
  backdrop-filter: blur(4px);
  transition: color 0.2s ease, border-color 0.2s ease, box-shadow 0.2s ease;
}

.chip:hover {
  color: #e2f4ff;
  border-color: rgba(56, 189, 248, 0.6);
  box-shadow: 0 0 14px rgba(56, 189, 248, 0.25);
}

.chip i {
  font-style: normal;
  font-size: 11px;
  color: #22d3ee;
}

/* ============ 右侧登录卡片 ============ */
.login-card {
  position: relative;
  flex: 1;
  max-width: 420px;
  padding: 40px 36px 28px;
  border-radius: 18px;
  background: rgba(13, 27, 51, 0.55);
  border: 1px solid rgba(148, 163, 184, 0.22);
  backdrop-filter: blur(18px);
  box-shadow: 0 24px 60px rgba(2, 8, 23, 0.55);
  overflow: hidden;
}

.card-glow {
  position: absolute;
  top: -70px;
  right: -70px;
  width: 220px;
  height: 220px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(34, 211, 238, 0.28), transparent 70%);
  filter: blur(30px);
  pointer-events: none;
}

.card-title {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 600;
  color: #f1f5f9;
  letter-spacing: 0.5px;
}

.card-subtitle {
  margin: 0 0 26px;
  font-size: 13px;
  color: #7d93b5;
}

.login-error {
  margin-bottom: 14px;
}

.login-form :deep(.el-form-item__label) {
  font-size: 13px;
  color: #94a9c9;
  letter-spacing: 0.3px;
}

/* 输入框：深色玻璃风 */
.field {
  position: relative;
  width: 100%;
}

.field-icon {
  position: absolute;
  left: 12px;
  top: 50%;
  transform: translateY(-50%);
  width: 16px;
  height: 16px;
  color: #5f7ba3;
  pointer-events: none;
  transition: color 0.2s ease;
  z-index: 2;
}

.field :deep(.el-input__wrapper) {
  background: rgba(7, 13, 26, 0.55);
  border: 1px solid rgba(148, 163, 184, 0.25);
  border-radius: 10px;
  box-shadow: none;
  padding-left: 36px;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.field :deep(.el-input__wrapper:hover),
.field :deep(.el-input__wrapper.is-focus) {
  border-color: rgba(56, 189, 248, 0.65);
  box-shadow: 0 0 0 3px rgba(56, 189, 248, 0.12);
}

.field :deep(.el-input__wrapper.is-focus) ~ .field-icon,
.field:focus-within .field-icon {
  color: #22d3ee;
}

.field :deep(.el-input__inner) {
  color: #e6edf7;
}

.field :deep(.el-input__inner::placeholder) {
  color: #56698c;
}

.field :deep(.el-input__password) {
  color: #5f7ba3;
}

/* 登录按钮：渐变 + 发光 */
.login-submit {
  width: 100%;
  height: 44px;
  margin-top: 8px;
  border: none;
  border-radius: 10px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 6px;
  color: #fff;
  cursor: pointer;
  background: linear-gradient(90deg, #2563eb 0%, #22d3ee 100%);
  background-size: 150% 100%;
  box-shadow: 0 6px 20px rgba(37, 99, 235, 0.45);
  transition: background-position 0.35s ease, box-shadow 0.25s ease, transform 0.15s ease;
}

.login-submit:hover:not(:disabled) {
  background-position: 100% 0;
  box-shadow: 0 8px 26px rgba(34, 211, 238, 0.45);
  transform: translateY(-1px);
}

.login-submit:active:not(:disabled) {
  transform: translateY(0);
}

.login-submit:disabled {
  cursor: not-allowed;
  filter: saturate(0.6) brightness(0.85);
}

.spinner {
  display: inline-block;
  width: 18px;
  height: 18px;
  border: 2px solid rgba(255, 255, 255, 0.35);
  border-top-color: #fff;
  border-radius: 50%;
  animation: spin 0.7s linear infinite;
  vertical-align: middle;
}

@keyframes spin {
  to { transform: rotate(360deg); }
}

.login-hint {
  margin: 20px 0 0;
  font-size: 12px;
  line-height: 1.8;
  text-align: center;
  color: #56698c;
}

/* ============ 响应式 ============ */
@media (max-width: 960px) {
  .visual {
    display: none;
  }

  .login-shell {
    justify-content: center;
  }

  .login-card {
    max-width: 420px;
  }
}

@media (max-width: 480px) {
  .login-shell {
    width: calc(100% - 32px);
  }

  .login-card {
    padding: 32px 24px 24px;
  }
}

/* 无障碍：跟随系统减少动效 */
@media (prefers-reduced-motion: reduce) {
  .orb,
  .particle,
  .scan,
  .spinner {
    animation: none;
  }

  .bar {
    animation-duration: 0.01s;
  }

  .trend,
  .dot {
    animation-duration: 0.01s;
    animation-delay: 0s;
  }
}
</style>