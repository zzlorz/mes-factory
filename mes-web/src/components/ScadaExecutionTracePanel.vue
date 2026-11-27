<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  Barcode,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  Clock,
  Code2,
  Copy,
  Flame,
  Layers,
  Play,
  Search,
  ShieldAlert,
  ShieldCheck,
  UploadCloud,
  XCircle
} from 'lucide-vue-next'
import type { MesLine, MesProcessExecHeader } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const { hasPermission } = useAuth()
const canScadaSim = hasPermission('action:scada:sim')
const canClearLine = hasPermission('action:line:clear')

const props = defineProps<{
  lines: MesLine[]
}>()

const emit = defineEmits<{
  (e: 'refresh'): void
}>()

const lineCode = ref('LINE-SLV-03')
const trayId = ref('TRAY-01')
const proKey = ref('')
const siteOutNum = ref('060-0')
const siteOutResult = ref(0)
const siteOutDetail = ref('OK')
const lastStation = ref('060-0')
const lastProcess = ref(12)

const activeBarcode = ref('13285001261126030001')
const simOutput = ref<any>(null)
const simError = ref('')
const showRawJson = ref(false)
const copied = ref(false)
const recentExecs = ref<MesProcessExecHeader[]>([])
const traceResult = ref<any>(null)

async function loadExecs() {
  recentExecs.value = await mesApi.listRecentExecutions()
}

async function doSiteIn() {
  simError.value = ''
  try {
    const res = await mesApi.siteIn({
      lineCode: lineCode.value,
      siteNum: '030-0',
      trayId: trayId.value,
      proKey: proKey.value.trim() || undefined
    })
    simOutput.value = res
    if (res.barcode) {
      activeBarcode.value = res.barcode
      await queryTrace()
    }
    emit('refresh')
  } catch (e: any) {
    simError.value = e.message
  }
}

async function doConfirmClear() {
  simError.value = ''
  await mesApi.confirmClearLine(lineCode.value)
  simOutput.value = {
    status: 'ok',
    message: `产线 ${lineCode.value} 已人工确认清线完成，clear_flag 拦截解除，允许自动切单！`
  }
  emit('refresh')
}

async function doSiteOut() {
  simError.value = ''
  try {
    const sampleDatas =
      siteOutNum.value === '060-0'
        ? [
            { typeName: 'ExtrusionTemp', valueType: 'Real', valueUnit: '℃', valueReal: '92.8', valueResult: '1' },
            { typeName: 'TargetThickness', valueType: 'Real', valueUnit: 'mm', valueReal: '2.36', valueResult: '1' }
          ]
        : siteOutNum.value === '160-0'
          ? [
              { typeName: 'RadialStiffness', valueType: 'Real', valueUnit: 'N/mm', valueReal: '421.0', valueResult: '1' },
              { typeName: 'LeakPass', valueType: 'Boolean', valueUnit: '', valueReal: 'true', valueResult: '1' }
            ]
          : [{ typeName: 'CycleCounter', valueType: 'Int', valueUnit: 'pcs', valueReal: '1', valueResult: '1' }]

    const res = await mesApi.siteOut({
      lineCode: lineCode.value,
      siteNum: siteOutNum.value,
      barcode: activeBarcode.value.trim(),
      result: siteOutResult.value,
      resultDetail: siteOutResult.value === 0 ? 'OK' : siteOutDetail.value,
      trayId: trayId.value,
      lastProcess: lastProcess.value,
      lastStation: lastStation.value,
      cycleTimeSec: 11.4,
      processingTimeSec: 8.9,
      stationDatas: sampleDatas
    })
    simOutput.value = res
    await loadExecs()
    await queryTrace()
    emit('refresh')
  } catch (e: any) {
    simError.value = e.message
  }
}

async function doHeaterCheck() {
  simError.value = ''
  try {
    simOutput.value = await mesApi.siteInHeater({
      lineCode: lineCode.value,
      siteNum: '180-0',
      barcode: activeBarcode.value.trim()
    })
  } catch (e: any) {
    simError.value = e.message
  }
}

async function queryTrace() {
  if (!activeBarcode.value.trim()) return
  simError.value = ''
  try {
    traceResult.value = await mesApi.traceByBarcode(activeBarcode.value.trim())
  } catch (e: any) {
    simError.value = e.message
  }
}

function copyBarcode() {
  navigator.clipboard.writeText(activeBarcode.value)
  copied.value = true
  setTimeout(() => (copied.value = false), 2000)
}

const currentLine = () => props.lines.find((l) => l.lineCode === lineCode.value)

onMounted(() => {
  loadExecs()
  queryTrace()
})
</script>

<template>
  <div class="exec-layout">
    <!-- 左侧：上位机进出站仿真控制台 -->
    <div class="panel control-card">
      <div class="card-head">
        <div class="head-title">
          <div class="icon-chip"><Play :size="16" /></div>
          <div>
            <div class="title-text">SCADA / LabVIEW 上位机进出站仿真台</div>
            <div class="title-sub">模拟工位 PLC/上位机与 MES 的协议交互 (siteIn 首站打码 / siteOut 传感器采集中转 / 烘烤超时校验)</div>
          </div>
        </div>
        <div class="line-status-chip">
          <span class="label">产线清线状态:</span>
          <span :class="currentLine()?.clearLineConfirmed ? 'badge badge-running' : 'badge badge-alarm'">
            {{ currentLine()?.clearLineConfirmed ? '已清线 · 允许切单' : '待清线 · clear_flag=1 拦截中' }}
          </span>
        </div>
      </div>

      <!-- 步骤 1：首站进站打码 -->
      <div class="step-card">
        <div class="step-header">
          <span class="step-num">01</span>
          <div class="step-info">
            <div class="step-title">首站进站打码与防混料校验 (/api/scada-sim/site-in)</div>
            <div class="step-desc">030-0 裁切站扫托盘号，自动执行清线标志检查，生成或复用 20 位产品条码</div>
          </div>
        </div>

        <div class="field-row">
          <div class="field-item" style="width: 140px">
            <span class="field-label">托盘号 (TrayID)</span>
            <input v-model="trayId" class="input mono" placeholder="如 TRAY-01" />
          </div>
          <div class="field-item" style="flex: 1">
            <span class="field-label">旧条码 (ProKey · 可选复用)</span>
            <input v-model="proKey" class="input mono" placeholder="输入已存在条码以测试托盘流转复用" />
          </div>
        </div>

        <div class="btn-group">
          <button
            class="btn btn-primary"
            :disabled="!canScadaSim"
            :title="!canScadaSim ? '需要 OPERATOR / ADMIN 产线执行权限' : undefined"
            @click="doSiteIn"
          >
            <Play :size="14" /> 首站进站打码 (生成 20 位条码)
          </button>
          <button
            class="btn btn-success"
            :disabled="!canClearLine"
            :title="!canClearLine ? '需要 OPERATOR / QE / ADMIN 清线确认权限' : undefined"
            @click="doConfirmClear"
          >
            <ShieldCheck :size="14" /> 人工清线确认 (解锁切单)
          </button>
        </div>
        <div v-if="!canScadaSim && !canClearLine" class="alert-box info mt-2">
          <div>当前角色仅查看追溯日志；进出站仿真与清线操作需 <strong>OPERATOR / QE / ADMIN</strong> 授权。</div>
        </div>
      </div>

      <!-- 步骤 2：工位出站采集与分库路由 -->
      <div class="step-card">
        <div class="step-header">
          <span class="step-num">02</span>
          <div class="step-info">
            <div class="step-title">工位出站数据采集与分工序路由 (/api/scada-sim/site-out)</div>
            <div class="step-desc">根据站点特征自动分发至 EXT/COR/VUL/CON/EOL 专属分库，实现高频数据解耦</div>
          </div>
        </div>

        <div class="field-row">
          <div class="field-item" style="flex: 1">
            <span class="field-label">当前 20/22 位产品条码</span>
            <input v-model="activeBarcode" class="input mono font-bold" placeholder="20/22 位产品条码" />
          </div>
        </div>

        <div class="field-row">
          <div class="field-item" style="flex: 1.4">
            <span class="field-label">目标过站站点 & 路由分库</span>
            <select v-model="siteOutNum" class="select mono">
              <option value="060-0">060-0 内层挤出 (路由 EXT 挤出库 · 采集温度/壁厚)</option>
              <option value="080-0">080-0 帘线缠绕 (路由 COR 帘线库 · 采集张力/节距)</option>
              <option value="140-0">140-0 清洗抽检 (路由 CON 抽检库 · 间隔校验)</option>
              <option value="160-0">160-0 EOL测试 (路由 EOL 测试库 · 刚度/气密)</option>
              <option value="050-0">050-0 SI监测站 (路由 SI 专属监测库)</option>
              <option value="010-0">010-0 NOK不良工位 (反扣上一站 OK 并记录废品)</option>
              <option value="200-0">200-0 脱模末站 (完工离线)</option>
            </select>
          </div>
          <div class="field-item" style="width: 130px">
            <span class="field-label">检测结果判定</span>
            <select v-model.number="siteOutResult" class="select">
              <option :value="0">0 = PASS (合格)</option>
              <option :value="1">1 = FAIL (不合格)</option>
            </select>
          </div>
        </div>

        <!-- NOK 不良站反扣上一站输入 -->
        <div v-if="siteOutNum === '010-0'" class="nok-panel">
          <div class="nok-title"><ShieldAlert :size="13" /> NOK 不良站参数 (反扣上站记录)</div>
          <div class="field-row">
            <div class="field-item" style="width: 120px">
              <span class="field-label">发生工位</span>
              <input v-model="lastStation" class="input mono" placeholder="如 060-0" />
            </div>
            <div class="field-item" style="width: 100px">
              <span class="field-label">发生工序</span>
              <input v-model.number="lastProcess" type="number" class="input mono" placeholder="如 12" />
            </div>
            <div class="field-item" style="flex: 1">
              <span class="field-label">不良原因明细</span>
              <input v-model="siteOutDetail" class="input mono" placeholder="如 ERR-THICKNESS-DEFECT" />
            </div>
          </div>
        </div>

        <div class="btn-group">
          <button
            class="btn btn-primary"
            :disabled="!canScadaSim"
            :title="!canScadaSim ? '需要 OPERATOR / ADMIN 产线执行权限' : undefined"
            @click="doSiteOut"
          >
            <UploadCloud :size="14" /> 上报出站传感器数据 (分库入账)
          </button>
          <button
            class="btn btn-subtle"
            :disabled="!canScadaSim"
            :title="!canScadaSim ? '需要 OPERATOR / ADMIN 产线执行权限' : undefined"
            @click="doHeaterCheck"
          >
            <Flame :size="14" style="color:#f59e0b" /> 180-0 加热站 FloorTime 校验
          </button>
        </div>
      </div>

      <!-- 错误提示 -->
      <div v-if="simError" class="alert-box error">
        <XCircle :size="16" />
        <div>{{ simError }}</div>
      </div>

      <!-- 结构化交互响应卡片 (取代生硬的 JSON 输出) -->
      <div v-if="simOutput" class="response-card">
        <div class="res-head">
          <div class="res-badge">
            <CheckCircle2 :size="14" class="text-running" />
            <span class="font-bold">上位机指令执行成功</span>
          </div>
          <button class="raw-toggle" @click="showRawJson = !showRawJson">
            <Code2 :size="12" />
            <span>{{ showRawJson ? '收起原始 JSON' : '查看原始 JSON' }}</span>
            <component :is="showRawJson ? ChevronUp : ChevronDown" :size="12" />
          </button>
        </div>

        <!-- 结构化输出参数表格 -->
        <div class="res-body">
          <div v-if="simOutput.barcode" class="res-item highlight">
            <span class="res-key">生成/绑定条码</span>
            <span class="res-val mono">{{ simOutput.barcode }}</span>
          </div>
          <div v-if="simOutput.assignedRecipeName" class="res-item">
            <span class="res-key">下发配方</span>
            <span class="res-val mono text-cyan">{{ simOutput.assignedRecipeName }}</span>
          </div>
          <div v-if="simOutput.traceBucket" class="res-item">
            <span class="res-key">路由分库</span>
            <span class="badge badge-cyan mono">{{ simOutput.traceBucket }}</span>
          </div>
          <div v-if="simOutput.heaterFloorTimeMin !== undefined" class="res-item">
            <span class="res-key">保温驻留时间</span>
            <span class="res-val mono" :class="simOutput.heaterFloorTimeMin > 120 ? 'text-alarm font-bold' : 'text-running'">
              {{ simOutput.heaterFloorTimeMin }} 分钟 (门限 120min)
            </span>
          </div>
          <div v-if="simOutput.message" class="res-item full">
            <span class="res-key">执行明细</span>
            <span class="res-val">{{ simOutput.message }}</span>
          </div>
        </div>

        <!-- 调试用的原始 JSON (可折叠) -->
        <pre v-if="showRawJson" class="json-code mono">{{ JSON.stringify(simOutput, null, 2) }}</pre>
      </div>
    </div>

    <!-- 右侧：20/22位条码结构化解码与全工序追溯 -->
    <div class="panel trace-card-container">
      <div class="card-head">
        <div class="head-title">
          <div class="icon-chip chip-cyan"><Search :size="16" /></div>
          <div>
            <div class="title-text">20/22位条码解析与全生命周期追溯</div>
            <div class="title-sub">按工序分库 (EXT / COR / CON / EOL / SI) 还原生产全过程质量档案</div>
          </div>
        </div>
      </div>

      <!-- 搜索栏 -->
      <div class="search-bar">
        <input
          v-model="activeBarcode"
          class="input mono search-input"
          placeholder="输入 20/22 位条码查询质量追溯档案..."
          @keyup.enter="queryTrace"
        />
        <button class="btn btn-primary" @click="queryTrace">
          <Search :size="14" /> 追溯查询
        </button>
      </div>

      <!-- 物理条码拟真交互展示条 (Ergonomic Barcode Strip) -->
      <div class="barcode-visual-box">
        <div class="barcode-visual-header">
          <div class="bv-left">
            <Barcode :size="16" class="text-cyan" />
            <span class="font-bold">20位条码物理编码结构</span>
            <span class="mono text-muted text-xs">({{ activeBarcode }})</span>
          </div>
          <button class="copy-btn" @click="copyBarcode">
            <Copy :size="12" />
            <span>{{ copied ? '已复制条码' : '复制' }}</span>
          </button>
        </div>

        <!-- 条形码装饰线条 (视觉拟真) -->
        <div class="barcode-lines">
          <span class="b-bar b-w2"></span><span class="b-bar b-w1"></span><span class="b-bar b-w3"></span>
          <span class="b-bar b-w1"></span><span class="b-bar b-w2"></span><span class="b-bar b-w1"></span>
          <span class="b-bar b-w4"></span><span class="b-bar b-w2"></span><span class="b-bar b-w1"></span>
          <span class="b-bar b-w3"></span><span class="b-bar b-w1"></span><span class="b-bar b-w2"></span>
          <span class="b-bar b-w2"></span><span class="b-bar b-w1"></span><span class="b-bar b-w3"></span>
          <span class="b-bar b-w1"></span><span class="b-bar b-w2"></span><span class="b-bar b-w4"></span>
          <span class="b-bar b-w1"></span><span class="b-bar b-w3"></span><span class="b-bar b-w2"></span>
          <span class="b-bar b-w1"></span><span class="b-bar b-w2"></span><span class="b-bar b-w3"></span>
        </div>

        <!-- 7 段结构化彩色解析卡片 -->
        <div v-if="traceResult?.segments" class="segments-row">
          <div class="seg-block" title="设计里程碑 (Milestone)">
            <span class="seg-name">里程碑(1)</span>
            <span class="seg-val mono">{{ traceResult.segments.designMilestone }}</span>
          </div>
          <div class="seg-block" title="生产工厂代号 (Location)">
            <span class="seg-name">工厂(1)</span>
            <span class="seg-val mono">{{ traceResult.segments.productionLocation }}</span>
          </div>
          <div class="seg-block highlight" title="4位产品规格号 (SpecNo)">
            <span class="seg-name">规格号(4)</span>
            <span class="seg-val mono text-cyan">{{ traceResult.segments.specNo }}</span>
          </div>
          <div class="seg-block" title="2位项目参考号 (Project Ref)">
            <span class="seg-name">项目号(2)</span>
            <span class="seg-val mono">{{ traceResult.segments.projectReference }}</span>
          </div>
          <div class="seg-block" title="生产日期 (YYMMDD)">
            <span class="seg-name">日期(6)</span>
            <span class="seg-val mono">{{ traceResult.segments.productionDateFormatted }}</span>
          </div>
          <div class="seg-block" title="产线机台编号 (Line/Machine)">
            <span class="seg-name">产线(2)</span>
            <span class="seg-val mono">{{ traceResult.segments.lineMachineNumber }}</span>
          </div>
          <div class="seg-block highlight-gold" title="日流水序列号 (Consecutive No)">
            <span class="seg-name">流水号(4)</span>
            <span class="seg-val mono text-gold">{{ traceResult.segments.consecutiveNumber }}</span>
          </div>
        </div>
      </div>

      <!-- 全工序执行履历时间轴 -->
      <div class="trace-section">
        <div class="section-title">
          <Layers :size="14" />
          <span>工序流转与传感器记录</span>
          <span class="badge badge-neutral" v-if="traceResult">
            {{ traceResult.records.length }} 个记录点
          </span>
        </div>

        <div v-if="traceResult && traceResult.records.length === 0" class="empty-state">
          该条码暂无出站记录，请在左侧仿真台执行【工位出站数据采集】
        </div>

        <div class="timeline" v-if="traceResult && traceResult.records.length > 0">
          <div
            v-for="(rec, index) in traceResult.records"
            :key="rec.header.id"
            class="timeline-item"
          >
            <div class="tl-marker" :class="rec.header.result === 0 ? 'marker-ok' : 'marker-ng'">
              {{ index + 1 }}
            </div>
            <div class="tl-content">
              <div class="tl-head">
                <span class="badge badge-cyan mono">{{ rec.header.traceBucket }} 库</span>
                <span class="font-bold mono">{{ rec.header.stationMachine }} · {{ rec.header.processStep }}</span>
                <span class="step-num-tag mono">#{{ rec.header.processStepNum }}</span>
                <span :class="rec.header.result === 0 ? 'badge badge-running' : 'badge badge-alarm'">
                  {{ rec.header.result === 0 ? 'PASS' : 'NG (' + rec.header.resultDetail + ')' }}
                </span>
                <div class="tl-cycle">
                  <Clock :size="12" />
                  <span class="mono">节拍 {{ rec.header.cycleTimeSec }}s</span>
                </div>
              </div>

              <!-- 传感器参数指标药丸 -->
              <div class="tl-params" v-if="rec.values.length > 0">
                <div v-for="v in rec.values" :key="v.id" class="param-pill">
                  <span class="param-name">{{ v.parameterName }}:</span>
                  <strong class="mono param-value">
                    {{ v.parameterValueDecimal ?? v.parameterValueNumber ?? v.parameterValueText ?? v.parameterValueBoolean }}
                  </strong>
                  <span class="param-unit">{{ v.parameterUnit }}</span>
                </div>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 最近出站流水速览 -->
      <div class="recent-section">
        <div class="section-title">
          <span>最近出站历史流水</span>
          <span class="text-xs text-muted font-normal">(点击条码一键追溯)</span>
        </div>
        <table class="data-table">
          <thead>
            <tr>
              <th>路由分库</th>
              <th>20位条码</th>
              <th>站点</th>
              <th>判定</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="h in recentExecs.slice(0, 5)"
              :key="h.id"
              class="clickable-row"
              @click="activeBarcode = h.barcodeSleeve; queryTrace()"
            >
              <td><span class="badge badge-cyan mono">{{ h.traceBucket }}</span></td>
              <td class="mono font-medium text-cyan">{{ h.barcodeSleeve }}</td>
              <td class="mono">{{ h.stationMachine }}</td>
              <td>
                <span :class="h.result === 0 ? 'badge badge-running' : 'badge badge-alarm'">
                  {{ h.result === 0 ? 'OK' : 'NG' }}
                </span>
              </td>
              <td>
                <button class="btn btn-subtle text-xs py-1 px-2" @click.stop="activeBarcode = h.barcodeSleeve; queryTrace()">
                  查询
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.exec-layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
  gap: 16px;
  align-items: start;
  width: 100%;
  max-width: 100%;
  min-width: 0;
}

.panel {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

/* 标题栏 */
.card-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.head-title {
  display: flex;
  align-items: center;
  gap: 10px;
}

.icon-chip {
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--accent-cyan-subtle);
  border: 1px solid var(--border-accent);
  color: var(--accent-cyan);
  display: flex;
  align-items: center;
  justify-content: center;
}

.title-text {
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.title-sub {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
  line-height: 1.45;
}

.line-status-chip {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

/* 步骤卡片 */
.step-card {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.step-header {
  display: flex;
  align-items: center;
  gap: 10px;
}

.step-num {
  font-size: 12px;
  font-weight: 700;
  font-family: var(--font-mono);
  background: var(--bg-elevated);
  color: var(--accent-cyan);
  padding: 2px 7px;
  border-radius: 5px;
  border: 1px solid var(--border-accent);
}

.step-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.step-desc {
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.45;
}

.field-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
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

.btn-group {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

/* NOK 专属输入面板 */
.nok-panel {
  background: rgba(244, 63, 94, 0.08);
  border: 1px solid rgba(244, 63, 94, 0.25);
  border-radius: 8px;
  padding: 10px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.nok-title {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-alarm);
}

/* 结构化响应卡片 */
.response-card {
  background: var(--status-running-bg);
  border: 1px solid var(--status-running-border);
  border-radius: 10px;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.res-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.res-badge {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-running);
}

.raw-toggle {
  background: transparent;
  border: none;
  color: var(--text-secondary);
  font-size: 11.5px;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 4px;
  transition: color 0.15s;
}

.raw-toggle:hover {
  color: var(--text-primary);
}

.res-body {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(180px, 1fr));
  gap: 8px;
}

.res-item {
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 6px 10px;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.res-item.highlight {
  border-color: var(--border-accent);
  background: var(--accent-cyan-subtle);
}

.res-item.full {
  grid-column: 1 / -1;
}

.res-key {
  font-size: 11px;
  color: var(--text-secondary);
}

.res-val {
  font-size: 12.5px;
  color: var(--text-primary);
}

.json-code {
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 8px 12px;
  font-size: 11.5px;
  max-height: 160px;
  overflow: auto;
  margin: 0;
  color: var(--accent-cyan);
}

/* 右侧追溯面板 */
.search-bar {
  display: flex;
  gap: 8px;
}

.search-input {
  flex: 1;
}

/* 拟真条形码视觉卡片 */
.barcode-visual-box {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-card);
  border-radius: 10px;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.barcode-visual-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.bv-left {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.copy-btn {
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  color: var(--text-secondary);
  border-radius: 5px;
  padding: 3px 8px;
  font-size: 11.5px;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 4px;
  transition: all 0.15s;
}

.copy-btn:hover {
  background: var(--bg-card-hover);
  color: var(--text-primary);
}

.barcode-lines {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 3px;
  height: 32px;
  background: var(--bg-barcode);
  border-radius: 6px;
  padding: 0 16px;
  border: 1px solid var(--border-subtle);
}

.b-bar {
  height: 24px;
  background: var(--text-primary);
  border-radius: 1px;
}
.b-w1 { width: 1.5px; }
.b-w2 { width: 3px; }
.b-w3 { width: 4.5px; }
.b-w4 { width: 6px; }

.segments-row {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(80px, 1fr));
  gap: 6px;
}

.seg-block {
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 6px 8px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  text-align: center;
}

.seg-block.highlight {
  border-color: rgba(56, 189, 248, 0.4);
  background: rgba(56, 189, 248, 0.08);
}

.seg-block.highlight-gold {
  border-color: rgba(245, 158, 11, 0.4);
  background: rgba(245, 158, 11, 0.08);
}

.seg-name {
  font-size: 10.5px;
  color: var(--text-secondary);
}

.seg-val {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

/* 时间轴 */
.trace-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.empty-state {
  padding: 24px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-muted);
  background: var(--bg-subpanel-light);
  border: 1px dashed var(--border-subtle);
  border-radius: 8px;
}

.timeline {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.timeline-item {
  display: flex;
  gap: 12px;
  align-items: flex-start;
}

.tl-marker {
  width: 24px;
  height: 24px;
  border-radius: 50%;
  font-size: 11px;
  font-weight: 700;
  font-family: var(--font-mono);
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  margin-top: 6px;
}

.marker-ok {
  background: var(--status-running-bg);
  border: 1px solid var(--status-running-border);
  color: var(--text-running);
}

.marker-ng {
  background: var(--status-alarm-bg);
  border: 1px solid var(--status-alarm-border);
  color: var(--text-alarm);
}

.tl-content {
  flex: 1;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.tl-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  font-size: 12.5px;
}

.step-num-tag {
  color: var(--text-secondary);
  font-size: 11.5px;
}

.tl-cycle {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 11.5px;
  color: var(--text-muted);
}

.tl-params {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.param-pill {
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 5px;
  padding: 3px 8px;
  font-size: 11.5px;
  display: flex;
  align-items: center;
  gap: 4px;
}

.param-name {
  color: var(--text-secondary);
}

.param-value {
  color: var(--text-primary);
}

.param-unit {
  color: var(--text-muted);
  font-size: 10.5px;
}

/* 最近历史表格 */
.recent-section {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin-top: 4px;
}

.clickable-row {
  cursor: pointer;
}

.clickable-row:hover td {
  background: rgba(56, 189, 248, 0.05) !important;
}

.text-running { color: var(--text-running); }
.text-cyan { color: var(--text-cyan); }
.text-gold { color: var(--text-amber); }
.text-alarm { color: var(--text-alarm); }

@media (max-width: 1060px) {
  .exec-layout {
    grid-template-columns: 1fr;
  }
}
</style>
