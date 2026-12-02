<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  AlertTriangle,
  ArrowRight,
  BellRing,
  Box,
  CheckCircle2,
  ClipboardList,
  Factory,
  Gauge,
  LayoutDashboard,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  UserCheck,
  Wrench
} from 'lucide-vue-next'
import type {
  MesDowntimeAndon,
  MesFeedingHopper,
  MesToolingAsset,
  MesWipSn,
  MesWorkOrder,
  SysAuditLogRow,
  TabKey,
  TwinOverview
} from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'
import WorkshopTwin3DCanvas from './WorkshopTwin3DCanvas.vue'

export interface HomeShortcutItem {
  key: TabKey
  label: string
  desc: string
  groupName: string
  icon: any
}

const props = defineProps<{
  overview: TwinOverview | null
  shortcuts: HomeShortcutItem[]
}>()

const emit = defineEmits<{
  navigate: [key: TabKey]
  refresh: []
}>()

const { authUser, authChannel, hasPermission, hasAnyPermission, canAccessLine } = useAuth()

const canViewSlv = computed(() => canAccessLine('LINE-SLV-03'))
const canViewSmt = computed(() => canAccessLine('LINE-SMT-01') || canAccessLine('LINE-ASM-02'))
const canViewAllLines = computed(() => canViewSlv.value && canViewSmt.value)

const homeLineFilter = ref<'ALL' | 'SLV' | 'SMT'>(
  canViewAllLines.value ? 'ALL' : canViewSlv.value ? 'SLV' : 'SMT'
)
const selectedHomeStationCode = ref<string>('')

const effectiveHomeLineFilter = computed<'ALL' | 'SLV' | 'SMT'>(() => {
  if (homeLineFilter.value === 'ALL' && canViewAllLines.value) return 'ALL'
  if (homeLineFilter.value === 'SLV' && canViewSlv.value) return 'SLV'
  if (homeLineFilter.value === 'SMT' && canViewSmt.value) return 'SMT'
  return canViewAllLines.value ? 'ALL' : canViewSlv.value ? 'SLV' : 'SMT'
})

const homeVisibleStations = computed(() => {
  const all = props.overview?.stations || []
  if (effectiveHomeLineFilter.value === 'ALL') return all
  return effectiveHomeLineFilter.value === 'SLV'
    ? all.filter((s) => s.lineCode === 'LINE-SLV-03')
    : all.filter((s) => s.lineCode !== 'LINE-SLV-03')
})

const homeSelectedStation = computed(() => {
  if (!homeVisibleStations.value.length) return null
  return (
    homeVisibleStations.value.find((s) => s.stationCode === selectedHomeStationCode.value) ||
    homeVisibleStations.value[0]
  )
})

function homeStationStatusClass(status: string) {
  if (status === 'RUNNING') return 'badge badge-running'
  if (status === 'IDLE') return 'badge badge-idle'
  if (status === 'ALARM') return 'badge badge-alarm'
  return 'badge badge-offline'
}

const workOrders = ref<MesWorkOrder[]>([])
const hoppers = ref<MesFeedingHopper[]>([])
const toolings = ref<MesToolingAsset[]>([])
const andons = ref<MesDowntimeAndon[]>([])
const recentWips = ref<MesWipSn[]>([])
const recentAudits = ref<SysAuditLogRow[]>([])
const loading = ref(false)

async function loadDetails() {
  loading.value = true
  try {
    const tasks: Promise<void>[] = [
      mesApi.listWorkOrders().then((d) => { workOrders.value = d }).catch(() => { workOrders.value = [] })
    ]
    if (hasPermission('view:feeding')) {
      tasks.push(
        mesApi.listFeedingHoppers().then((d) => { hoppers.value = d }).catch(() => { hoppers.value = [] })
      )
    }
    if (hasPermission('view:equipment')) {
      tasks.push(
        mesApi.listToolings().then((d) => { toolings.value = d }).catch(() => { toolings.value = [] }),
        mesApi.listAndonRecords().then((d) => { andons.value = d }).catch(() => { andons.value = [] })
      )
    }
    if (hasAnyPermission(['view:wip', 'view:execution'])) {
      tasks.push(
        mesApi.listWip().then((d) => { recentWips.value = d }).catch(() => { recentWips.value = [] })
      )
    }
    if (hasPermission('view:iam')) {
      tasks.push(
        mesApi.listAuditLogs().then((d) => { recentAudits.value = d }).catch(() => { recentAudits.value = [] })
      )
    }
    await Promise.all(tasks)
  } finally {
    loading.value = false
  }
}

async function handleRefreshAll() {
  emit('refresh')
  await loadDetails()
}

const activeWorkOrders = computed(() =>
  workOrders.value.filter((w) => w.status === 'RUNNING' || w.status === 'RELEASED').slice(0, 5)
)

const lineStationStats = computed(() => {
  const lines = props.overview?.lines || []
  const stations = props.overview?.stations || []
  return lines.map((line) => {
    const ls = stations.filter((s) => s.lineCode === line.lineCode)
    const running = ls.filter((s) => s.status === 'RUNNING').length
    const alarm = ls.filter((s) => s.status === 'ALARM').length
    return { line, total: ls.length, running, alarm }
  })
})

const lowFeedings = computed(() =>
  hoppers.value.filter((h) => h.status !== 'NORMAL')
)

const alertToolings = computed(() =>
  toolings.value.filter((t) => t.healthStatus !== 'HEALTHY')
)

const openAndons = computed(() =>
  andons.value.filter((a) => a.andonStatus !== 'RESOLVED')
)

const ngHoldWips = computed(() =>
  recentWips.value.filter((w) => w.state === 'NG_HOLD')
)

interface ActionAlert {
  id: string
  level: 'critical' | 'warn' | 'info'
  tag: string
  title: string
  meta: string
  target: TabKey
}

const actionAlerts = computed<ActionAlert[]>(() => {
  const items: ActionAlert[] = []
  for (const a of openAndons.value) {
    items.push({
      id: `andon-${a.id}`,
      level: 'critical',
      tag: a.andonStatus === 'OPEN' ? 'Andon 待响应' : 'Andon 处理中',
      title: `${a.alarmCode} · ${a.alarmName}`,
      meta: `${a.lineCode} · 工位 ${a.stationCode} · 发起人 ${a.reportedBy}`,
      target: 'equipment'
    })
  }
  for (const h of lowFeedings.value) {
    items.push({
      id: `feed-${h.hopperCode}`,
      level: h.status === 'SHUTDOWN' ? 'critical' : 'warn',
      tag: h.status === 'SHUTDOWN' ? '缺料停机' : h.status === 'WARNING' ? '高危缺料' : '补料提醒',
      title: `${h.hopperName} (${h.nowQty}/${h.maxQty})`,
      meta: `${h.lineCode} · ${h.stationCode} · 料号 ${h.materialCode}`,
      target: 'feeding'
    })
  }
  for (const t of alertToolings.value) {
    items.push({
      id: `tool-${t.toolCode}`,
      level: t.healthStatus === 'EXPIRED' ? 'critical' : 'warn',
      tag: t.healthStatus === 'EXPIRED' ? '工装超期' : '工装临期',
      title: `${t.toolCode} · ${t.toolName} (${t.nowTimes}/${t.maxTimes})`,
      meta: `${t.lineCode} · 工位 ${t.stationCode} · 到期 ${t.expireDate}`,
      target: 'equipment'
    })
  }
  for (const w of ngHoldWips.value) {
    items.push({
      id: `ng-${w.sn}`,
      level: 'warn',
      tag: 'NG_HOLD 待判',
      title: `${w.sn} 在工位 ${w.currentStation || w.nextStation || '-'} 隔离`,
      meta: `工单 ${w.woNo} · 需 QE 评估返修或报废`,
      target: hasPermission('view:quality') ? 'quality' : 'wip'
    })
  }
  for (const l of props.overview?.lines || []) {
    if (!l.clearLineConfirmed) {
      items.push({
        id: `clear-${l.lineCode}`,
        level: 'info',
        tag: '待清线解锁',
        title: `${l.lineName} (${l.lineCode}) 换单清线确认中`,
        meta: '清场完成并人工确认后方可激活下一工单首站进站',
        target: 'execution'
      })
    }
  }
  return items.slice(0, 8)
})

const shortcutKeys = computed(() => new Set(props.shortcuts.map((s) => s.key)))

const sopSteps: { step: string; name: string; tab: TabKey; roleHint: string }[] = [
  { step: '01', name: '工装与设备点检', tab: 'equipment', roleHint: 'PE / 班长' },
  { step: '02', name: '工艺与三级配方', tab: 'pyramid', roleHint: 'PE' },
  { step: '03', name: '工单排产与下发', tab: 'workorder', roleHint: 'PMC' },
  { step: '04', name: '上料防错与备料', tab: 'feeding', roleHint: '操作员' },
  { step: '05', name: '清线与进出站执行', tab: 'execution', roleHint: '操作员' },
  { step: '06', name: '扫码过站状态机', tab: 'wip', roleHint: '操作员' },
  { step: '07', name: '停机Andon闭环', tab: 'equipment', roleHint: 'PE / 操作员' },
  { step: '08', name: '不良返修与报废', tab: 'quality', roleHint: 'QE' },
  { step: '09', name: '权限与合规审计', tab: 'iam', roleHint: 'ADMIN / QE' }
]

function woPercent(wo: MesWorkOrder) {
  if (!wo.planQty) return 0
  return Math.min(100, Math.round((wo.completedQty * 100) / wo.planQty))
}

function woStatusClass(status: string) {
  if (status === 'RUNNING') return 'badge badge-running'
  if (status === 'RELEASED') return 'badge badge-cyan'
  return 'badge badge-neutral'
}

onMounted(loadDetails)
</script>

<template>
  <div class="home-layout">
    <!-- 1. 顶部控制台欢迎与班组状态横幅 -->
    <div class="panel hero-banner">
      <div class="hero-left">
        <div class="hero-icon">
          <LayoutDashboard :size="22" />
        </div>
        <div>
          <div class="hero-title">
            欢迎进入智能制造 MES 运营控制台，{{ authUser?.displayName || '操作员' }}
            <span class="badge badge-cyan mono ml-2">{{ authUser?.roles.join(' / ') }}</span>
            <span class="badge badge-neutral mono ml-2">
              数据域: {{ authUser?.lineScope === 'ALL' ? '全厂产线 (ALL)' : authUser?.lineScope }}
            </span>
          </div>
          <div class="hero-sub">
            当前登录方式:
            <strong class="text-primary">{{ authChannel === 'BADGE_SWIPE' ? 'RFID 工牌刷卡交接' : '工号口令认证' }}</strong>
            · 工号 <span class="mono">{{ authUser?.empNo }}</span>
            · 以下指标、待办告警与快捷入口已按您的岗位权限与所属产线数据域实时过滤。
          </div>
        </div>
      </div>

      <div class="hero-actions">
        <button class="btn btn-primary" :disabled="loading" @click="handleRefreshAll">
          <RefreshCw :size="14" /> {{ loading ? '同步中...' : '刷新全厂态势' }}
        </button>
      </div>
    </div>

    <!-- 2. 核心运营态势 KPI 条 -->
    <div class="kpi-grid">
      <div class="panel kpi-card">
        <div class="kpi-top">
          <span class="kpi-title">综合设备效率 (OEE)</span>
          <Gauge :size="15" class="text-cyan" />
        </div>
        <div class="kpi-val text-cyan mono">{{ overview?.kpis.oeePercent ?? 0 }}%</div>
        <div class="kpi-desc">基于授权产线实时稼动率测算</div>
      </div>

      <div class="panel kpi-card">
        <div class="kpi-top">
          <span class="kpi-title">全线直通良率 (FPY)</span>
          <Sparkles :size="15" class="text-running" />
        </div>
        <div class="kpi-val text-running mono">{{ overview?.kpis.yieldPercent ?? 100 }}%</div>
        <div class="kpi-desc">
          完工 {{ overview?.kpis.totalOutput ?? 0 }} pcs · 不良 {{ overview?.kpis.totalNg ?? 0 }} pcs
        </div>
      </div>

      <div class="panel kpi-card">
        <div class="kpi-top">
          <span class="kpi-title">在线运行工位</span>
          <Factory :size="15" class="text-running" />
        </div>
        <div class="kpi-val mono">
          {{ overview?.kpis.runningStations ?? 0 }}
          <span class="kpi-sub-val text-muted">/ {{ overview?.kpis.totalStations ?? 0 }}</span>
        </div>
        <div class="kpi-desc" :class="(overview?.kpis.alarmStations ?? 0) > 0 ? 'text-alarm font-bold' : ''">
          {{ (overview?.kpis.alarmStations ?? 0) > 0 ? `当前 ${overview?.kpis.alarmStations} 台工位处于 ALARM 告警` : '全部在线工位运行正常' }}
        </div>
      </div>

      <div class="panel kpi-card">
        <div class="kpi-top">
          <span class="kpi-title">在排/在产工单</span>
          <ClipboardList :size="15" class="text-indigo" />
        </div>
        <div class="kpi-val text-indigo mono">{{ activeWorkOrders.length }}</div>
        <div class="kpi-desc">
          活跃 WIP 在制品 {{ overview?.kpis.activeWipCount ?? 0 }} 件
        </div>
      </div>

      <div class="panel kpi-card">
        <div class="kpi-top">
          <span class="kpi-title">待处置告警与异常</span>
          <BellRing :size="15" :class="actionAlerts.length > 0 ? 'text-alarm' : 'text-running'" />
        </div>
        <div class="kpi-val mono" :class="actionAlerts.length > 0 ? 'text-alarm' : 'text-running'">
          {{ actionAlerts.length }}
        </div>
        <div class="kpi-desc">
          Andon {{ openAndons.length }} · 缺料 {{ lowFeedings.length }} · 工装 {{ alertToolings.length }}
        </div>
      </div>
    </div>

    <!-- 3. 3D 产线与工位实时数字孪生大屏 (Three.js) -->
    <div class="panel card-pad home-twin-panel">
      <div class="section-head">
        <div class="section-title">
          <Box :size="15" class="text-cyan" />
          <span>车间产线 3D 实时监控 (Three.js 数字孪生)</span>
          <span class="badge badge-running mono">
            运行 {{ overview?.kpis.runningStations ?? 0 }}/{{ overview?.kpis.totalStations ?? 0 }}
          </span>
          <span
            v-if="(overview?.kpis.alarmStations ?? 0) > 0"
            class="badge badge-alarm mono"
          >
            告警 {{ overview?.kpis.alarmStations }}
          </span>
        </div>

        <div class="home-twin-actions">
          <div class="segmented-control">
            <button
              v-if="canViewAllLines"
              class="seg-btn"
              :class="{ active: effectiveHomeLineFilter === 'ALL' }"
              @click="homeLineFilter = 'ALL'"
            >
              全厂产线
            </button>
            <button
              class="seg-btn"
              :class="{ active: effectiveHomeLineFilter === 'SLV' }"
              :disabled="!canViewSlv"
              :title="!canViewSlv ? '当前账号产线域不包含 LINE-SLV-03' : undefined"
              @click="homeLineFilter = 'SLV'"
            >
              空气衬套线 (SLV-03)
            </button>
            <button
              class="seg-btn"
              :class="{ active: effectiveHomeLineFilter === 'SMT' }"
              :disabled="!canViewSmt"
              :title="!canViewSmt ? '当前账号产线域不包含 SMT / 装配线' : undefined"
              @click="homeLineFilter = 'SMT'"
            >
              SMT / 装配线 (01/02)
            </button>
          </div>
          <button
            v-if="shortcutKeys.has('twin3d') || shortcutKeys.has('twin')"
            class="btn btn-subtle btn-xs"
            @click="emit('navigate', shortcutKeys.has('twin3d') ? 'twin3d' : 'twin')"
          >
            进入 3D 孪生控制 <ArrowRight :size="12" />
          </button>
        </div>
      </div>

      <WorkshopTwin3DCanvas
        v-if="overview && overview.lines.length > 0"
        :lines="overview.lines"
        :stations="overview.stations"
        :selected-station-code="homeSelectedStation?.stationCode || ''"
        :line-filter="effectiveHomeLineFilter"
        height="395px"
        @select="(code) => (selectedHomeStationCode = code)"
      />
      <div v-else class="home-twin-empty text-xs text-muted">
        正在同步车间产线 3D 孪生模型与遥测数据...
      </div>

      <div v-if="homeSelectedStation" class="home-station-strip">
        <div class="hss-left">
          <span class="mono font-bold text-cyan">{{ homeSelectedStation.stationCode }}</span>
          <span class="font-medium">{{ homeSelectedStation.stationName }}</span>
          <span :class="homeStationStatusClass(homeSelectedStation.status)">
            {{ homeSelectedStation.status }}
          </span>
          <span class="text-xs text-muted mono">{{ homeSelectedStation.lineCode }}</span>
        </div>
        <div class="hss-metrics mono">
          <span>温度 {{ homeSelectedStation.currentTemp }}℃</span>
          <span>扭矩 {{ homeSelectedStation.currentTorque }} N·m</span>
          <span>循环 #{{ homeSelectedStation.cycleCount }}</span>
          <span class="text-running">OK {{ homeSelectedStation.okQty ?? 0 }}</span>
          <span class="text-alarm">NG {{ homeSelectedStation.ngQty ?? 0 }}</span>
        </div>
      </div>
    </div>

    <!-- 4. 标准作业流程导航条 (点击直达对应环节工作台) -->
    <div class="panel sop-panel">
      <div class="section-head">
        <div class="section-title">
          <CheckCircle2 :size="15" class="text-cyan" />
          <span>标准产线作业流程快速导航（点击已授权环节直接进入）</span>
        </div>
        <span class="text-xs text-muted">班前点检 ➔ 配方排产 ➔ 上料防错 ➔ 执行过站 ➔ 异常与质量闭环</span>
      </div>
      <div class="sop-flow">
        <button
          v-for="s in sopSteps"
          :key="s.step"
          class="sop-chip"
          :class="{ accessible: shortcutKeys.has(s.tab) }"
          :disabled="!shortcutKeys.has(s.tab)"
          :title="shortcutKeys.has(s.tab) ? `前往 ${s.name}` : `该步骤主要由 [${s.roleHint}] 角色负责`"
          @click="emit('navigate', s.tab)"
        >
          <span class="sop-num mono">{{ s.step }}</span>
          <div class="sop-body">
            <div class="sop-name">{{ s.name }}</div>
            <div class="sop-role">{{ s.roleHint }}</div>
          </div>
        </button>
      </div>
    </div>

    <!-- 4. 双栏核心工作区：左(产线矩阵 + 工单进度 + 快捷菜单) / 右(异常待办中心 + 审计/WIP动态) -->
    <div class="main-grid">
      <div class="col-stack">
        <!-- 产线运行健康矩阵 -->
        <div class="panel card-pad">
          <div class="section-head">
            <div class="section-title">
              <Factory :size="15" class="text-cyan" />
              <span>授权产线健康矩阵</span>
            </div>
            <button
              v-if="shortcutKeys.has('twin')"
              class="btn btn-subtle btn-xs"
              @click="emit('navigate', 'twin')"
            >
              进入孪生大屏 <ArrowRight :size="12" />
            </button>
          </div>

          <div v-if="lineStationStats.length === 0" class="text-xs text-muted py-2">
            暂无可访问产线数据
          </div>
          <div class="lines-list" v-else>
            <div v-for="item in lineStationStats" :key="item.line.lineCode" class="line-box">
              <div class="lb-top">
                <div>
                  <strong class="mono text-cyan">{{ item.line.lineCode }}</strong>
                  <span class="font-medium ml-2">{{ item.line.lineName }}</span>
                </div>
                <div class="flex gap-1.5 items-center">
                  <span :class="item.line.clearLineConfirmed ? 'badge badge-running' : 'badge badge-idle'">
                    {{ item.line.clearLineConfirmed ? '已清线' : '待清线' }}
                  </span>
                  <span :class="item.alarm > 0 ? 'badge badge-alarm' : 'badge badge-running'">
                    {{ item.running }}/{{ item.total }} 正常
                  </span>
                </div>
              </div>
              <div class="lb-meta mono text-xs text-muted">
                <span>目标节拍 {{ item.line.taktTimeSec }}s/件</span>
                <span>目标 OEE {{ item.line.oeeTarget }}%</span>
                <span>客户库 {{ item.line.customerDbStatus === '0' ? '在线' : '降级本地库' }}</span>
              </div>
            </div>
          </div>
        </div>

        <!-- 在排/在产工单执行进度 -->
        <div class="panel card-pad">
          <div class="section-head">
            <div class="section-title">
              <ClipboardList :size="15" class="text-indigo" />
              <span>在产与待产工单进度</span>
            </div>
            <button
              v-if="shortcutKeys.has('workorder')"
              class="btn btn-subtle btn-xs"
              @click="emit('navigate', 'workorder')"
            >
              工单管理 <ArrowRight :size="12" />
            </button>
          </div>

          <div v-if="activeWorkOrders.length === 0" class="text-xs text-muted py-2">
            当前数据域暂无正在执行或已下达工单
          </div>
          <div class="wo-list" v-else>
            <div v-for="wo in activeWorkOrders" :key="wo.woNo" class="wo-item">
              <div class="wo-top">
                <div>
                  <strong class="mono text-cyan">{{ wo.woNo }}</strong>
                  <span class="text-xs ml-2">{{ wo.productName }}</span>
                </div>
                <span :class="woStatusClass(wo.status)">{{ wo.status }}</span>
              </div>
              <div class="wo-bar-row">
                <div class="wo-track">
                  <div class="wo-fill" :style="{ width: woPercent(wo) + '%' }"></div>
                </div>
                <span class="mono text-xs">{{ wo.completedQty }}/{{ wo.planQty }} ({{ woPercent(wo) }}%)</span>
              </div>
              <div class="wo-foot mono text-xs text-muted">
                <span>{{ wo.lineCode }}</span>
                <span>NG: {{ wo.ngQty }}</span>
                <span>清线控制: {{ wo.clearFlag === '1' ? '须清线' : '连续切单' }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div class="col-stack">
        <!-- 异常与待办联动中心 -->
        <div class="panel card-pad">
          <div class="section-head">
            <div class="section-title">
              <AlertTriangle :size="15" :class="actionAlerts.length > 0 ? 'text-alarm' : 'text-running'" />
              <span>即时异常与待办事项</span>
            </div>
            <span class="badge mono" :class="actionAlerts.length > 0 ? 'badge-alarm' : 'badge-running'">
              {{ actionAlerts.length }} 项
            </span>
          </div>

          <div v-if="actionAlerts.length === 0" class="alert-box success">
            <CheckCircle2 :size="15" />
            <div>所辖产线运行平稳，当前无未关闭 Andon、缺料、超期工装或隔离不良品。</div>
          </div>
          <div v-else class="alerts-list">
            <div v-for="a in actionAlerts" :key="a.id" class="action-alert-row">
              <span
                class="badge mono"
                :class="a.level === 'critical' ? 'badge-alarm' : a.level === 'warn' ? 'badge-idle' : 'badge-cyan'"
              >
                {{ a.tag }}
              </span>
              <div class="aa-info">
                <div class="aa-title">{{ a.title }}</div>
                <div class="aa-meta mono text-xs text-muted">{{ a.meta }}</div>
              </div>
              <button
                v-if="shortcutKeys.has(a.target)"
                class="btn btn-subtle btn-xs"
                @click="emit('navigate', a.target)"
              >
                处理 <ArrowRight :size="11" />
              </button>
            </div>
          </div>
        </div>

        <!-- 近期动态：安全审计(管理员/QE) 或 最新在制流转(操作员/PE/PMC) -->
        <div class="panel card-pad" v-if="hasPermission('view:iam')">
          <div class="section-head">
            <div class="section-title">
              <ShieldCheck :size="15" class="text-cyan" />
              <span>最新安全与高危操作审计</span>
            </div>
            <button class="btn btn-subtle btn-xs" @click="emit('navigate', 'iam')">
              审计中心 <ArrowRight :size="12" />
            </button>
          </div>

          <div class="mini-logs">
            <div v-for="log in recentAudits.slice(0, 5)" :key="log.id" class="mini-log-row">
              <span :class="log.resultStatus === 'SUCCESS' ? 'badge badge-running' : 'badge badge-alarm'">
                {{ log.resultStatus }}
              </span>
              <span class="mono text-xs font-bold">{{ log.operatorEmpNo }}</span>
              <span class="text-xs">{{ log.moduleName }} · {{ log.actionName }}</span>
              <span class="mono text-xs text-muted ml-auto">{{ log.targetKey || '-' }}</span>
            </div>
          </div>
        </div>

        <div class="panel card-pad" v-else>
          <div class="section-head">
            <div class="section-title">
              <Wrench :size="15" class="text-cyan" />
              <span>最新在制品 (WIP) 流转动态</span>
            </div>
            <button
              v-if="shortcutKeys.has('wip')"
              class="btn btn-subtle btn-xs"
              @click="emit('navigate', 'wip')"
            >
              扫码终端 <ArrowRight :size="12" />
            </button>
          </div>

          <div v-if="recentWips.length === 0" class="text-xs text-muted py-2">
            暂无在制流转动态
          </div>
          <div class="mini-logs" v-else>
            <div v-for="w in recentWips.slice(0, 5)" :key="w.sn" class="mini-log-row">
              <span
                class="badge mono"
                :class="w.state === 'NG_HOLD' ? 'badge-alarm' : w.state === 'DONE' ? 'badge-running' : 'badge-cyan'"
              >
                {{ w.state }}
              </span>
              <span class="mono text-xs font-bold text-cyan">{{ w.sn }}</span>
              <span class="mono text-xs text-muted">{{ w.currentStation || '待首站' }} ➔ {{ w.nextStation || '结束' }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 5. 我的授权快捷入口卡片网格 -->
    <div class="panel card-pad">
      <div class="section-head">
        <div class="section-title">
          <UserCheck :size="15" class="text-cyan" />
          <span>我的授权工作台快捷入口 ({{ shortcuts.length }} 个可用模块)</span>
        </div>
      </div>

      <div class="shortcut-grid">
        <button
          v-for="s in shortcuts"
          :key="s.key"
          class="shortcut-card"
          @click="emit('navigate', s.key)"
        >
          <div class="sc-icon">
            <component :is="s.icon" :size="17" />
          </div>
          <div class="sc-body">
            <div class="sc-top">
              <span class="sc-title">{{ s.label }}</span>
              <span class="sc-group">{{ s.groupName }}</span>
            </div>
            <div class="sc-desc">{{ s.desc }}</div>
          </div>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.home-layout {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.hero-banner {
  padding: 16px 20px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
}

.hero-left {
  display: flex;
  align-items: center;
  gap: 14px;
}

.hero-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--accent-cyan-subtle);
  border: 1px solid var(--border-accent);
  color: var(--accent-cyan);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.hero-title {
  font-size: 15.5px;
  font-weight: 700;
  color: var(--text-primary);
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 4px;
}

.hero-sub {
  margin-top: 4px;
  font-size: 12px;
  color: var(--text-secondary);
}

.kpi-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}

.kpi-card {
  padding: 14px 16px;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.kpi-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.kpi-title {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
}

.kpi-val {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.2;
}

.kpi-sub-val {
  font-size: 14px;
  font-weight: 500;
}

.kpi-desc {
  font-size: 11.5px;
  color: var(--text-muted);
}

.sop-panel, .card-pad {
  padding: 16px;
}

.home-twin-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.segmented-control {
  display: flex;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 3px;
  gap: 3px;
}

.seg-btn {
  background: transparent;
  border: none;
  border-radius: 6px;
  padding: 5px 10px;
  font-size: 12px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.15s;
}

.seg-btn:hover:not(:disabled) {
  color: var(--text-primary);
}

.seg-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.seg-btn.active {
  background: var(--bg-card);
  color: var(--accent-cyan);
  font-weight: 600;
  box-shadow: var(--shadow-sm);
}

.home-twin-empty {
  height: 220px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  border: 1px dashed var(--border-subtle);
  background: var(--bg-subpanel);
}

.home-station-strip {
  margin-top: 10px;
  padding: 8px 12px;
  border-radius: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  font-size: 12px;
}

.hss-left,
.hss-metrics {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.hss-metrics {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.sop-flow {
  display: grid;
  grid-template-columns: repeat(9, minmax(0, 1fr));
  gap: 8px;
}

.sop-chip {
  text-align: left;
  padding: 8px 9px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-subpanel);
  display: flex;
  align-items: flex-start;
  gap: 7px;
  opacity: 0.55;
  cursor: not-allowed;
  transition: all 0.16s ease;
}

.sop-chip.accessible {
  opacity: 1;
  cursor: pointer;
}

.sop-chip.accessible:hover {
  border-color: var(--accent-cyan);
  background: var(--bg-card-hover);
  transform: translateY(-1px);
}

.sop-num {
  padding: 1px 5px;
  border-radius: 5px;
  background: var(--accent-cyan-subtle);
  color: var(--text-cyan);
  font-size: 10.5px;
  font-weight: 700;
  flex-shrink: 0;
}

.sop-body {
  min-width: 0;
}

.sop-name {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-primary);
  line-height: 1.3;
}

.sop-role {
  font-size: 10.5px;
  color: var(--text-muted);
  margin-top: 2px;
}

.main-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.col-stack {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.lines-list, .wo-list, .alerts-list, .mini-logs {
  display: flex;
  flex-direction: column;
  gap: 9px;
}

.line-box, .wo-item {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.lb-top, .lb-meta, .wo-top, .wo-foot {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.wo-bar-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.wo-track {
  flex: 1;
  height: 7px;
  border-radius: 999px;
  background: var(--bg-elevated);
  overflow: hidden;
}

.wo-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--accent-cyan);
}

.action-alert-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 9px 11px;
  border-radius: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
}

.aa-info {
  flex: 1;
  min-width: 0;
}

.aa-title {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.mini-log-row {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 7px 10px;
  border-radius: 7px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  flex-wrap: wrap;
}

.shortcut-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}

.shortcut-card {
  text-align: left;
  padding: 12px;
  border-radius: 10px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-subpanel);
  display: flex;
  align-items: flex-start;
  gap: 10px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.shortcut-card:hover {
  border-color: var(--accent-cyan);
  background: var(--bg-card-hover);
  transform: translateY(-1px);
  box-shadow: var(--shadow-sm);
}

.sc-icon {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--accent-cyan-subtle);
  color: var(--accent-cyan);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.sc-body {
  min-width: 0;
  flex: 1;
}

.sc-top {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 6px;
}

.sc-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.sc-group {
  font-size: 10.5px;
  color: var(--text-dim);
  white-space: nowrap;
}

.sc-desc {
  margin-top: 3px;
  font-size: 11.5px;
  color: var(--text-muted);
  line-height: 1.4;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

@media (max-width: 1280px) {
  .kpi-grid { grid-template-columns: repeat(3, 1fr); }
  .sop-flow { grid-template-columns: repeat(3, 1fr); }
  .shortcut-grid { grid-template-columns: repeat(2, 1fr); }
}

@media (max-width: 960px) {
  .main-grid { grid-template-columns: 1fr; }
  .kpi-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
