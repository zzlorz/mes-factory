<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { Activity, RefreshCw, Wifi, WifiOff, Zap } from 'lucide-vue-next'
import type { GatewayStatus, WaveformComparison, WaveformPoint } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const { hasPermission } = useAuth()
const canControlGateway = hasPermission('action:gateway:control')

const props = defineProps<{
  liveGateway?: GatewayStatus | null
  wsConnected?: boolean
}>()

const stationCode = ref('ST-SMT-02')
const waveform = ref<WaveformComparison | null>(null)
const gateway = ref<GatewayStatus>({
  gatewayOffline: false,
  bufferedCount: 0,
  lastFlushCount: 0,
  wsClients: 0
})

const rawCanvasRef = ref<HTMLCanvasElement | null>(null)
const compressedCanvasRef = ref<HTMLCanvasElement | null>(null)
const loadingWave = ref(false)
const togglingGateway = ref(false)
const flushTip = ref('')

function drawWaveform(
  canvas: HTMLCanvasElement | null,
  points: WaveformPoint[],
  strokeColor: string,
  gradientColor: string,
  maxT: number
) {
  if (!canvas || points.length === 0) return
  const dpr = window.devicePixelRatio || 1
  const w = canvas.clientWidth || 540
  const h = 200
  canvas.width = w * dpr
  canvas.height = h * dpr
  const ctx = canvas.getContext('2d')
  if (!ctx) return

  const isLight = document.documentElement.getAttribute('data-theme') === 'light'
  ctx.scale(dpr, dpr)
  ctx.fillStyle = isLight ? '#f8fafc' : '#090e17'
  ctx.fillRect(0, 0, w, h)

  // 绘制低对比度舒适网格线
  ctx.strokeStyle = isLight ? 'rgba(100, 116, 139, 0.15)' : 'rgba(148, 163, 184, 0.08)'
  ctx.lineWidth = 1
  for (let i = 1; i < 5; i++) {
    const y = (h / 5) * i
    ctx.beginPath()
    ctx.moveTo(0, y)
    ctx.lineTo(w, y)
    ctx.stroke()
  }
  for (let i = 1; i < 8; i++) {
    const x = (w / 8) * i
    ctx.beginPath()
    ctx.moveTo(x, 0)
    ctx.lineTo(x, h)
    ctx.stroke()
  }

  const minV = 0.5
  const maxV = 5.5
  const pad = 14

  // 计算多边形填充渐变
  const grad = ctx.createLinearGradient(0, 0, 0, h)
  grad.addColorStop(0, gradientColor)
  grad.addColorStop(1, isLight ? 'rgba(248, 250, 252, 0)' : 'rgba(15, 23, 42, 0)')

  // 1. 绘制半透明渐变区域
  ctx.beginPath()
  ctx.moveTo(pad, h - pad)
  points.forEach((pt, idx) => {
    const x = pad + (pt.t / maxT) * (w - pad * 2)
    const y = h - pad - ((pt.v - minV) / (maxV - minV)) * (h - pad * 2)
    if (idx === 0) ctx.lineTo(x, y)
    else ctx.lineTo(x, y)
  })
  ctx.lineTo(w - pad, h - pad)
  ctx.closePath()
  ctx.fillStyle = grad
  ctx.fill()

  // 2. 绘制光滑主曲线
  ctx.strokeStyle = strokeColor
  ctx.lineWidth = 1.8
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'
  ctx.beginPath()
  points.forEach((pt, idx) => {
    const x = pad + (pt.t / maxT) * (w - pad * 2)
    const y = h - pad - ((pt.v - minV) / (maxV - minV)) * (h - pad * 2)
    if (idx === 0) ctx.moveTo(x, y)
    else ctx.lineTo(x, y)
  })
  ctx.stroke()

  // 3. 采样点高亮 (若点数少于120点)
  if (points.length <= 100) {
    ctx.fillStyle = strokeColor
    points.forEach((pt) => {
      const x = pad + (pt.t / maxT) * (w - pad * 2)
      const y = h - pad - ((pt.v - minV) / (maxV - minV)) * (h - pad * 2)
      ctx.beginPath()
      ctx.arc(x, y, 2.5, 0, Math.PI * 2)
      ctx.fill()
    })
  }
}

async function loadWaveform() {
  loadingWave.value = true
  try {
    const data = await mesApi.getWaveform(stationCode.value, 800, 80)
    waveform.value = data
    await nextTick()
    const maxT = data.rawSeries[data.rawSeries.length - 1]?.t || 8000
    const isL = document.documentElement.getAttribute('data-theme') === 'light'
    drawWaveform(
      rawCanvasRef.value,
      data.rawSeries,
      isL ? '#0284c7' : '#38bdf8',
      isL ? 'rgba(2, 132, 199, 0.16)' : 'rgba(56, 189, 248, 0.22)',
      maxT
    )
    drawWaveform(
      compressedCanvasRef.value,
      data.compressedSeries,
      isL ? '#059669' : '#34d399',
      isL ? 'rgba(5, 150, 105, 0.16)' : 'rgba(16, 185, 129, 0.22)',
      maxT
    )
  } finally {
    loadingWave.value = false
  }
}

async function refreshGateway() {
  gateway.value = await mesApi.getGatewayStatus()
}

async function toggleOffline(offline: boolean) {
  togglingGateway.value = true
  flushTip.value = ''
  try {
    const res: any = await mesApi.setGatewayOffline(offline)
    gateway.value = res
    if (!offline && res.flushedCount > 0) {
      flushTip.value = `断网恢复：边缘网关已自动将环形队列中的 ${res.flushedCount} 条时序测点全部批量续传落库！(source_mode=STORE_FWD)`
    }
  } finally {
    togglingGateway.value = false
  }
}

function onThemeChange() {
  if (waveform.value) {
    const data = waveform.value
    const maxT = data.rawSeries[data.rawSeries.length - 1]?.t || 8000
    const isL = document.documentElement.getAttribute('data-theme') === 'light'
    drawWaveform(
      rawCanvasRef.value,
      data.rawSeries,
      isL ? '#0284c7' : '#38bdf8',
      isL ? 'rgba(2, 132, 199, 0.16)' : 'rgba(56, 189, 248, 0.22)',
      maxT
    )
    drawWaveform(
      compressedCanvasRef.value,
      data.compressedSeries,
      isL ? '#059669' : '#34d399',
      isL ? 'rgba(5, 150, 105, 0.16)' : 'rgba(16, 185, 129, 0.22)',
      maxT
    )
  }
}

onMounted(() => {
  loadWaveform()
  refreshGateway()
  window.addEventListener('mes-theme-changed', onThemeChange)
})

onBeforeUnmount(() => {
  window.removeEventListener('mes-theme-changed', onThemeChange)
})

const currentGateway = () => props.liveGateway || gateway.value
</script>

<template>
  <div class="telemetry-container">
    <!-- 边缘网关断网续传控制台 -->
    <div class="panel gateway-card">
      <div class="gw-main-info">
        <div class="gw-title-row">
          <div class="gw-icon-badge" :class="currentGateway().gatewayOffline ? 'badge-alarm-icon' : 'badge-green-icon'">
            <Wifi v-if="!currentGateway().gatewayOffline" :size="18" />
            <WifiOff v-else :size="18" />
          </div>
          <div>
            <div class="gw-title">L2 边缘网关采集与断网续传控制台 (Store &amp; Forward)</div>
            <div class="gw-desc">
              工业协议转换 (OPC UA / Modbus TCP / MQTT) ➔ 局域网异常断线时在边缘端环形内存缓冲 ➔ 网络恢复即刻原子续传
            </div>
          </div>
          <span
            class="badge ml-auto"
            :class="props.wsConnected ? 'badge-running' : 'badge-idle'"
          >
            {{ props.wsConnected ? 'WS 遥测实时同步' : 'WS 重连中...' }}
          </span>
        </div>
        <div v-if="flushTip" class="alert-box success mt-2">
          <Zap :size="14" />
          <div>{{ flushTip }}</div>
        </div>
      </div>

      <div class="gw-metrics-row">
        <div class="gw-metric-box">
          <span class="m-label">网络通信状态</span>
          <span class="mono font-bold" :class="currentGateway().gatewayOffline ? 'text-alarm' : 'text-running'">
            {{ currentGateway().gatewayOffline ? 'OFFLINE (断网离线缓冲)' : 'ONLINE (实时入库)' }}
          </span>
        </div>
        <div class="gw-metric-box">
          <span class="m-label">本地环形队列积压</span>
          <span class="mono font-bold text-cyan">{{ currentGateway().bufferedCount }} pts</span>
        </div>
        <div class="gw-metric-box">
          <span class="m-label">最近一次续传补录</span>
          <span class="mono font-bold">{{ currentGateway().lastFlushCount }} pts</span>
        </div>
        <div class="gw-action-box">
          <button
            v-if="!currentGateway().gatewayOffline"
            class="btn btn-danger"
            :disabled="togglingGateway || !canControlGateway"
            :title="!canControlGateway ? '仅 ADMIN 具备边缘网关断网/恢复控制权限' : undefined"
            @click="toggleOffline(true)"
          >
            <WifiOff :size="14" /> 模拟车间现场断网
          </button>
          <button
            v-else
            class="btn btn-success"
            :disabled="togglingGateway || !canControlGateway"
            :title="!canControlGateway ? '仅 ADMIN 具备边缘网关断网/恢复控制权限' : undefined"
            @click="toggleOffline(false)"
          >
            <Wifi :size="14" /> 恢复网络并原子补传
          </button>
          <div v-if="!canControlGateway" class="text-xs text-muted mt-1 text-center">只读观测 (需 ADMIN)</div>
        </div>
      </div>
    </div>

    <!-- 高频传感器波形与 Min-Max 压缩对比 -->
    <div class="panel waveform-card">
      <div class="panel-header">
        <div>
          <div class="header-title">
            <Activity :size="16" class="text-cyan" />
            <span>高频传感器曲线 Min-Max 特征保真分段压缩渲染</span>
          </div>
          <div class="text-xs text-secondary mt-1">
            针对 100Hz 振动/扭矩等高频时序数据，通过 Min-Max 极大极小值抽取，在将传输带宽削减 90% 的同时 100% 保留冲击突变尖峰
          </div>
        </div>

        <div class="wave-picker">
          <select v-model="stationCode" class="select mono" @change="loadWaveform">
            <option value="ST-SMT-02">ST-SMT-02 (贴片机主轴高频振动曲线)</option>
            <option value="ST-ICT-04">ST-ICT-04 (测试探针接触压力时序)</option>
            <option value="ST-ASM-01">ST-ASM-01 (自动锁附伺服扭矩动态波形)</option>
          </select>
          <button class="btn btn-primary" :disabled="loadingWave" @click="loadWaveform">
            <RefreshCw :size="13" /> 采集新波形
          </button>
        </div>
      </div>

      <!-- 压缩率统计指标条 -->
      <div class="compression-stats-bar" v-if="waveform">
        <div class="cs-item">
          <span class="cs-label">原始 100Hz 采样测点:</span>
          <strong class="mono text-cyan">{{ waveform.rawPoints }} 点</strong>
        </div>
        <div class="cs-sep">➔</div>
        <div class="cs-item">
          <span class="cs-label">Min-Max 抽取压缩后:</span>
          <strong class="mono text-running">{{ waveform.compressedPoints }} 点</strong>
        </div>
        <div class="cs-sep">|</div>
        <div class="cs-item">
          <span class="cs-label">数据传输与渲染带宽压缩率:</span>
          <strong class="mono text-running font-bold">{{ waveform.compressionRatioPercent }}%</strong>
        </div>
        <span class="badge badge-cyan ml-auto mono">异常冲击尖峰 100% 保真零丢失</span>
      </div>

      <!-- 双 Canvas 曲线对照 -->
      <div class="canvas-comparison-grid">
        <div class="canvas-box">
          <div class="cb-header">
            <div class="cb-title">
              <span class="dot-indicator bg-cyan"></span>
              <span>原始全量波形 (800 点采样 · 100Hz 原始高频流)</span>
            </div>
            <span class="badge badge-neutral mono text-xs">800 pts</span>
          </div>
          <canvas ref="rawCanvasRef" class="chart-canvas"></canvas>
        </div>

        <div class="canvas-box">
          <div class="cb-header">
            <div class="cb-title">
              <span class="dot-indicator bg-green"></span>
              <span>Min-Max 特征压缩曲线 (80 点保真抽样 · 兼顾性能与尖峰)</span>
            </div>
            <span class="badge badge-running mono text-xs">80 pts (-90%)</span>
          </div>
          <canvas ref="compressedCanvasRef" class="chart-canvas"></canvas>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.telemetry-container {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.gateway-card, .waveform-card {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.gw-main-info {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.gw-title-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.gw-icon-badge {
  width: 36px;
  height: 36px;
  border-radius: 9px;
  display: flex;
  align-items: center;
  justify-content: center;
}

.badge-green-icon {
  background: var(--status-running-bg);
  border: 1px solid var(--status-running-border);
  color: var(--text-running);
}

.badge-alarm-icon {
  background: var(--status-alarm-bg);
  border: 1px solid var(--status-alarm-border);
  color: var(--text-alarm);
}

.gw-title {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.gw-desc {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
  line-height: 1.45;
}

.gw-metrics-row {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  align-items: center;
}

.gw-metric-box {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 8px 14px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 12px;
}

.m-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.gw-action-box {
  margin-left: auto;
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  flex-wrap: wrap;
  gap: 12px;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.wave-picker {
  display: flex;
  gap: 8px;
  align-items: center;
}

.compression-stats-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 8px 14px;
  font-size: 12.5px;
  flex-wrap: wrap;
}

.cs-item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.cs-label {
  color: var(--text-secondary);
}

.cs-sep {
  color: var(--text-dim);
}

.canvas-comparison-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.canvas-box {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.cb-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.cb-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--text-primary);
}

.dot-indicator {
  width: 7px;
  height: 7px;
  border-radius: 50%;
}
.bg-cyan { background: #38bdf8; box-shadow: 0 0 6px #38bdf8; }
.bg-green { background: #10b981; box-shadow: 0 0 6px #10b981; }

.chart-canvas {
  width: 100%;
  height: 200px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  display: block;
}

.text-cyan { color: var(--text-cyan); }
.text-running { color: var(--text-running); }
.text-alarm { color: var(--text-alarm); }

@media (max-width: 1060px) {
  .canvas-comparison-grid {
    grid-template-columns: 1fr;
  }
  .gw-action-box {
    margin-left: 0;
  }
}
</style>
