<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  Activity,
  BarChart3,
  ChevronLeft,
  ChevronRight,
  ClipboardList,
  Clock,
  Cpu,
  Factory,
  Layers,
  LogOut,
  Menu,
  Moon,
  Play,
  QrCode,
  ScanLine,
  ShieldCheck,
  Sun,
  UserCheck,
  Workflow,
  Wrench
} from 'lucide-vue-next'
import WorkshopTwinView from './components/WorkshopTwinView.vue'
import ProcessRouteDesigner from './components/ProcessRouteDesigner.vue'
import WipPassTerminal from './components/WipPassTerminal.vue'
import TelemetryWaveformPanel from './components/TelemetryWaveformPanel.vue'
import WorkOrderPanel from './components/WorkOrderPanel.vue'
import RecipePyramidPanel from './components/RecipePyramidPanel.vue'
import ScadaExecutionTracePanel from './components/ScadaExecutionTracePanel.vue'
import FeedingPokaYokePanel from './components/FeedingPokaYokePanel.vue'
import EquipmentAndonPanel from './components/EquipmentAndonPanel.vue'
import QualityAnalyticsPanel from './components/QualityAnalyticsPanel.vue'
import IamManagementPanel from './components/IamManagementPanel.vue'
import LoginView from './components/LoginView.vue'
import type { GatewayStatus, TwinOverview } from './types/mes'
import { mesApi } from './api/mesApi'
import { useAuth } from './composables/useAuth'

export type TabKey =
  | 'twin'
  | 'equipment'
  | 'quality'
  | 'pyramid'
  | 'workorder'
  | 'execution'
  | 'feeding'
  | 'route'
  | 'wip'
  | 'telemetry'
  | 'iam'

interface MenuItem {
  key: TabKey
  label: string
  icon: any
  module: 'twin' | 'recipe' | 'execution' | 'iam'
  permission: string
  desc: string
  badge?: string
}

const isCollapsed = ref(true)
const activeTab = ref<TabKey>('pyramid')
const overview = ref<TwinOverview | null>(null)
const liveGateway = ref<GatewayStatus | null>(null)
const wsConnected = ref(false)
const lastError = ref('')
const currentTime = ref('')
const currentTheme = ref<'light' | 'dark'>(
  (localStorage.getItem('mes_theme') as 'light' | 'dark') || 'light'
)
let timer: any = null
let ws: WebSocket | null = null

function applyTheme(theme: 'light' | 'dark') {
  currentTheme.value = theme
  localStorage.setItem('mes_theme', theme)
  document.documentElement.setAttribute('data-theme', theme)
  if (theme === 'light') {
    document.documentElement.classList.add('theme-light')
    document.documentElement.classList.remove('theme-dark')
  } else {
    document.documentElement.classList.add('theme-dark')
    document.documentElement.classList.remove('theme-light')
  }
  window.dispatchEvent(new CustomEvent('mes-theme-changed', { detail: { theme } }))
}

function toggleTheme() {
  applyTheme(currentTheme.value === 'light' ? 'dark' : 'light')
}

// 必须在组件 setup 阶段同步应用主题，保证子组件 mount 绘制 Canvas/SVG 时能立即读取正确的 data-theme
applyTheme(currentTheme.value)

const { isAuthenticated, authUser, authChannel, updateUser, clearSession, hasPermission } = useAuth()

const menuGroups = [
  {
    id: 'twin',
    name: '车间监视与数字孪生',
    icon: Factory,
    items: [
      {
        key: 'twin',
        label: '2D 车间数字孪生',
        icon: Cpu,
        module: 'twin',
        permission: 'view:twin',
        desc: 'WS-A1 车间设备运行状态、温度扭矩遥测与实时 OEE / FPY 综合看板'
      },
      {
        key: 'equipment',
        label: '工装寿命与停机Andon',
        icon: Wrench,
        module: 'twin',
        permission: 'view:equipment',
        desc: '工装模具使用次数/超期预警、标准故障对策库与现场 Andon 停机闭环'
      },
      {
        key: 'quality',
        label: '质量FPY与OEE分析',
        icon: BarChart3,
        module: 'twin',
        permission: 'view:quality',
        desc: '产线 OEE/FPY 对标、7日良率曲线、缺陷 Pareto 与单站返工报废处置'
      },
      {
        key: 'telemetry',
        label: '高频波形与断网续传',
        icon: Activity,
        module: 'twin',
        permission: 'view:telemetry',
        desc: 'L2 边缘网关采集、Store & Forward 离线环形缓冲与 800pts 高频波形压缩'
      }
    ] as MenuItem[]
  },
  {
    id: 'recipe',
    name: '工艺配方与工单排产',
    icon: Layers,
    items: [
      {
        key: 'pyramid',
        label: '三级配方与工艺链',
        icon: Layers,
        module: 'recipe',
        permission: 'view:pyramid',
        desc: 'Production → Spec → Project 三级配方金字塔与 5 大工艺链约束校验'
      },
      {
        key: 'workorder',
        label: '工单排产与配方下发',
        icon: ClipboardList,
        module: 'recipe',
        permission: 'view:workorder',
        desc: '多工单优先级排产、清线防混料连锁控制与 SCADA 全线配方下发'
      },
      {
        key: 'route',
        label: 'AntV X6 工艺路线编排',
        icon: Workflow,
        module: 'recipe',
        permission: 'view:route',
        desc: '基于 AntV X6 拖拽式工艺路径编排与前置工序拓扑编译'
      }
    ] as MenuItem[]
  },
  {
    id: 'execution',
    name: '生产执行与追溯台',
    icon: QrCode,
    items: [
      {
        key: 'execution',
        label: '上位机进出站与追溯',
        icon: Play,
        module: 'execution',
        permission: 'view:execution',
        desc: 'LabVIEW/SCADA 20位条码首站进站打码、多工序分库路由与烘烤保温校验'
      },
      {
        key: 'feeding',
        label: '上料防错与振动盘',
        icon: ScanLine,
        module: 'execution',
        permission: 'view:feeding',
        desc: 'Spec 物料/保质期扫码防错校验、振动盘三级水位预警与缺料停机联锁'
      },
      {
        key: 'wip',
        label: '扫码过站状态机终端',
        icon: QrCode,
        module: 'execution',
        permission: 'view:wip',
        desc: '扫码枪/RFID 过站终端、RequestID 幂等防重与严格工艺防跳站拦截'
      }
    ] as MenuItem[]
  },
  {
    id: 'iam',
    name: '安全治理与权限审计',
    icon: ShieldCheck,
    items: [
      {
        key: 'iam',
        label: '用户权限与审计中心',
        icon: UserCheck,
        module: 'iam',
        permission: 'view:iam',
        desc: 'RBAC 五大角色矩阵、RFID 工牌/账号管理、L1 机器密钥双通道与合规审计追踪'
      }
    ] as MenuItem[]
  }
]

const visibleMenuGroups = computed(() => {
  return menuGroups
    .map((group) => ({
      ...group,
      items: group.items.filter((item) => hasPermission(item.permission))
    }))
    .filter((group) => group.items.length > 0)
})

const currentItem = computed(() => {
  for (const g of visibleMenuGroups.value) {
    const found = g.items.find((item) => item.key === activeTab.value)
    if (found) return found
  }
  return visibleMenuGroups.value[0]?.items[0] || menuGroups[0].items[0]
})

const currentGroup = computed(() => {
  return (
    visibleMenuGroups.value.find((g) => g.id === currentItem.value.module) ||
    visibleMenuGroups.value[0] ||
    menuGroups[0]
  )
})

let manualWsClose = false
let wsRetryTimer: any = null

function ensureAccessibleTab() {
  const groups = visibleMenuGroups.value
  if (groups.length === 0) return
  const exists = groups.some((g) => g.items.some((item) => item.key === activeTab.value))
  if (!exists) {
    activeTab.value = groups[0].items[0].key
  }
}

function toggleSidebar() {
  isCollapsed.value = !isCollapsed.value
}

function selectTab(key: TabKey) {
  activeTab.value = key
  isCollapsed.value = true
}

function handleEscapeKey(e: KeyboardEvent) {
  if (e.key === 'Escape' && !isCollapsed.value) {
    isCollapsed.value = true
  }
}

function updateClock() {
  const d = new Date()
  currentTime.value = d.toLocaleTimeString('zh-CN', { hour12: false })
}

async function fetchOverview() {
  if (!isAuthenticated.value) return
  try {
    overview.value = await mesApi.getTwinOverview()
    lastError.value = ''
  } catch (err: any) {
    lastError.value = '后端服务连接异常: ' + err.message
  }
}

function disconnectWs() {
  manualWsClose = true
  if (wsRetryTimer) {
    clearTimeout(wsRetryTimer)
    wsRetryTimer = null
  }
  ws?.close()
  ws = null
  wsConnected.value = false
}

function connectWs() {
  if (!isAuthenticated.value) return
  if (wsRetryTimer) {
    clearTimeout(wsRetryTimer)
    wsRetryTimer = null
  }
  manualWsClose = false
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  const wsUrl = `${protocol}//${window.location.host}/ws/telemetry`
  ws = new WebSocket(wsUrl)
  ws.onopen = () => {
    wsConnected.value = true
  }
  ws.onclose = () => {
    wsConnected.value = false
    if (!manualWsClose && isAuthenticated.value) {
      wsRetryTimer = setTimeout(connectWs, 3000)
    }
  }
  ws.onmessage = (evt) => {
    try {
      const msg = JSON.parse(evt.data)
      if (msg.type === 'TELEMETRY_TICK' && overview.value) {
        liveGateway.value = {
          gatewayOffline: Boolean(msg.gatewayOffline),
          bufferedCount: Number(msg.bufferedCount || 0),
          lastFlushCount: liveGateway.value?.lastFlushCount || 0,
          wsClients: 1
        }
        const snapMap = new Map<string, any>()
        for (const s of msg.stations || []) {
          snapMap.set(s.stationCode, s)
        }
        overview.value.stations = overview.value.stations.map((st) => {
          const snap = snapMap.get(st.stationCode)
          if (!snap) return st
          return {
            ...st,
            status: snap.status,
            currentTemp: snap.temp,
            currentTorque: snap.torque,
            cycleCount: snap.cycleCount
          }
        })
      }
    } catch {
      // ignore
    }
  }
}

async function enterWorkspace() {
  if (!isAuthenticated.value) return
  try {
    const freshUser = await mesApi.getMe()
    updateUser(freshUser)
  } catch {
    return
  }
  ensureAccessibleTab()
  await fetchOverview()
  if (!ws || ws.readyState === WebSocket.CLOSED || ws.readyState === WebSocket.CLOSING) {
    connectWs()
  }
}

async function onAuthenticated() {
  await enterWorkspace()
}

async function handleLogout() {
  try {
    await mesApi.logout()
  } catch {
    // ignore
  }
  disconnectWs()
  overview.value = null
  lastError.value = ''
  clearSession('已安全退出或交接班，请使用工号密码或 RFID 工牌重新登录')
}

watch(isAuthenticated, (authed) => {
  if (!authed) {
    disconnectWs()
    overview.value = null
    lastError.value = ''
  }
})

onMounted(() => {
  applyTheme(currentTheme.value)
  updateClock()
  timer = setInterval(updateClock, 1000)
  window.addEventListener('keydown', handleEscapeKey)
  if (isAuthenticated.value) {
    enterWorkspace()
  }
})

onBeforeUnmount(() => {
  clearInterval(timer)
  window.removeEventListener('keydown', handleEscapeKey)
  disconnectWs()
})
</script>

<template>
  <LoginView
    v-if="!isAuthenticated"
    :current-theme="currentTheme"
    @toggle-theme="toggleTheme"
    @authenticated="onAuthenticated"
  />
  <div v-else class="app-layout" :class="{ 'sidebar-collapsed': isCollapsed }">
    <!-- ==================== 左侧传统菜单栏 (Left Sidebar) ==================== -->
    <aside class="sidebar">
      <!-- 顶部系统品牌标识 -->
      <div class="sidebar-brand">
        <div class="brand-logo">
          <Factory :size="20" />
        </div>
        <div class="brand-title-wrap" v-if="!isCollapsed">
          <div class="brand-name">智造 MES 平台</div>
          <div class="brand-tag">工业全栈管控 · L1-L3</div>
        </div>
      </div>

      <!-- 垂直分类导航菜单 -->
      <nav class="sidebar-nav">
        <div v-for="group in visibleMenuGroups" :key="group.id" class="nav-group-section">
          <!-- 分类分组标题 (展开时显示) -->
          <div class="group-title" v-if="!isCollapsed">
            <component :is="group.icon" :size="12" class="group-icon" />
            <span>{{ group.name }}</span>
          </div>
          <!-- 分组分割线 (折叠时提示) -->
          <div class="group-divider" v-else></div>

          <!-- 分组内菜单项 -->
          <ul class="nav-list">
            <li
              v-for="item in group.items"
              :key="item.key"
              class="nav-item"
              :class="{ active: activeTab === item.key }"
              :title="isCollapsed ? item.label : undefined"
              @click="selectTab(item.key)"
            >
              <div class="item-icon-wrapper">
                <component :is="item.icon" :size="16" />
              </div>
              <span class="item-label" v-if="!isCollapsed">{{ item.label }}</span>
              <span class="active-indicator" v-if="activeTab === item.key"></span>
            </li>
          </ul>
        </div>
      </nav>

      <!-- 底部折叠收起按钮与版本号 -->
      <div class="sidebar-footer">
        <button
          class="collapse-btn"
          @click="toggleSidebar"
          :title="isCollapsed ? '展开悬浮菜单' : '收起左侧菜单'"
        >
          <ChevronLeft v-if="!isCollapsed" :size="16" />
          <ChevronRight v-else :size="16" />
          <span v-if="!isCollapsed" class="text-xs">收起侧栏</span>
        </button>
        <div class="version-chip mono" v-if="!isCollapsed">
          v1.0 · Smart MES
        </div>
      </div>
    </aside>

    <!-- 悬浮展开态遮罩：点击主内容任意区域即可自动收起侧栏 -->
    <div
      v-if="!isCollapsed"
      class="sidebar-backdrop"
      @click="isCollapsed = true"
    ></div>

    <!-- ==================== 右侧主体内容区域 (Right Main Area) ==================== -->
    <div class="main-wrapper">
      <!-- 顶部信息与面包屑状态栏 (Top Navbar) -->
      <header class="top-header">
        <div class="header-left">
          <button
            class="header-toggle-btn"
            @click="toggleSidebar"
            :title="isCollapsed ? '展开菜单' : '收起菜单'"
          >
            <Menu :size="17" />
          </button>

          <!-- 面包屑导航 -->
          <div class="breadcrumb">
            <span class="bc-group">{{ currentGroup.name }}</span>
            <ChevronRight :size="13" class="bc-sep" />
            <span class="bc-item font-bold text-cyan">{{ currentItem.label }}</span>
          </div>

          <!-- 场景简要说明 -->
          <span class="header-desc-text">
            {{ currentItem.desc }}
          </span>
        </div>

        <!-- 顶部右侧系统状态挂件 -->
        <div class="header-right">
          <!-- 当前登录人身份与数据域指示 -->
          <div v-if="authUser" class="user-session-pill">
            <UserCheck :size="13" class="text-cyan" />
            <span class="user-name font-bold">{{ authUser.displayName }}</span>
            <span class="user-emp mono text-muted">{{ authUser.empNo }}</span>
            <span class="user-role-tag mono">{{ authUser.roles.join(',') }}</span>
            <span class="user-scope-tag mono" :title="'当前产线数据域: ' + authUser.lineScope">
              {{ authUser.lineScope === 'ALL' ? '全厂域' : authUser.lineScope }}
            </span>
            <span v-if="authChannel === 'BADGE_SWIPE'" class="user-badge-tag">工牌</span>
            <button
              class="logout-chip-btn"
              title="退出登录或刷 RFID 工牌交接班"
              @click="handleLogout"
            >
              <LogOut :size="12" />
              <span>切班</span>
            </button>
          </div>

          <!-- 浅色/深色主题切换按钮 -->
          <button
            class="theme-toggle-btn"
            @click="toggleTheme"
            :title="currentTheme === 'light' ? '切换为工业暗色模式' : '切换为现代浅色模式'"
          >
            <Sun v-if="currentTheme === 'light'" :size="14" class="theme-sun-icon" />
            <Moon v-else :size="14" class="theme-moon-icon" />
            <span class="theme-text">{{ currentTheme === 'light' ? '浅色模式' : '暗色模式' }}</span>
          </button>

          <!-- 实时时钟 -->
          <div class="status-pill">
            <Clock :size="13" class="text-muted" />
            <span class="mono">{{ currentTime }}</span>
          </div>
        </div>
      </header>

      <!-- 核心页面视图挂载区 (Content Body) -->
      <main class="content-body">
        <div v-if="lastError" class="alert-box error mb-3">
          <strong>系统提示：</strong> {{ lastError }}
        </div>

        <WorkshopTwinView
          v-if="activeTab === 'twin'"
          :overview="overview"
          @refresh="fetchOverview"
        />
        <EquipmentAndonPanel
          v-else-if="activeTab === 'equipment'"
          :stations="overview?.stations || []"
          @refresh="fetchOverview"
        />
        <QualityAnalyticsPanel
          v-else-if="activeTab === 'quality'"
          :stations="overview?.stations || []"
          @refresh="fetchOverview"
        />
        <RecipePyramidPanel
          v-else-if="activeTab === 'pyramid'"
          :stations="overview?.stations || []"
          :lines="overview?.lines || []"
          @refresh="fetchOverview"
        />
        <WorkOrderPanel
          v-else-if="activeTab === 'workorder'"
          :lines="overview?.lines || []"
          @refresh="fetchOverview"
        />
        <ScadaExecutionTracePanel
          v-else-if="activeTab === 'execution'"
          :lines="overview?.lines || []"
          @refresh="fetchOverview"
        />
        <FeedingPokaYokePanel
          v-else-if="activeTab === 'feeding'"
          @refresh="fetchOverview"
        />
        <ProcessRouteDesigner
          v-else-if="activeTab === 'route'"
          :stations="overview?.stations || []"
        />
        <WipPassTerminal
          v-else-if="activeTab === 'wip'"
          :stations="overview?.stations || []"
          @refresh="fetchOverview"
        />
        <TelemetryWaveformPanel
          v-else-if="activeTab === 'telemetry'"
          :live-gateway="liveGateway"
          :ws-connected="wsConnected"
        />
        <IamManagementPanel
          v-else-if="activeTab === 'iam'"
          :lines="overview?.lines || []"
        />
      </main>
    </div>
  </div>
</template>

<style scoped>
.app-layout {
  position: relative;
  display: flex;
  height: 100vh;
  width: 100vw;
  overflow: hidden;
  padding-left: 64px;
  box-sizing: border-box;
  background: var(--bg-canvas);
}

/* ==================== 1. 左侧浮动抽屉式侧边栏 ==================== */
.sidebar {
  position: fixed;
  top: 0;
  bottom: 0;
  left: 0;
  width: 244px;
  height: 100vh;
  background: var(--bg-surface);
  border-right: 1px solid var(--border-strong);
  box-shadow: 12px 0 36px rgba(15, 23, 42, 0.22);
  display: flex;
  flex-direction: column;
  flex-shrink: 0;
  transition: width 0.2s cubic-bezier(0.16, 1, 0.3, 1), box-shadow 0.2s ease;
  z-index: 60;
}

.sidebar-collapsed .sidebar {
  width: 64px;
  border-right: 1px solid var(--border-subtle);
  box-shadow: none;
}

.sidebar-collapsed .sidebar-footer {
  justify-content: center;
  padding: 0 8px;
}

.sidebar-backdrop {
  position: fixed;
  inset: 0;
  z-index: 50;
  background: rgba(15, 23, 42, 0.08);
  cursor: pointer;
}

/* 侧边栏品牌区域 */
.sidebar-brand {
  height: 56px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 16px;
  border-bottom: 1px solid var(--border-subtle);
  background: var(--bg-surface);
}

.brand-logo {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: linear-gradient(135deg, #0284c7 0%, #2563eb 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  flex-shrink: 0;
  box-shadow: 0 2px 8px rgba(2, 132, 199, 0.35);
}

.brand-title-wrap {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  white-space: nowrap;
}

.brand-name {
  font-size: 14.5px;
  font-weight: 700;
  color: var(--text-primary);
  letter-spacing: 0.02em;
}

.brand-tag {
  font-size: 11px;
  color: var(--text-secondary);
}

/* 导航项列表 */
.sidebar-nav {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 12px 8px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.nav-group-section {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.group-title {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  font-size: 11px;
  font-weight: 600;
  color: var(--text-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}

.group-icon {
  color: var(--text-dim);
}

.group-divider {
  height: 1px;
  background: rgba(148, 163, 184, 0.1);
  margin: 6px 4px;
}

.nav-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 12px;
  border-radius: 8px;
  color: var(--text-secondary);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  position: relative;
  transition: all 0.16s ease;
  user-select: none;
  white-space: nowrap;
}

.sidebar-collapsed .nav-item {
  justify-content: center;
  padding: 10px;
}

.item-icon-wrapper {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  transition: transform 0.15s ease;
}

.item-label {
  overflow: hidden;
  text-overflow: ellipsis;
}

.nav-item:hover {
  color: var(--text-primary);
  background: var(--bg-card-hover);
}

.nav-item:hover .item-icon-wrapper {
  transform: scale(1.08);
}

.nav-item.active {
  color: var(--accent-cyan);
  background: var(--accent-cyan-subtle);
  font-weight: 600;
  box-shadow: var(--shadow-sm);
}

.nav-item.active .item-icon-wrapper {
  color: var(--accent-cyan);
}

.active-indicator {
  position: absolute;
  left: 0;
  top: 6px;
  bottom: 6px;
  width: 3px;
  border-radius: 0 3px 3px 0;
  background: var(--accent-cyan);
}

/* 侧边栏底部 */
.sidebar-footer {
  height: 48px;
  padding: 0 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-top: 1px solid var(--border-subtle);
  background: var(--bg-surface);
}

.collapse-btn {
  display: flex;
  align-items: center;
  gap: 6px;
  background: transparent;
  border: none;
  color: var(--text-secondary);
  cursor: pointer;
  padding: 6px 8px;
  border-radius: 6px;
  transition: all 0.15s;
}

.collapse-btn:hover {
  color: var(--text-primary);
  background: var(--bg-card-hover);
}

.version-chip {
  font-size: 11px;
  color: var(--text-dim);
}

/* ==================== 2. 右侧主体区域 ==================== */
.main-wrapper {
  flex: 1;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-width: 0;
  overflow: hidden;
}

/* 顶部状态栏 */
.top-header {
  height: 56px;
  padding: 0 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  background: var(--bg-surface);
  border-bottom: 1px solid var(--border-subtle);
  flex-shrink: 0;
  gap: 16px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  overflow: hidden;
}

.header-toggle-btn {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 6px;
  background: transparent;
  border: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.15s;
  flex-shrink: 0;
}

.header-toggle-btn:hover {
  background: var(--bg-card-hover);
  color: var(--text-primary);
  border-color: var(--border-strong);
}

.breadcrumb {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  white-space: nowrap;
}

.bc-group {
  color: var(--text-muted);
}

.bc-sep {
  color: var(--text-dim);
}

.header-desc-text {
  font-size: 12px;
  color: var(--text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  padding-left: 8px;
  border-left: 1px solid rgba(148, 163, 184, 0.15);
}

.header-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.user-session-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 6px 3px 10px;
  border-radius: 8px;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  font-size: 11.5px;
  color: var(--text-primary);
  white-space: nowrap;
}

.user-name {
  font-size: 12px;
  color: var(--text-primary);
}

.user-emp {
  font-size: 11px;
}

.user-role-tag {
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--accent-cyan-subtle);
  border: 1px solid var(--border-accent);
  color: var(--text-cyan);
  font-size: 10.5px;
  font-weight: 700;
}

.user-scope-tag {
  padding: 1px 6px;
  border-radius: 5px;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  font-size: 10.5px;
}

.user-badge-tag {
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--status-running-bg);
  border: 1px solid var(--status-running-border);
  color: var(--text-running);
  font-size: 10px;
  font-weight: 700;
}

.logout-chip-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 3px 7px;
  border-radius: 6px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-elevated);
  color: var(--text-secondary);
  font-size: 11px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.logout-chip-btn:hover {
  border-color: var(--status-alarm-border);
  background: var(--status-alarm-bg);
  color: var(--text-alarm);
}

.theme-toggle-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 6px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-card);
  color: var(--text-primary);
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.16s ease;
  user-select: none;
}

.theme-toggle-btn:hover {
  border-color: var(--accent-cyan);
  background: var(--bg-card-hover);
  color: var(--accent-cyan);
}

.theme-sun-icon {
  color: #f59e0b;
}

.theme-moon-icon {
  color: #38bdf8;
}

.theme-text {
  font-size: 11.5px;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 10px;
  border-radius: 6px;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  font-size: 11.5px;
  color: var(--text-secondary);
  white-space: nowrap;
}

/* 核心内容滚动视图 */
.content-body {
  flex: 1;
  overflow-y: auto;
  overflow-x: hidden;
  padding: 18px 22px;
  width: 100%;
  min-width: 0;
  max-width: 100%;
  box-sizing: border-box;
}

.text-cyan { color: var(--text-cyan); }

@media (max-width: 1160px) {
  .header-desc-text {
    display: none;
  }
}
</style>
