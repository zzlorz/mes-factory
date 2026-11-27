<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  Activity,
  AlertOctagon,
  BarChart3,
  CheckCircle2,
  RefreshCw,
  RotateCcw,
  ShieldAlert,
  TrendingUp
} from 'lucide-vue-next'
import type { MesStation, QualityAnalyticsDashboard } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const props = defineProps<{
  stations: MesStation[]
}>()

const emit = defineEmits<{ refresh: [] }>()

const { hasPermission } = useAuth()
const canRework = hasPermission('action:wip:rework')

const dashboard = ref<QualityAnalyticsDashboard | null>(null)
const feedback = ref('')
const errMsg = ref('')

const dispForm = reactive({
  sn: '',
  targetStation: '',
  remark: ''
})

async function loadData() {
  errMsg.value = ''
  try {
    dashboard.value = await mesApi.getQualityAnalytics()
    if (dashboard.value.ngHoldWips.length > 0 && !dispForm.sn) {
      pickNgWip(dashboard.value.ngHoldWips[0].sn, dashboard.value.ngHoldWips[0].nextStation || '')
    }
  } catch (err: any) {
    errMsg.value = err.message
  }
}

function pickNgWip(sn: string, suggestedStation: string | null) {
  dispForm.sn = sn
  dispForm.targetStation = suggestedStation || ''
}

async function submitRework() {
  if (!dispForm.sn) return
  feedback.value = ''
  errMsg.value = ''
  try {
    const updated = await mesApi.reworkDisposition(dispForm.sn, {
      targetStation: dispForm.targetStation || undefined,
      remark: dispForm.remark || 'QE复检核准返修重做'
    })
    feedback.value = `SN [${updated.sn}] 已完成返修放行，目标重入工位: ${updated.nextStation}`
    dispForm.sn = ''
    dispForm.remark = ''
    await loadData()
    emit('refresh')
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function submitScrap() {
  if (!dispForm.sn) return
  feedback.value = ''
  errMsg.value = ''
  try {
    const updated = await mesApi.scrapWip(
      dispForm.sn,
      dispForm.remark || 'QE确认物理损伤不可修复，执行报废隔离'
    )
    feedback.value = `SN [${updated.sn}] 已正式确认为 SCRAP 报废并锁定过站`
    dispForm.sn = ''
    dispForm.remark = ''
    await loadData()
    emit('refresh')
  } catch (err: any) {
    errMsg.value = err.message
  }
}

const trendPolyline = computed(() => {
  const rows = dashboard.value?.dailyTrend || []
  if (rows.length === 0) return ''
  return rows
    .map((d, idx) => {
      const x = 35 + idx * 72
      const clamped = Math.max(0, Math.min(100, d.fpyPercent))
      const y = 135 - (clamped / 100) * 110
      return `${x},${y.toFixed(1)}`
    })
    .join(' ')
})

const stationOptionsForLine = computed(() => {
  const snObj = dashboard.value?.ngHoldWips.find((w) => w.sn === dispForm.sn)
  if (!snObj) return props.stations
  return props.stations
})

function ticketBadge(status: string) {
  if (status === 'PENDING') return 'badge badge-alarm'
  if (status === 'SCRAPPED') return 'badge badge-offline'
  return 'badge badge-running'
}

onMounted(loadData)
</script>

<template>
  <div class="qa-layout">
    <div v-if="feedback" class="alert-box success">
      <CheckCircle2 :size="15" />
      <div>{{ feedback }}</div>
    </div>
    <div v-if="errMsg" class="alert-box error">
      <AlertOctagon :size="15" />
      <div>{{ errMsg }}</div>
    </div>

    <!-- 顶部 6 大质量与 OEE 指标卡 -->
    <div class="kpi-strip" v-if="dashboard">
      <div class="kpi-card">
        <div class="kpi-label">全厂直通率 (FPY)</div>
        <div class="kpi-value text-running mono">{{ dashboard.summary.fpyPercent }}%</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">综合设备效率 (OEE)</div>
        <div class="kpi-value text-cyan mono">{{ dashboard.summary.oeePercent }}%</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">不良失效率 (PPM)</div>
        <div class="kpi-value text-amber mono">{{ dashboard.summary.ppm }}</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">待处置隔离品 (NG_HOLD)</div>
        <div class="kpi-value text-alarm mono">{{ dashboard.summary.ngHoldCount }} pcs</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">累计确认报废 (SCRAP)</div>
        <div class="kpi-value text-secondary mono">{{ dashboard.summary.scrapCount }} pcs</div>
      </div>
      <div class="kpi-card">
        <div class="kpi-label">累计停机时间损失</div>
        <div class="kpi-value text-indigo mono">{{ dashboard.summary.totalDowntimeMin }} min</div>
      </div>
    </div>

    <!-- 中区：图表分析区（产线 OEE/FPY 对标 + 7日良率曲线与 Pareto） -->
    <div class="charts-grid" v-if="dashboard">
      <div class="panel card-pad">
        <div class="panel-header">
          <div class="header-title">
            <BarChart3 :size="16" class="text-cyan" />
            <span>分产线 OEE 达成与 FPY 良率对标</span>
          </div>
          <button class="btn btn-subtle btn-xs" @click="loadData">
            <RefreshCw :size="12" /> 刷新分析
          </button>
        </div>

        <div class="line-bars">
          <div v-for="m in dashboard.lineMetrics" :key="m.lineCode" class="line-bar-item">
            <div class="lb-head">
              <div>
                <strong class="mono text-cyan">{{ m.lineCode }}</strong>
                <span class="text-xs text-muted ml-2">{{ m.lineName }}</span>
              </div>
              <div class="mono text-xs">
                OEE <strong>{{ m.oeeActual }}%</strong> (目标 {{ m.oeeTarget }}%) · FPY <strong class="text-running">{{ m.fpyActual }}%</strong>
              </div>
            </div>
            <div class="dual-bars">
              <div class="bar-bg">
                <div class="bar-val" :style="{ width: Math.min(100, m.oeeActual) + '%', background: 'var(--accent-cyan)' }"></div>
              </div>
              <div class="bar-bg">
                <div class="bar-val" :style="{ width: Math.min(100, m.fpyActual) + '%', background: 'var(--status-running)' }"></div>
              </div>
            </div>
            <div class="lb-foot mono text-xs text-muted">
              <span>完工 {{ m.completedQty }} pcs</span>
              <span>不良 {{ m.ngQty }} pcs</span>
              <span>报废 {{ m.scrapQty }} pcs</span>
              <span>停机 {{ m.downtimeMin }} min</span>
            </div>
          </div>
        </div>
      </div>

      <div class="panel card-pad">
        <div class="panel-header">
          <div class="header-title">
            <TrendingUp :size="16" class="text-running" />
            <span>近 7 日 FPY 良率趋势与缺陷 Pareto</span>
          </div>
        </div>

        <!-- SVG 7日 FPY 折线图 -->
        <svg viewBox="0 0 520 165" class="trend-svg">
          <line x1="25" y1="25" x2="500" y2="25" stroke="var(--border-subtle)" stroke-dasharray="3 3" />
          <line x1="25" y1="80" x2="500" y2="80" stroke="var(--border-subtle)" stroke-dasharray="3 3" />
          <line x1="25" y1="135" x2="500" y2="135" stroke="var(--border-strong)" />
          <text x="4" y="29" font-size="10" fill="var(--text-muted)">100%</text>
          <text x="8" y="84" font-size="10" fill="var(--text-muted)">50%</text>
          <text x="12" y="138" font-size="10" fill="var(--text-muted)">0%</text>

          <polyline
            v-if="trendPolyline"
            fill="none"
            stroke="var(--status-running)"
            stroke-width="2.5"
            :points="trendPolyline"
          />

          <g v-for="(d, idx) in dashboard.dailyTrend" :key="d.date">
            <circle
              :cx="35 + idx * 72"
              :cy="135 - (Math.max(0, Math.min(100, d.fpyPercent)) / 100) * 110"
              r="4"
              fill="var(--accent-cyan)"
            />
            <text :x="35 + idx * 72" y="152" text-anchor="middle" font-size="10" fill="var(--text-secondary)">
              {{ d.date }}
            </text>
            <text
              :x="35 + idx * 72"
              :y="122 - (Math.max(0, Math.min(100, d.fpyPercent)) / 100) * 110"
              text-anchor="middle"
              font-size="9.5"
              fill="var(--text-primary)"
            >
              {{ d.fpyPercent }}%
            </text>
          </g>
        </svg>

        <!-- 缺陷 Pareto 与停机分类分布 -->
        <div class="pareto-split">
          <div class="pareto-box">
            <div class="text-xs font-bold text-secondary mb-1">不良代码 Top Pareto</div>
            <div v-if="dashboard.defectPareto.length === 0" class="text-xs text-muted">暂无不良事件</div>
            <div v-for="p in dashboard.defectPareto" :key="p.defectCode" class="p-row">
              <span class="mono text-xs text-alarm">{{ p.defectCode }}</span>
              <span class="mono text-xs">{{ p.count }} 次 ({{ p.percent }}%)</span>
            </div>
          </div>
          <div class="pareto-box">
            <div class="text-xs font-bold text-secondary mb-1">停机损失类型分布</div>
            <div v-if="dashboard.downtimePareto.length === 0" class="text-xs text-muted">暂无停机记录</div>
            <div v-for="dt in dashboard.downtimePareto" :key="dt.downType" class="p-row">
              <span class="mono text-xs text-cyan">{{ dt.downType }}</span>
              <span class="mono text-xs">{{ dt.durationMin }}m · {{ dt.count }} 次</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 下区：单站返修放行与报废闭环处置台 -->
    <div class="bottom-grid" v-if="dashboard">
      <!-- QE 不良品处置操作卡 -->
      <div class="panel card-pad">
        <div class="panel-header">
          <div class="header-title">
            <ShieldAlert :size="16" class="text-alarm" />
            <span>单站不良处置工作台 (返修重入 / 确认报废)</span>
          </div>
        </div>

        <div v-if="!canRework" class="alert-box info">
          <div>当前角色只读分析；执行返修放行或报废判定需 <strong>QE (质量工程师) / ADMIN</strong> 授权。</div>
        </div>

        <div class="form-stack">
          <div class="field-item">
            <span class="field-label">选择处于 NG_HOLD 的隔离 SN</span>
            <select v-model="dispForm.sn" class="select mono">
              <option value="">-- 请从右侧或此处点选隔离 SN --</option>
              <option v-for="w in dashboard.ngHoldWips" :key="w.sn" :value="w.sn">
                {{ w.sn }} (工单 {{ w.woNo }} · 卡滞站 {{ w.currentStation || w.nextStation }})
              </option>
            </select>
          </div>

          <div class="field-item">
            <span class="field-label">返修重入指定工位 (仅返修有效，留空沿用当前卡滞站)</span>
            <select v-model="dispForm.targetStation" class="select mono">
              <option value="">默认恢复原阻塞工位</option>
              <option v-for="st in stationOptionsForLine" :key="st.stationCode" :value="st.stationCode">
                {{ st.stationCode }} · {{ st.stationName }}
              </option>
            </select>
          </div>

          <div class="field-item">
            <span class="field-label">处置原因 / QE 复检结论说明</span>
            <input v-model="dispForm.remark" class="input" placeholder="如：更换不良元器件后重新执行 ICT 检验，或确认不可修复报废" />
          </div>

          <div class="btn-row">
            <button
              class="btn btn-success"
              :disabled="!canRework || !dispForm.sn"
              @click="submitRework"
            >
              <RotateCcw :size="14" /> 核准返修放行 (IN_PROCESS)
            </button>
            <button
              class="btn btn-danger"
              :disabled="!canRework || !dispForm.sn"
              @click="submitScrap"
            >
              <AlertOctagon :size="14" /> 确认报废隔离 (SCRAP)
            </button>
          </div>
        </div>
      </div>

      <!-- 返修与报废处置单据台账 -->
      <div class="panel card-pad">
        <div class="panel-header">
          <div class="header-title">
            <Activity :size="16" class="text-cyan" />
            <span>单站返工 / 报废闭环处置工单</span>
          </div>
          <span class="badge badge-neutral mono">最近 {{ dashboard.tickets.length }} 笔</span>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>SN / 工单</th>
                <th>产线 / 触发站</th>
                <th>不良代码</th>
                <th>处置结论</th>
                <th>工单状态</th>
                <th>闭环人 / 说明</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="t in dashboard.tickets"
                :key="t.id"
                class="clickable-row"
                @click="t.ticketStatus === 'PENDING' && pickNgWip(t.sn, t.stationCode)"
              >
                <td class="mono">
                  <strong class="text-cyan">{{ t.sn }}</strong>
                  <div class="text-xs text-muted">{{ t.woNo }}</div>
                </td>
                <td class="mono text-xs">{{ t.lineCode }} · {{ t.stationCode }}</td>
                <td>
                  <div class="mono text-xs font-bold">{{ t.defectCode }}</div>
                  <div class="text-xs text-muted">{{ t.defectDesc }}</div>
                </td>
                <td><span class="badge badge-neutral mono">{{ t.disposition }}</span></td>
                <td><span :class="ticketBadge(t.ticketStatus)">{{ t.ticketStatus }}</span></td>
                <td class="text-xs">
                  <span class="mono">{{ t.closedBy || '待处置' }}</span> · {{ t.remark || '-' }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.qa-layout {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.kpi-strip {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 12px;
}

.kpi-card {
  padding: 12px 14px;
  border-radius: 10px;
  background: var(--bg-card);
  border: 1px solid var(--border-card);
  box-shadow: var(--shadow-sm);
}

.kpi-label {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.kpi-value {
  margin-top: 4px;
  font-size: 20px;
  font-weight: 700;
}

.charts-grid, .bottom-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.bottom-grid {
  grid-template-columns: minmax(0, 0.9fr) minmax(0, 1.35fr);
}

.card-pad {
  padding: 16px;
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.line-bars {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.line-bar-item {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.lb-head, .lb-foot {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.dual-bars {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.bar-bg {
  width: 100%;
  height: 6px;
  border-radius: 999px;
  background: var(--bg-elevated);
  overflow: hidden;
}

.bar-val {
  height: 100%;
  border-radius: 999px;
}

.trend-svg {
  width: 100%;
  height: 165px;
  background: var(--bg-subpanel);
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
}

.pareto-split {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
  margin-top: 10px;
}

.pareto-box {
  padding: 10px;
  border-radius: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.p-row {
  display: flex;
  justify-content: space-between;
  gap: 6px;
}

.form-stack {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.field-item {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.field-label {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.btn-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.table-wrap { overflow-x: auto; }
.clickable-row { cursor: pointer; }

@media (max-width: 1180px) {
  .kpi-strip { grid-template-columns: repeat(3, 1fr); }
  .charts-grid, .bottom-grid { grid-template-columns: 1fr; }
}
</style>
