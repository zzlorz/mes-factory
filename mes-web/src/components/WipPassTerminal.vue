<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  ArrowRight,
  CheckCircle2,
  Copy,
  Layers,
  QrCode,
  RefreshCw,
  RotateCcw,
  ShieldAlert,
  ShieldCheck,
  XCircle
} from 'lucide-vue-next'
import type { MesPassLog, MesStation, MesWipSn, StationPassResponse } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const { hasPermission } = useAuth()
const canWipPass = hasPermission('action:wip:pass')
const canReworkRelease = hasPermission('action:wip:rework')

const props = defineProps<{
  stations: MesStation[]
}>()

const emit = defineEmits<{
  (e: 'refresh'): void
}>()

const wipList = ref<MesWipSn[]>([])
const traceLogs = ref<MesPassLog[]>([])
const recentLogs = ref<MesPassLog[]>([])

const snInput = ref('SN-ECU-2611-0002')
const stationCode = ref('ST-ICT-04')
const requestId = ref(genReqId())
const passResult = ref<'PASS' | 'FAIL'>('PASS')
const defectCode = ref('ERR-SOLDER-BRIDGE')
const lastResponse = ref<StationPassResponse | null>(null)
const errorMsg = ref('')
const submitting = ref(false)

function genReqId() {
  return 'REQ-' + Math.random().toString(36).substring(2, 10).toUpperCase()
}

const selectedWip = computed(() => wipList.value.find((w) => w.sn === snInput.value) || null)

async function loadData() {
  const [wips, logs] = await Promise.all([mesApi.listWip(), mesApi.listRecentLogs()])
  wipList.value = wips
  recentLogs.value = logs
  if (snInput.value) {
    traceLogs.value = await mesApi.getSnTrace(snInput.value)
  }
}

function selectWip(w: MesWipSn) {
  snInput.value = w.sn
  if (w.nextStation) {
    stationCode.value = w.nextStation
  }
  requestId.value = genReqId()
  errorMsg.value = ''
  lastResponse.value = null
  mesApi.getSnTrace(w.sn).then((logs) => (traceLogs.value = logs))
}

async function submitPass(reuseRequestId = false) {
  submitting.value = true
  errorMsg.value = ''
  try {
    if (!reuseRequestId && !requestId.value) {
      requestId.value = genReqId()
    }
    const resp = await mesApi.passStation({
      requestId: requestId.value,
      sn: snInput.value.trim(),
      stationCode: stationCode.value,
      result: passResult.value,
      defectCode: passResult.value === 'FAIL' ? defectCode.value : undefined,
      cycleMs: 680,
      operatorId: 'SCANNER-WEB-01'
    })
    lastResponse.value = resp
    await loadData()
    emit('refresh')
    if (!reuseRequestId && resp.nextStation && resp.toState !== 'NG_HOLD') {
      stationCode.value = resp.nextStation
    }
  } catch (err: any) {
    errorMsg.value = err.message
    lastResponse.value = null
  } finally {
    submitting.value = false
  }
}

async function testSkipStation() {
  requestId.value = genReqId()
  stationCode.value = 'ST-PACK-05'
  await submitPass(true)
}

async function doRework(sn: string) {
  errorMsg.value = ''
  try {
    await mesApi.reworkRelease(sn)
    await loadData()
    emit('refresh')
  } catch (err: any) {
    errorMsg.value = err.message
  }
}

async function doScrap(sn: string) {
  errorMsg.value = ''
  try {
    await mesApi.scrapWip(sn, '现场复判不可修复直接报废')
    await loadData()
    emit('refresh')
  } catch (err: any) {
    errorMsg.value = err.message
  }
}

function stateBadge(state: string) {
  if (state === 'DONE') return 'badge badge-running'
  if (state === 'IN_PROCESS') return 'badge badge-cyan'
  if (state === 'NG_HOLD') return 'badge badge-alarm'
  if (state === 'SCRAP') return 'badge badge-offline'
  return 'badge badge-idle'
}

onMounted(loadData)
</script>

<template>
  <div class="wip-container">
    <!-- 左侧：扫码枪与过站状态机终端 -->
    <div class="panel terminal-panel">
      <div class="panel-header">
        <div class="header-title">
          <QrCode :size="16" class="text-cyan" />
          <span>扫码枪 / RFID 过站状态机操作终端</span>
        </div>
        <span class="badge badge-neutral mono">MySQL 行级排他锁 + 乐观锁版本校验</span>
      </div>
      <div class="text-xs text-secondary">
        内置 RequestID 唯一键幂等防重保障，防网络抖动多次扣减；严格校验工艺防跳站。
      </div>

      <!-- 扫码表单 -->
      <div class="terminal-form">
        <div class="field-item">
          <span class="field-label">产品条码 (SN · 支持条码枪直扫或右侧列表点选)</span>
          <input v-model="snInput" class="input mono font-bold text-base" placeholder="如 SN-ECU-2611-0002" />
        </div>

        <div class="field-row">
          <div class="field-item" style="flex: 1.4">
            <span class="field-label">过站工位 (Station)</span>
            <select v-model="stationCode" class="select mono">
              <option v-for="st in props.stations" :key="st.stationCode" :value="st.stationCode">
                {{ st.stationCode }} - {{ st.stationName }}
              </option>
            </select>
          </div>
          <div class="field-item" style="flex: 1.2">
            <span class="field-label">幂等请求标识号 (RequestID)</span>
            <div class="req-input-wrap">
              <input v-model="requestId" class="input mono text-xs" style="flex:1" />
              <button class="btn btn-subtle btn-xs" title="生成全新的 RequestID" @click="requestId = genReqId()">
                <RefreshCw :size="11" /> 新Req
              </button>
            </div>
          </div>
        </div>

        <!-- 判定结果选择 -->
        <div class="field-row">
          <div class="field-item" style="flex: 1">
            <span class="field-label">质量过站判定</span>
            <div class="result-toggle-group">
              <button
                type="button"
                class="res-btn"
                :class="{ active: passResult === 'PASS' }"
                @click="passResult = 'PASS'"
              >
                <CheckCircle2 :size="14" /> PASS 合格放行
              </button>
              <button
                type="button"
                class="res-btn res-btn-fail"
                :class="{ active: passResult === 'FAIL' }"
                @click="passResult = 'FAIL'"
              >
                <XCircle :size="14" /> FAIL 不良拦截
              </button>
            </div>
          </div>

          <div class="field-item" style="flex: 1" v-if="passResult === 'FAIL'">
            <span class="field-label">不良缺陷代码 (Defect Code)</span>
            <input v-model="defectCode" class="input mono font-bold text-alarm" placeholder="如 ERR-SOLDER-BRIDGE" />
          </div>
        </div>

        <!-- 当前 SN 状态诊断条 -->
        <div v-if="selectedWip" class="sn-status-box">
          <span class="text-secondary text-xs">当前状态:</span>
          <span :class="stateBadge(selectedWip.state)">{{ selectedWip.state }}</span>
          <span class="text-secondary text-xs ml-2">期望下一工位:</span>
          <span class="mono text-cyan font-bold">{{ selectedWip.nextStation || '完工 (DONE)' }}</span>
          <span class="text-muted text-xs ml-auto">版本 v{{ selectedWip.version }}</span>
        </div>

        <!-- 动作按钮区 -->
        <div class="terminal-action-row">
          <button
            class="btn btn-primary"
            :disabled="submitting || !canWipPass"
            :title="!canWipPass ? '需要 OPERATOR / PMC / ADMIN 扫码过站权限' : undefined"
            @click="requestId = genReqId(); submitPass(true)"
          >
            <CheckCircle2 :size="14" /> 正常扫码过站 (新 RequestID)
          </button>
          <button
            class="btn btn-subtle"
            :disabled="submitting || !canWipPass"
            :title="!canWipPass ? '需要 OPERATOR / PMC / ADMIN 扫码过站权限' : '使用相同的 RequestID 再次提交，验证幂等返回'"
            @click="submitPass(true)"
          >
            <Copy :size="14" /> 模拟重放 (测幂等)
          </button>
          <button
            class="btn btn-danger"
            :disabled="submitting || !canWipPass"
            :title="!canWipPass ? '需要 OPERATOR / PMC / ADMIN 扫码过站权限' : '强制跳跃工序，验证状态机防跳站拦截'"
            @click="testSkipStation"
          >
            <ShieldAlert :size="14" /> 模拟工艺跳站拦截
          </button>
        </div>
        <div v-if="!canWipPass" class="alert-box info mt-2">
          <div>当前角色仅观测状态队列；现场扫码过站需 <strong>OPERATOR / PMC / ADMIN</strong> 权限。</div>
        </div>
      </div>

      <!-- 跃迁反馈卡片 -->
      <div v-if="lastResponse" class="response-feedback" :class="{ 'idempotent-hit': lastResponse.idempotentHit }">
        <div class="rf-head">
          <div class="rf-title">
            <ShieldCheck :size="15" v-if="!lastResponse.idempotentHit" class="text-running" />
            <Copy :size="15" v-else class="text-cyan" />
            <span class="font-bold">
              {{ lastResponse.idempotentHit ? '幂等拦截命中 (未重复扣减流转，直接返回历史结果)' : '状态机跃迁成功 (State Machine Transition OK)' }}
            </span>
          </div>
          <span class="badge mono" :class="lastResponse.idempotentHit ? 'badge-cyan' : 'badge-running'">
            {{ lastResponse.idempotentHit ? 'IDEMPOTENT HIT' : 'STATE CHANGED' }}
          </span>
        </div>
        <div class="rf-body">
          <div class="rf-step mono">
            <span class="state-pill">{{ lastResponse.fromState }}</span>
            <ArrowRight :size="13" class="text-muted" />
            <span class="state-pill text-cyan">{{ lastResponse.toState }}</span>
          </div>
          <div class="rf-next">
            <span class="text-secondary">下一目标站:</span>
            <span class="mono font-bold text-cyan">{{ lastResponse.nextStation || 'DONE (已完工)' }}</span>
          </div>
        </div>
        <div class="rf-msg text-xs">{{ lastResponse.message }}</div>
      </div>

      <!-- 错误拦截信息 -->
      <div v-if="errorMsg" class="alert-box error">
        <XCircle :size="16" />
        <div class="font-medium">{{ errorMsg }}</div>
      </div>

      <!-- 单件流转追溯历史 -->
      <div class="trace-history-box">
        <div class="th-title">
          <Layers :size="13" />
          <span>当前 SN 过站审计流水 ({{ snInput }})</span>
          <span class="badge badge-neutral mono">{{ traceLogs.length }} 笔</span>
        </div>

        <div v-if="traceLogs.length === 0" class="text-xs text-muted py-2 text-center">
          暂无过站记录，请执行上方【正常扫码过站】
        </div>
        <div class="th-list" v-else>
          <div v-for="log in traceLogs" :key="log.id" class="th-item">
            <span class="mono font-bold">{{ log.stationCode }}</span>
            <span class="mono text-xs text-muted">{{ log.fromState }} ➔ {{ log.toState }}</span>
            <span :class="log.result === 'PASS' ? 'badge badge-running' : 'badge badge-alarm'">
              {{ log.result }}
            </span>
            <span class="mono text-xs text-dim ml-auto">{{ log.requestId }}</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 右侧：WIP 在制队列监控表 -->
    <div class="panel wip-table-panel">
      <div class="panel-header">
        <div class="header-title">
          <Layers :size="16" class="text-running" />
          <span>WIP 在制状态机队列看板</span>
        </div>
        <button class="btn btn-subtle btn-xs" @click="loadData">
          <RefreshCw :size="12" /> 刷新队列
        </button>
      </div>
      <div class="text-xs text-secondary">
        点击任意行载入扫码终端；当处于 NG_HOLD 时可点击【返修放行】解除隔离重新流转。
      </div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>产品条码 (SN)</th>
              <th>归属工单</th>
              <th>当前工位</th>
              <th>期望下一站</th>
              <th>生命周期状态</th>
              <th>乐观锁</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="w in wipList"
              :key="w.sn"
              class="clickable-row"
              :class="{ 'row-active': w.sn === snInput }"
              @click="selectWip(w)"
            >
              <td class="mono font-bold text-cyan">{{ w.sn }}</td>
              <td class="mono">{{ w.woNo }}</td>
              <td class="mono">{{ w.currentStation || '-' }}</td>
              <td class="mono text-cyan">{{ w.nextStation || '-' }}</td>
              <td><span :class="stateBadge(w.state)">{{ w.state }}</span></td>
              <td class="mono text-muted">v{{ w.version }}</td>
              <td>
                <div v-if="w.state === 'NG_HOLD'" class="flex gap-1.5 flex-wrap">
                  <button
                    class="btn btn-success btn-xs"
                    :disabled="!canReworkRelease"
                    :title="!canReworkRelease ? '需要 QE (质量工程师) 或 ADMIN 返修放行权限' : '解除 NG_HOLD 隔离放行'"
                    @click.stop="doRework(w.sn)"
                  >
                    <RotateCcw :size="11" /> 返修放行
                  </button>
                  <button
                    class="btn btn-danger btn-xs"
                    :disabled="!canReworkRelease"
                    :title="!canReworkRelease ? '需要 QE (质量工程师) 或 ADMIN 报废处置权限' : '确认报废并永久锁定过站'"
                    @click.stop="doScrap(w.sn)"
                  >
                    报废
                  </button>
                </div>
                <span v-else-if="w.state === 'SCRAP'" class="text-xs text-alarm mono">已报废锁定</span>
                <span v-else class="text-xs text-muted">点选载入</span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.wip-container {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
  gap: 16px;
  align-items: start;
  width: 100%;
  max-width: 100%;
  min-width: 0;
}

.terminal-panel, .wip-table-panel {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.panel-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.terminal-form {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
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

.field-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.req-input-wrap {
  display: flex;
  gap: 4px;
  align-items: center;
}

.result-toggle-group {
  display: flex;
  gap: 6px;
}

.res-btn {
  flex: 1;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 8px 12px;
  border-radius: 7px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-card);
  color: var(--text-secondary);
  font-size: 12.5px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.res-btn:hover {
  border-color: var(--border-strong);
  color: var(--text-primary);
}

.res-btn.active {
  background: var(--status-running-bg);
  border-color: var(--status-running-border);
  color: var(--text-running);
  font-weight: 600;
}

.res-btn-fail.active {
  background: var(--status-alarm-bg);
  border-color: var(--status-alarm-border);
  color: var(--text-alarm);
}

.sn-status-box {
  display: flex;
  align-items: center;
  gap: 6px;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 6px 10px;
  font-size: 12px;
}

.terminal-action-row {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

/* 跃迁反馈 */
.response-feedback {
  background: rgba(16, 185, 129, 0.06);
  border: 1px solid rgba(16, 185, 129, 0.28);
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.response-feedback.idempotent-hit {
  background: rgba(56, 189, 248, 0.06);
  border-color: rgba(56, 189, 248, 0.28);
}

.rf-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.rf-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}

.rf-body {
  display: flex;
  align-items: center;
  gap: 16px;
}

.rf-step {
  display: flex;
  align-items: center;
  gap: 6px;
}

.state-pill {
  background: var(--bg-surface);
  border: 1px solid var(--border-subtle);
  border-radius: 4px;
  padding: 2px 7px;
  font-size: 12px;
}

.trace-history-box {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.th-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--text-secondary);
}

.th-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.th-item {
  display: flex;
  align-items: center;
  gap: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 6px 10px;
  font-size: 12px;
}

.table-wrap {
  overflow-x: auto;
}

.clickable-row {
  cursor: pointer;
}

.clickable-row:hover td {
  background: rgba(2, 132, 199, 0.05) !important;
}

.row-active td {
  background: rgba(2, 132, 199, 0.09) !important;
}

.btn-xs {
  padding: 3px 8px;
  font-size: 11.5px;
}

.text-cyan { color: var(--text-cyan); }
.text-running { color: var(--text-running); }
.text-alarm { color: var(--text-alarm); }

@media (max-width: 1060px) {
  .wip-container {
    grid-template-columns: 1fr;
  }
}
</style>
