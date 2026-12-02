<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  Activity,
  AlertTriangle,
  Box,
  Cpu,
  Gauge,
  Layers,
  LayoutGrid,
  Radio,
  RefreshCw,
  Sliders,
  Zap
} from 'lucide-vue-next'
import type { MesStation, TwinOverview } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'
import WorkshopTwin3DCanvas from './WorkshopTwin3DCanvas.vue'

const { hasPermission, canAccessLine } = useAuth()
const canControlStation = hasPermission('action:station:control')

const props = defineProps<{
  overview: TwinOverview | null
  defaultViewMode?: '2d' | '3d'
}>()

const emit = defineEmits<{
  (e: 'refresh'): void
}>()

const viewMode = ref<'2d' | '3d'>(props.defaultViewMode || '2d')
const lineMode = ref<'ALL' | 'SLV' | 'SMT'>(
  props.defaultViewMode === '3d'
    ? 'ALL'
    : canAccessLine('LINE-SLV-03')
      ? 'SLV'
      : 'SMT'
)
const selectedStationCode = ref<string>('030-0')
const switchingStatus = ref(false)

watch(
  () => props.defaultViewMode,
  (m) => {
    if (m) {
      viewMode.value = m
      if (m === '3d') lineMode.value = 'ALL'
      else if (lineMode.value === 'ALL') lineMode.value = canAccessLine('LINE-SLV-03') ? 'SLV' : 'SMT'
    }
  }
)

function switchViewMode(mode: '2d' | '3d') {
  viewMode.value = mode
  if (mode === '3d') {
    lineMode.value = 'ALL'
  } else if (lineMode.value === 'ALL') {
    lineMode.value = canAccessLine('LINE-SLV-03') ? 'SLV' : 'SMT'
  }
}

const effective2dLineMode = computed<'SLV' | 'SMT'>(() => {
  if (lineMode.value === 'SMT' || !canAccessLine('LINE-SLV-03')) return 'SMT'
  return 'SLV'
})

/**
 * 2D 孪生车间标准工位坐标映射表 (严谨间距，彻底消除堆叠与重合)
 * LINE-SLV-03 空气衬套线：U型双层回路，卡片宽144px，X轴间距200px，间隙56px
 */
const stationLayoutMap: Record<string, { x: number; y: number }> = {
  // LINE-SLV-03 空气衬套线
  // 上层：前道成型工序 (从左到右流向)
  '010-0': { x: 50, y: 110 },   // NOK 不良品分选侧线
  '030-0': { x: 250, y: 110 },  // 首站进站激光打码
  '060-0': { x: 450, y: 110 },  // 内层胶挤出机
  '080-0': { x: 650, y: 110 },  // 第一层帘线缠绕
  '140-0': { x: 850, y: 110 },  // 在线清洗抽检站
  // 下层：后道测试与脱模 (从右到左自然 U 型回路)
  '160-0': { x: 850, y: 290 },  // EOL 成品力学测试
  '180-0': { x: 650, y: 290 },  // 锥形加热站 (Heater)
  '050-0': { x: 450, y: 290 },  // SI 在线监测站
  '200-0': { x: 250, y: 290 },  // 全自动脱模下线 (完工离线)

  // LINE-SMT-01 电子 SMT 贴片流水线 (上层)
  'ST-LOAD-01': { x: 60, y: 105 },
  'ST-SMT-02': { x: 260, y: 105 },
  'ST-AOI-03': { x: 460, y: 105 },
  'ST-ICT-04': { x: 660, y: 105 },
  'ST-PACK-05': { x: 860, y: 105 },

  // LINE-ASM-02 精密模组装配流水线 (下层)
  'ST-ASM-01': { x: 180, y: 295 },
  'ST-AGING-02': { x: 480, y: 295 },
  'ST-PACK-06': { x: 780, y: 295 }
}

function getStationPos(st: MesStation) {
  return stationLayoutMap[st.stationCode] || { x: st.posX || 100, y: st.posY || 100 }
}

const visibleStations = computed<MesStation[]>(() => {
  if (!props.overview) return []
  const activeFilter = viewMode.value === '3d' ? lineMode.value : effective2dLineMode.value
  if (activeFilter === 'ALL') return props.overview.stations
  return activeFilter === 'SLV'
    ? props.overview.stations.filter((s) => s.lineCode === 'LINE-SLV-03')
    : props.overview.stations.filter((s) => s.lineCode !== 'LINE-SLV-03')
})

const selectedStation = computed<MesStation | null>(() => {
  return (
    visibleStations.value.find((s) => s.stationCode === selectedStationCode.value) ||
    visibleStations.value[0] ||
    null
  )
})

function statusColor(status: string) {
  switch (status) {
    case 'RUNNING':
      return '#10b981'
    case 'IDLE':
      return '#f59e0b'
    case 'ALARM':
      return '#f43f5e'
    default:
      return '#64748b'
  }
}

function badgeClass(status: string) {
  switch (status) {
    case 'RUNNING':
      return 'badge badge-running'
    case 'IDLE':
      return 'badge badge-idle'
    case 'ALARM':
      return 'badge badge-alarm'
    default:
      return 'badge badge-offline'
  }
}

async function changeStationStatus(stationCode: string, status: string) {
  switchingStatus.value = true
  try {
    await mesApi.updateStationStatus(stationCode, status)
    emit('refresh')
  } finally {
    switchingStatus.value = false
  }
}
</script>

<template>
  <div class="twin-container" v-if="overview">
    <!-- 顶部 4 维关键制造指标 KPI 卡片 (Modern Industrial Glass) -->
    <div class="kpi-grid">
      <!-- OEE -->
      <div class="panel kpi-card">
        <div class="kpi-top">
          <div class="kpi-icon-chip chip-cyan">
            <Gauge :size="16" />
          </div>
          <div class="kpi-meta">
            <span class="kpi-title">产线综合 OEE</span>
            <span class="kpi-badge text-cyan">标准制造节拍</span>
          </div>
        </div>
        <div class="kpi-value-row">
          <span class="kpi-main-val mono text-cyan">{{ overview.kpis.oeePercent }}%</span>
          <span class="kpi-sub-tag">目标 ≥ 85.0%</span>
        </div>
        <div class="kpi-progress-bar">
          <div class="kpi-progress-fill bg-cyan" :style="{ width: `${overview.kpis.oeePercent}%` }"></div>
        </div>
      </div>

      <!-- 良率 FPY -->
      <div class="panel kpi-card">
        <div class="kpi-top">
          <div class="kpi-icon-chip chip-green">
            <Activity :size="16" />
          </div>
          <div class="kpi-meta">
            <span class="kpi-title">一次检验良率 (FPY)</span>
            <span class="kpi-badge text-running">质量零逃逸</span>
          </div>
        </div>
        <div class="kpi-value-row">
          <span class="kpi-main-val mono text-running">{{ overview.kpis.yieldPercent }}%</span>
          <span class="kpi-sub-tag">拦截 {{ overview.kpis.totalNg }} 件不良</span>
        </div>
        <div class="kpi-progress-bar">
          <div class="kpi-progress-fill bg-green" :style="{ width: `${overview.kpis.yieldPercent}%` }"></div>
        </div>
      </div>

      <!-- 在线工位 -->
      <div class="panel kpi-card">
        <div class="kpi-top">
          <div class="kpi-icon-chip chip-indigo">
            <Cpu :size="16" />
          </div>
          <div class="kpi-meta">
            <span class="kpi-title">车间在线工位</span>
            <span class="kpi-badge text-indigo">OPC UA / MQTT</span>
          </div>
        </div>
        <div class="kpi-value-row">
          <span class="kpi-main-val mono">
            {{ overview.kpis.runningStations }}
            <span class="kpi-dim">/ {{ overview.kpis.totalStations }}</span>
          </span>
          <span class="kpi-sub-tag" :class="overview.kpis.alarmStations > 0 ? 'text-alarm font-bold' : ''">
            {{ overview.kpis.alarmStations > 0 ? `告警 ${overview.kpis.alarmStations} 站` : '无异常告警' }}
          </span>
        </div>
        <div class="kpi-progress-bar">
          <div
            class="kpi-progress-fill bg-indigo"
            :style="{ width: `${(overview.kpis.runningStations / overview.kpis.totalStations) * 100}%` }"
          ></div>
        </div>
      </div>

      <!-- WIP 与产出 -->
      <div class="panel kpi-card">
        <div class="kpi-top">
          <div class="kpi-icon-chip chip-amber">
            <Layers :size="16" />
          </div>
          <div class="kpi-meta">
            <span class="kpi-title">当班完工 / 在制 WIP</span>
            <span class="kpi-badge text-amber">单件流追踪</span>
          </div>
        </div>
        <div class="kpi-value-row">
          <span class="kpi-main-val mono">
            {{ overview.kpis.totalOutput }}
            <span class="kpi-dim">/ {{ overview.kpis.activeWipCount }}</span>
          </span>
          <span class="kpi-sub-tag">状态机实时跃迁</span>
        </div>
        <div class="kpi-progress-bar">
          <div class="kpi-progress-fill bg-amber" style="width: 72%"></div>
        </div>
      </div>
    </div>

    <!-- 2D 组态数字孪生主视图与侧边监测控制台 -->
    <div class="twin-main-grid">
      <!-- 2D 数字孪生 SVG 画布 -->
      <div class="panel twin-canvas-panel">
        <div class="canvas-header">
          <div>
            <div class="canvas-title">
              <Box v-if="viewMode === '3d'" :size="16" class="text-cyan" />
              <Zap v-else :size="16" class="text-cyan" />
              <span>{{ viewMode === '3d' ? 'WS-A1 数字化车间 3D Three.js 产线状态孪生' : 'WS-A1 数字化车间 2D 数字孪生组态' }}</span>
            </div>
            <div class="canvas-desc">
              {{ viewMode === '3d'
                ? 'Three.js 实时渲染全线运行态势 · 安灯信号柱与产线流动粒子驱动 · 点击 3D 机器可在右侧检视遥测与状态控制'
                : '工业总线实时遥测驱动 · 传送带流向脉冲指示 · 点击任意工位可在右侧检视遥测明细与控制联动'
              }}
            </div>
          </div>

          <div class="canvas-actions">
            <div class="segmented-control">
              <button
                class="seg-btn"
                :class="{ active: viewMode === '2d' }"
                @click="switchViewMode('2d')"
              >
                <LayoutGrid :size="12" style="margin-right: 4px; vertical-align: -1px;" />2D 组态
              </button>
              <button
                class="seg-btn"
                :class="{ active: viewMode === '3d' }"
                @click="switchViewMode('3d')"
              >
                <Box :size="12" style="margin-right: 4px; vertical-align: -1px;" />3D Three.js
              </button>
            </div>

            <div class="segmented-control">
              <button
                v-if="viewMode === '3d' && canAccessLine('LINE-SLV-03') && (canAccessLine('LINE-SMT-01') || canAccessLine('LINE-ASM-02'))"
                class="seg-btn"
                :class="{ active: lineMode === 'ALL' }"
                @click="lineMode = 'ALL'"
              >
                全厂产线
              </button>
              <button
                class="seg-btn"
                :class="{ active: (viewMode === '3d' ? lineMode : effective2dLineMode) === 'SLV' }"
                :disabled="!canAccessLine('LINE-SLV-03')"
                :title="!canAccessLine('LINE-SLV-03') ? '当前账号产线域不包含 LINE-SLV-03' : undefined"
                @click="lineMode = 'SLV'"
              >
                空气衬套线 (SLV-03)
              </button>
              <button
                class="seg-btn"
                :class="{ active: (viewMode === '3d' ? lineMode : effective2dLineMode) === 'SMT' }"
                :disabled="!canAccessLine('LINE-SMT-01') && !canAccessLine('LINE-ASM-02')"
                :title="!canAccessLine('LINE-SMT-01') && !canAccessLine('LINE-ASM-02') ? '当前账号产线域不包含 SMT / ASM 产线' : undefined"
                @click="lineMode = 'SMT'"
              >
                SMT / 装配线 (01/02)
              </button>
            </div>
            <button class="btn btn-subtle" @click="emit('refresh')">
              <RefreshCw :size="13" /> 同步遥测
            </button>
          </div>
        </div>

        <WorkshopTwin3DCanvas
          v-if="viewMode === '3d'"
          :lines="overview.lines"
          :stations="overview.stations"
          :selected-station-code="selectedStation?.stationCode || ''"
          :line-filter="lineMode"
          @select="(code) => (selectedStationCode = code)"
        />

        <div v-else class="svg-container">
          <svg viewBox="0 0 1060 430" class="twin-svg">
            <defs>
              <pattern id="twinGrid" width="28" height="28" patternUnits="userSpaceOnUse">
                <path d="M 28 0 L 0 0 0 28" fill="none" stroke="var(--border-subtle)" stroke-opacity="0.55" stroke-width="1" />
              </pattern>
              <filter id="softGlow" x="-20%" y="-20%" width="140%" height="140%">
                <feGaussianBlur stdDeviation="3" result="blur" />
                <feComposite in="SourceGraphic" in2="blur" operator="over" />
              </filter>
            </defs>

            <!-- 画布底衬 -->
            <rect width="1060" height="430" fill="var(--canvas-twin-bg)" rx="10" />
            <rect width="1060" height="430" fill="url(#twinGrid)" rx="10" />

            <!-- ==================== 空气衬套 3 号线 (U型双层回路) ==================== -->
            <template v-if="effective2dLineMode === 'SLV'">
              <rect
                x="20"
                y="22"
                width="1020"
                height="386"
                rx="10"
                fill="var(--twin-zone-bg)"
                stroke="var(--border-subtle)"
                stroke-dasharray="6 4"
              />
              <!-- 产线标题与阶段说明 -->
              <g transform="translate(36, 48)">
                <text fill="var(--accent-cyan)" font-size="13" font-weight="700">LINE-SLV-03 · 空气悬架衬套数字化流水线 (U型回路布局)</text>
                <text x="440" fill="var(--text-secondary)" font-size="11">前道成型 (上层) ➔ U型回转 ➔ 后道固化测试 (下层) · 单件流节拍 25s</text>
              </g>

              <!-- NOK 不良品剔除侧线分支 -->
              <line x1="250" y1="147" x2="194" y2="147" stroke="var(--status-alarm)" stroke-width="3" stroke-dasharray="4 4" />
              <text x="198" y="138" fill="var(--text-alarm)" font-size="9" font-family="monospace">NOK分流</text>

              <!-- 传送带轨道背景与动态流动流向线 (U型回路: 322,147 ➔ 922,147 ➔ C弯 ➔ 922,327 ➔ 322,327) -->
              <path
                d="M 322 147 L 922 147 C 1005 147, 1005 327, 922 327 L 322 327"
                fill="none"
                stroke="var(--twin-track-bg)"
                stroke-width="8"
                stroke-linejoin="round"
                stroke-linecap="round"
              />
              <path
                d="M 322 147 L 922 147 C 1005 147, 1005 327, 922 327 L 322 327"
                fill="none"
                stroke="var(--accent-cyan)"
                stroke-width="2.5"
                stroke-dasharray="8 8"
                class="conveyor-flow"
              />
              <!-- 传送带上动态穿梭的流转小球 -->
              <circle r="4.5" fill="var(--accent-cyan)" filter="url(#softGlow)">
                <animateMotion
                  dur="7.5s"
                  repeatCount="indefinite"
                  path="M 322 147 L 922 147 C 1005 147, 1005 327, 922 327 L 322 327"
                />
              </circle>
            </template>

            <!-- ==================== 电子 SMT 与装配线 ==================== -->
            <template v-else>
              <!-- SMT-01 区域 -->
              <rect
                x="20"
                y="22"
                width="1020"
                height="180"
                rx="10"
                fill="var(--twin-zone-bg)"
                stroke="var(--border-subtle)"
                stroke-dasharray="6 4"
              />
              <text x="36" y="48" fill="var(--accent-cyan)" font-size="13" font-weight="700">
                LINE-SMT-01 · 汽车电子高精密 SMT 贴片 1 号线 (标准节拍 28s)
              </text>
              <!-- ASM-02 区域 -->
              <rect
                x="20"
                y="218"
                width="1020"
                height="190"
                rx="10"
                fill="var(--twin-zone-bg)"
                stroke="var(--border-subtle)"
                stroke-dasharray="6 4"
              />
              <text x="36" y="244" fill="var(--accent-indigo)" font-size="13" font-weight="700">
                LINE-ASM-02 · 智能执行器与控制器精密装配 2 号线 (标准节拍 35s)
              </text>

              <!-- SMT-01 传送带 -->
              <line x1="132" y1="142" x2="932" y2="142" stroke="var(--twin-track-bg)" stroke-width="8" stroke-linecap="round" />
              <line x1="132" y1="142" x2="932" y2="142" stroke="var(--accent-cyan)" stroke-width="2.5" stroke-dasharray="8 8" class="conveyor-flow" />

              <!-- ASM-02 传送带 -->
              <line x1="252" y1="332" x2="852" y2="332" stroke="var(--twin-track-bg)" stroke-width="8" stroke-linecap="round" />
              <line x1="252" y1="332" x2="852" y2="332" stroke="var(--accent-indigo)" stroke-width="2.5" stroke-dasharray="8 8" class="conveyor-flow" />

              <circle r="4.5" fill="var(--accent-cyan)" filter="url(#softGlow)">
                <animateMotion dur="6s" repeatCount="indefinite" path="M 132 142 L 932 142" />
              </circle>
              <circle r="4.5" fill="var(--accent-indigo)" filter="url(#softGlow)">
                <animateMotion dur="6.5s" repeatCount="indefinite" path="M 252 332 L 852 332" />
              </circle>
            </template>

            <!-- ==================== 车间工位节点卡片 (宽144 x 高74, 绝不堆叠) ==================== -->
            <g
              v-for="st in visibleStations"
              :key="st.stationCode"
              :transform="`translate(${getStationPos(st).x}, ${getStationPos(st).y})`"
              class="station-svg-node"
              @click="selectedStationCode = st.stationCode"
            >
              <!-- 节点卡片背景 -->
              <rect
                x="0"
                y="0"
                width="144"
                height="74"
                rx="8"
                :fill="selectedStation?.stationCode === st.stationCode ? 'var(--twin-node-active)' : 'var(--twin-node-bg)'"
                :stroke="selectedStation?.stationCode === st.stationCode ? 'var(--accent-cyan)' : statusColor(st.status)"
                :stroke-width="selectedStation?.stationCode === st.stationCode ? 2.2 : 1.2"
                :filter="selectedStation?.stationCode === st.stationCode ? 'url(#softGlow)' : ''"
              />

              <!-- 状态脉冲呼吸灯 -->
              <circle cx="132" cy="15" r="4.5" :fill="statusColor(st.status)">
                <animate
                  v-if="st.status === 'ALARM'"
                  attributeName="opacity"
                  values="1;0.2;1"
                  dur="0.8s"
                  repeatCount="indefinite"
                />
              </circle>

              <!-- 工位代码与工序号 -->
              <text x="10" y="20" fill="var(--text-primary)" font-size="12" font-weight="700" font-family="monospace">
                {{ st.stationCode }}
                <tspan fill="var(--text-muted)" font-size="10" font-weight="normal">
                  {{ st.processNum ? '#' + st.processNum : '' }}
                </tspan>
              </text>

              <!-- 工位名称 -->
              <text x="10" y="38" fill="var(--text-secondary)" font-size="11" font-weight="500">
                {{ st.stationName }}
              </text>

              <!-- 传感器遥测值 -->
              <text x="10" y="58" fill="var(--accent-cyan)" font-size="10.5" font-family="monospace">
                {{ st.currentTemp }}℃ · {{ st.currentTorque }}N·m
              </text>

              <!-- 累计节拍数 -->
              <text x="96" y="58" fill="var(--text-muted)" font-size="9" font-family="monospace">
                #{{ st.cycleCount }}
              </text>
            </g>
          </svg>
        </div>

        <!-- 图例说明条 -->
        <div class="legend-bar">
          <div class="legend-chip"><span class="dot bg-running"></span> 运行中 (RUNNING)</div>
          <div class="legend-chip"><span class="dot bg-amber"></span> 待机中 (IDLE)</div>
          <div class="legend-chip"><span class="dot bg-alarm"></span> 异常告警 (ALARM)</div>
          <div class="legend-chip"><span class="dot bg-offline"></span> 离线中 (OFFLINE)</div>
        </div>
      </div>

      <!-- 右侧：工位遥测参数检视与 PLC 联动模拟面板 -->
      <div class="panel inspector-card" v-if="selectedStation">
        <div class="inspector-head">
          <div>
            <div class="station-code-row">
              <span class="mono font-bold text-cyan text-base">{{ selectedStation.stationCode }}</span>
              <span :class="badgeClass(selectedStation.status)">{{ selectedStation.status }}</span>
            </div>
            <div class="station-name-text">{{ selectedStation.stationName }}</div>
          </div>
        </div>

        <!-- 详细遥测参数 -->
        <div class="telemetry-grid">
          <div class="t-row">
            <span class="t-label">所属产线 / 工序号</span>
            <span class="t-val mono">{{ selectedStation.lineCode }} · #{{ selectedStation.processNum || 0 }}</span>
          </div>
          <div class="t-row">
            <span class="t-label">采集协议通道</span>
            <span class="badge badge-cyan mono"><Radio :size="10" /> {{ selectedStation.protocolType }}</span>
          </div>
          <div class="t-row">
            <span class="t-label">边缘端点 URL</span>
            <span class="t-val mono text-xs break-all">{{ selectedStation.endpointUrl }}</span>
          </div>
          <div class="t-row">
            <span class="t-label">实时主轴温度</span>
            <span class="t-val mono text-cyan font-bold">{{ selectedStation.currentTemp }} ℃</span>
          </div>
          <div class="t-row">
            <span class="t-label">实时伺服扭矩/压力</span>
            <span class="t-val mono text-cyan font-bold">{{ selectedStation.currentTorque }} N·m</span>
          </div>
          <div class="t-row">
            <span class="t-label">累计 OK / NG 计数</span>
            <span class="t-val mono">
              <span class="text-running font-bold">{{ selectedStation.okQty ?? 0 }} OK</span> /
              <span class="text-alarm font-bold">{{ selectedStation.ngQty ?? 0 }} NG</span>
            </span>
          </div>
        </div>

        <!-- 设备状态联动控制 (模拟车间上位机指令) -->
        <div class="control-box">
          <div class="control-title">
            <Sliders :size="13" />
            <span>PLC 联动控制 (模拟现场工位状态变更)</span>
            <span v-if="!canControlStation" class="badge badge-neutral ml-auto">只读 (需 PE / ADMIN)</span>
          </div>
          <div class="control-btn-grid">
            <button
              class="btn btn-success btn-sm"
              :disabled="switchingStatus || !canControlStation"
              :title="!canControlStation ? '需要 PE / ADMIN 设备控制权限' : undefined"
              @click="changeStationStatus(selectedStation.stationCode, 'RUNNING')"
            >
              恢复生产 (RUNNING)
            </button>
            <button
              class="btn btn-subtle btn-sm"
              :disabled="switchingStatus || !canControlStation"
              :title="!canControlStation ? '需要 PE / ADMIN 设备控制权限' : undefined"
              @click="changeStationStatus(selectedStation.stationCode, 'IDLE')"
            >
              切换待机 (IDLE)
            </button>
            <button
              class="btn btn-danger btn-sm"
              :disabled="switchingStatus || !canControlStation"
              :title="!canControlStation ? '需要 PE / ADMIN 设备控制权限' : undefined"
              @click="changeStationStatus(selectedStation.stationCode, 'ALARM')"
            >
              <AlertTriangle :size="12" /> 模拟告警 (ALARM)
            </button>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.twin-container {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* 4大 KPI 卡片 */
.kpi-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}

.kpi-card {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.kpi-top {
  display: flex;
  align-items: center;
  gap: 10px;
}

.kpi-icon-chip {
  width: 34px;
  height: 34px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.chip-cyan {
  background: var(--accent-cyan-subtle);
  border: 1px solid var(--border-accent);
  color: var(--accent-cyan);
}
.chip-green {
  background: var(--status-running-bg);
  border: 1px solid var(--status-running-border);
  color: var(--text-running);
}
.chip-indigo {
  background: rgba(99, 102, 241, 0.12);
  border: 1px solid rgba(99, 102, 241, 0.3);
  color: var(--text-indigo);
}
.chip-amber {
  background: var(--status-idle-bg);
  border: 1px solid var(--status-idle-border);
  color: var(--text-amber);
}

.kpi-meta {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.kpi-title {
  font-size: 12px;
  color: var(--text-secondary);
}

.kpi-badge {
  font-size: 10.5px;
  font-weight: 500;
}

.kpi-value-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.kpi-main-val {
  font-size: 26px;
  font-weight: 700;
  line-height: 1;
}

.kpi-dim {
  font-size: 15px;
  color: var(--text-muted);
  font-weight: 400;
}

.kpi-sub-tag {
  font-size: 12px;
  color: var(--text-muted);
}

.kpi-progress-bar {
  width: 100%;
  height: 4px;
  background: rgba(148, 163, 184, 0.1);
  border-radius: 999px;
  overflow: hidden;
}

.kpi-progress-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.3s ease;
}

.bg-cyan { background: #38bdf8; }
.bg-green { background: #10b981; }
.bg-indigo { background: #6366f1; }
.bg-amber { background: #f59e0b; }

/* 2D 数字孪生主网格 */
.twin-main-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 340px;
  gap: 16px;
  align-items: start;
  width: 100%;
  max-width: 100%;
  min-width: 0;
}

.twin-canvas-panel {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.canvas-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 12px;
}

.canvas-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14.5px;
  font-weight: 600;
}

.canvas-desc {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 3px;
  line-height: 1.45;
}

.canvas-actions {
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

.seg-btn:hover {
  color: var(--text-primary);
}

.seg-btn.active {
  background: var(--bg-card);
  color: var(--accent-cyan);
  font-weight: 600;
  box-shadow: var(--shadow-sm);
}

.svg-container {
  width: 100%;
  overflow-x: auto;
  border-radius: 10px;
  border: 1px solid var(--border-subtle);
}

.twin-svg {
  width: 100%;
  min-width: 780px;
  display: block;
}

.station-svg-node {
  cursor: pointer;
  transition: transform 0.15s ease;
}

.station-svg-node:hover rect {
  fill: var(--bg-card-hover);
}

.conveyor-flow {
  animation: dashShift 1.2s linear infinite;
}

@keyframes dashShift {
  to {
    stroke-dashoffset: -16;
  }
}

.legend-bar {
  display: flex;
  gap: 18px;
  font-size: 12px;
  color: var(--text-secondary);
  padding: 4px 6px;
}

.legend-chip {
  display: flex;
  align-items: center;
  gap: 6px;
}

.dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
}
.bg-running { background: #10b981; box-shadow: 0 0 6px #10b981; }
.bg-alarm { background: #f43f5e; box-shadow: 0 0 6px #f43f5e; }
.bg-offline { background: #64748b; }

/* 右侧检视面板 */
.inspector-card {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.station-code-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.station-name-text {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.telemetry-grid {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.t-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12px;
  gap: 8px;
}

.t-label {
  color: var(--text-secondary);
}

.t-val {
  color: var(--text-primary);
}

.control-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: auto;
}

.control-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--text-secondary);
}

.control-btn-grid {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.btn-sm {
  padding: 6px 12px;
  font-size: 12px;
}

.text-cyan { color: var(--text-cyan); }
.text-running { color: var(--text-running); }
.text-indigo { color: var(--text-indigo); }
.text-amber { color: var(--text-amber); }
.text-alarm { color: var(--text-alarm); }

@media (max-width: 1120px) {
  .kpi-grid {
    grid-template-columns: repeat(2, 1fr);
  }
  .twin-main-grid {
    grid-template-columns: 1fr;
  }
}
</style>
