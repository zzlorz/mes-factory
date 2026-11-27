<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  BadgeCheck,
  CreditCard,
  Factory,
  KeyRound,
  Lock,
  Moon,
  ShieldCheck,
  Sun,
  UserCheck
} from 'lucide-vue-next'
import type { DemoAccount } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { authNotice, useAuth } from '../composables/useAuth'

const props = defineProps<{
  currentTheme: 'light' | 'dark'
}>()

const emit = defineEmits<{
  (e: 'toggle-theme'): void
  (e: 'authenticated'): void
}>()

const { setSession } = useAuth()

const empNo = ref('admin')
const password = ref('123456')
const loading = ref(false)
const errorMsg = ref('')
const demoAccounts = ref<DemoAccount[]>([])

async function loadDemos() {
  try {
    demoAccounts.value = await mesApi.listDemoAccounts()
  } catch {
    demoAccounts.value = []
  }
}

async function handlePasswordLogin() {
  loading.value = true
  errorMsg.value = ''
  try {
    const res = await mesApi.login(empNo.value, password.value)
    setSession(res.token, res.user, res.authChannel)
    emit('authenticated')
  } catch (err: any) {
    errorMsg.value = err.message
  } finally {
    loading.value = false
  }
}

async function handleBadgeSwipe(acc: DemoAccount) {
  loading.value = true
  errorMsg.value = ''
  try {
    const res = await mesApi.badgeLogin(acc.badgeCode)
    setSession(res.token, res.user, res.authChannel)
    emit('authenticated')
  } catch (err: any) {
    errorMsg.value = err.message
  } finally {
    loading.value = false
  }
}

onMounted(loadDemos)
</script>

<template>
  <div class="login-page">
    <div class="login-topbar">
      <div class="brand-row">
        <div class="brand-badge">
          <Factory :size="20" />
        </div>
        <div>
          <div class="brand-title">智造 MES 工业全栈管控平台</div>
          <div class="text-xs text-secondary">L1-L3 生产执行 · 三级配方 · 权限双轨安全门禁</div>
        </div>
      </div>

      <button class="theme-btn" @click="emit('toggle-theme')">
        <Sun v-if="props.currentTheme === 'light'" :size="14" class="text-amber" />
        <Moon v-else :size="14" class="text-cyan" />
        <span>{{ props.currentTheme === 'light' ? '浅色模式' : '暗色模式' }}</span>
      </button>
    </div>

    <div class="login-grid">
      <!-- 左侧：工号密码认证 -->
      <div class="panel auth-card">
        <div class="card-head">
          <div class="head-icon"><KeyRound :size="18" class="text-cyan" /></div>
          <div>
            <div class="card-title">工程师 / 调度员账号登录</div>
            <div class="text-xs text-secondary mt-1">基于 PBKDF2 加盐哈希 + HS256 JWT 无状态令牌鉴权</div>
          </div>
        </div>

        <div v-if="authNotice" class="alert-box info">
          <ShieldCheck :size="15" />
          <div>{{ authNotice }}</div>
        </div>
        <div v-if="errorMsg" class="alert-box error">
          <Lock :size="15" />
          <div>{{ errorMsg }}</div>
        </div>

        <form class="auth-form" @submit.prevent="handlePasswordLogin">
          <div class="field-item">
            <label class="field-label">工号 (EmpNo)</label>
            <input v-model="empNo" class="input mono" placeholder="如 admin / pe01 / qe01 / op01" required />
          </div>
          <div class="field-item">
            <label class="field-label">登录密码 (演示账号统一默认 123456)</label>
            <input v-model="password" type="password" class="input mono" placeholder="请输入密码" required />
          </div>
          <button type="submit" class="btn btn-primary login-submit" :disabled="loading">
            <UserCheck :size="15" />
            <span>{{ loading ? '安全认证中...' : '登录 MES 管控台' }}</span>
          </button>
        </form>

        <div class="dual-track-note">
          <ShieldCheck :size="14" class="text-running" />
          <span>
            <strong>人机双轨隔离</strong>：人工操作采用 JWT 会话控制菜单、高危按钮及产线数据域；车间上位机 SCADA 与边缘网关采用独立
            <code class="mono text-cyan">X-Device-Token</code> 通道，7×24 小时不断线。
          </span>
        </div>
      </div>

      <!-- 右侧：车间 RFID 刷卡切班体验 -->
      <div class="panel badge-card">
        <div class="card-head">
          <div class="head-icon icon-green"><CreditCard :size="18" class="text-running" /></div>
          <div>
            <div class="card-title">车间 RFID 工牌模拟刷卡上岗</div>
            <div class="text-xs text-secondary mt-1">点击下方任一岗位工牌即刻刷卡登录，直观体验不同岗位权限与产线数据隔离效果</div>
          </div>
        </div>

        <div class="badge-grid">
          <button
            v-for="acc in demoAccounts"
            :key="acc.empNo"
            type="button"
            class="rfid-chip"
            :disabled="loading"
            @click="handleBadgeSwipe(acc)"
          >
            <div class="rfid-top">
              <span class="mono font-bold text-primary">{{ acc.empNo }}</span>
              <span class="badge badge-cyan mono">{{ acc.roles.join(',') }}</span>
            </div>
            <div class="rfid-name">{{ acc.displayName }}</div>
            <div class="rfid-meta">
              <span class="mono text-xs text-muted">{{ acc.badgeCode }}</span>
              <span
                class="scope-pill mono"
                :class="acc.lineScope === 'ALL' ? 'scope-all' : 'scope-line'"
              >
                产线域: {{ acc.lineScope }}
              </span>
            </div>
            <div class="rfid-action text-xs text-cyan">
              <BadgeCheck :size="12" />
              <span>点击刷卡上岗</span>
            </div>
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.login-page {
  min-height: 100vh;
  background: var(--bg-canvas);
  display: flex;
  flex-direction: column;
  padding: 20px 28px;
  gap: 24px;
}

.login-topbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  max-width: 1120px;
  width: 100%;
  margin: 0 auto;
}

.brand-row {
  display: flex;
  align-items: center;
  gap: 12px;
}

.brand-badge {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  background: linear-gradient(135deg, #0284c7 0%, #2563eb 100%);
  color: #ffffff;
  display: flex;
  align-items: center;
  justify-content: center;
  box-shadow: 0 4px 12px rgba(2, 132, 199, 0.3);
}

.brand-title {
  font-size: 16px;
  font-weight: 700;
  color: var(--text-primary);
}

.theme-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border-radius: 7px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-card);
  color: var(--text-primary);
  font-size: 12px;
  cursor: pointer;
}

.theme-btn:hover {
  border-color: var(--accent-cyan);
}

.login-grid {
  max-width: 1120px;
  width: 100%;
  margin: auto;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.35fr);
  gap: 20px;
  align-items: stretch;
}

.auth-card, .badge-card {
  padding: 24px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.card-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.head-icon {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  background: var(--accent-cyan-subtle);
  border: 1px solid var(--border-accent);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.icon-green {
  background: var(--status-running-bg);
  border-color: var(--status-running-border);
}

.card-title {
  font-size: 15px;
  font-weight: 700;
  color: var(--text-primary);
}

.auth-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.field-item {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.field-label {
  font-size: 12px;
  font-weight: 500;
  color: var(--text-secondary);
}

.login-submit {
  padding: 10px 16px;
  font-size: 14px;
  margin-top: 4px;
}

.dual-track-note {
  margin-top: auto;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 10px 12px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.5;
}

.badge-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.rfid-chip {
  text-align: left;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 6px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.rfid-chip:hover:not(:disabled) {
  border-color: var(--accent-cyan);
  background: var(--bg-card-hover);
  transform: translateY(-2px);
  box-shadow: var(--shadow-card);
}

.rfid-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
}

.text-primary {
  color: var(--text-primary);
}

.rfid-name {
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.rfid-meta {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}

.scope-pill {
  font-size: 10.5px;
  padding: 1px 6px;
  border-radius: 4px;
}

.scope-all {
  background: var(--status-running-bg);
  color: var(--text-running);
}

.scope-line {
  background: var(--status-idle-bg);
  color: var(--text-amber);
}

.rfid-action {
  display: flex;
  align-items: center;
  gap: 4px;
  font-weight: 500;
  margin-top: 2px;
}

@media (max-width: 960px) {
  .login-grid {
    grid-template-columns: 1fr;
  }
  .badge-grid {
    grid-template-columns: 1fr;
  }
}
</style>
