<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import {
  AlertTriangle,
  Box,
  CheckCircle2,
  Flame,
  PackageCheck,
  RefreshCw,
  ScanLine,
  ShieldAlert,
  Trash2,
  XCircle
} from 'lucide-vue-next'
import type { MesFeedingHopper, MesFeedingLog } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const emit = defineEmits<{ refresh: [] }>()

const { hasPermission } = useAuth()
const canLoadFeeding = hasPermission('action:feeding:load')

const hoppers = ref<MesFeedingHopper[]>([])
const logs = ref<MesFeedingLog[]>([])
const loading = ref(false)
const verifying = ref(false)
const alertInfo = ref<{ ok: boolean; text: string } | null>(null)

const form = reactive({
  hopperCode: '',
  materialCode: '',
  batchNo: 'LOT-2611-OK',
  supplierCode: 'SUP-CERT-01',
  specNum: '2850',
  productionDate: new Date().toISOString().slice(0, 10),
  addQty: 300
})

const selectedHopper = computed(() =>
  hoppers.value.find((h) => h.hopperCode === form.hopperCode) || hoppers.value[0] || null
)

async function loadData() {
  loading.value = true
  try {
    const [hList, lList] = await Promise.all([
      mesApi.listFeedingHoppers(),
      mesApi.listFeedingLogs()
    ])
    hoppers.value = hList
    logs.value = lList
    if (hList.length > 0 && (!form.hopperCode || !hList.some((x) => x.hopperCode === form.hopperCode))) {
      selectHopper(hList[0])
    }
  } finally {
    loading.value = false
  }
}

function selectHopper(h: MesFeedingHopper) {
  form.hopperCode = h.hopperCode
  form.materialCode = h.materialCode
  form.specNum = h.lineCode === 'LINE-SLV-03' ? '2850' : ''
}

function fillCorrectScan() {
  const h = selectedHopper.value
  if (!h) return
  form.materialCode = h.materialCode
  form.batchNo = 'LOT-' + new Date().toISOString().slice(2, 10).replace(/-/g, '') + '-A'
  form.productionDate = new Date().toISOString().slice(0, 10)
}

function fillWrongMaterialScan() {
  form.materialCode = 'ERR-WRONG-MAT-999'
  form.batchNo = 'LOT-MIX-ERR'
}

async function submitVerifyLoad() {
  if (!form.hopperCode) return
  verifying.value = true
  alertInfo.value = null
  try {
    const res = await mesApi.verifyAndLoadFeeding({
      hopperCode: form.hopperCode,
      materialCode: form.materialCode,
      batchNo: form.batchNo,
      supplierCode: form.supplierCode,
      specNum: form.specNum || undefined,
      productionDate: form.productionDate || undefined,
      addQty: form.addQty
    })
    alertInfo.value = { ok: res.verifyResult === 'OK', text: res.message }
    await loadData()
    emit('refresh')
  } catch (err: any) {
    alertInfo.value = { ok: false, text: err.message }
  } finally {
    verifying.value = false
  }
}

async function doConsume(h: MesFeedingHopper, cycles = 5) {
  alertInfo.value = null
  try {
    const updated = await mesApi.consumeFeeding(h.hopperCode, cycles)
    const msg =
      updated.status === 'SHUTDOWN'
        ? `料仓 [${updated.hopperCode}] 触发红灯停机联锁 (${updated.nowQty} <= ${updated.shutdownQty})，工位已告警并生成缺料 Andon！`
        : `料仓 [${updated.hopperCode}] 扣减成功，当前余量 ${updated.nowQty} (${updated.status})`
    alertInfo.value = { ok: updated.status !== 'SHUTDOWN', text: msg }
    await loadData()
    emit('refresh')
  } catch (err: any) {
    alertInfo.value = { ok: false, text: err.message }
  }
}

async function doClear(h: MesFeedingHopper) {
  alertInfo.value = null
  try {
    await mesApi.clearFeeding(h.hopperCode)
    alertInfo.value = { ok: true, text: `料仓 [${h.hopperCode}] 已执行清料排空` }
    await loadData()
  } catch (err: any) {
    alertInfo.value = { ok: false, text: err.message }
  }
}

function statusBadgeClass(status: string) {
  if (status === 'SHUTDOWN') return 'badge badge-alarm'
  if (status === 'WARNING') return 'badge badge-idle'
  if (status === 'REMIND') return 'badge badge-cyan'
  return 'badge badge-running'
}

function statusLabel(status: string) {
  if (status === 'SHUTDOWN') return '红灯停机锁机'
  if (status === 'WARNING') return '橙灯高危预警'
  if (status === 'REMIND') return '黄灯补料提醒'
  return '余量正常'
}

function barColor(h: MesFeedingHopper) {
  if (h.status === 'SHUTDOWN') return 'var(--status-alarm)'
  if (h.status === 'WARNING') return 'var(--status-idle)'
  if (h.status === 'REMIND') return 'var(--accent-cyan)'
  return 'var(--status-running)'
}

function feederTypeLabel(type: string) {
  if (type === 'HOPPER') return '振动盘料仓'
  if (type === 'SIDE_PLATE') return '侧板供料架'
  return 'SMT 飞达料带'
}

onMounted(loadData)
</script>

<template>
  <div class="feeding-layout">
    <!-- 上半区：振动盘 / 供料仓实时水位网格 + 扫码防错核验台 -->
    <div class="top-grid">
      <!-- 左侧：各产线振动盘与供料仓三级水位卡 -->
      <div class="panel hoppers-panel">
        <div class="panel-header">
          <div class="header-title">
            <Box :size="16" class="text-cyan" />
            <span>产线振动盘 / 供料仓余量与三级水位监控</span>
          </div>
          <button class="btn btn-subtle btn-xs" :disabled="loading" @click="loadData">
            <RefreshCw :size="12" /> 刷新水位
          </button>
        </div>

        <div class="hopper-grid">
          <div
            v-for="h in hoppers"
            :key="h.hopperCode"
            class="hopper-card"
            :class="{ selected: form.hopperCode === h.hopperCode, shutdown: h.status === 'SHUTDOWN' }"
            @click="selectHopper(h)"
          >
            <div class="hc-top">
              <div>
                <div class="hc-code mono font-bold text-cyan">{{ h.hopperCode }}</div>
                <div class="hc-name">{{ h.hopperName }}</div>
              </div>
              <span :class="statusBadgeClass(h.status)">{{ statusLabel(h.status) }}</span>
            </div>

            <div class="hc-meta mono">
              <span>{{ h.lineCode }} · {{ h.stationCode }}</span>
              <span>{{ feederTypeLabel(h.feederType) }}</span>
            </div>

            <div class="hc-mat">
              <span class="label">绑定料号:</span>
              <strong class="mono text-primary">{{ h.materialCode }}</strong>
              <span class="text-muted text-xs">({{ h.materialName }})</span>
            </div>

            <div class="hc-qty-row">
              <span class="mono font-bold">{{ h.nowQty }} / {{ h.maxQty }}</span>
              <span class="text-xs text-muted mono">单耗 {{ h.useQty }}/件 · 批次 {{ h.currentBatch || '待补料' }}</span>
            </div>

            <!-- 进度条与三段水位标注 -->
            <div class="progress-track">
              <div
                class="progress-fill"
                :style="{
                  width: Math.min(100, Math.round((h.nowQty / Math.max(1, h.maxQty)) * 100)) + '%',
                  background: barColor(h)
                }"
              ></div>
            </div>
            <div class="threshold-row mono">
              <span>提醒 ≤{{ h.remindQty }}</span>
              <span class="text-amber">报警 ≤{{ h.warningQty }}</span>
              <span class="text-alarm">停机 ≤{{ h.shutdownQty }}</span>
            </div>

            <div class="hc-actions" @click.stop>
              <button
                class="btn btn-subtle btn-xs"
                :disabled="!canLoadFeeding"
                :title="!canLoadFeeding ? '需要 OPERATOR / ADMIN 上料操作权限' : undefined"
                @click="doConsume(h, 5)"
              >
                <Flame :size="11" /> 模拟消耗 (-{{ h.useQty * 5 }})
              </button>
              <button
                class="btn btn-subtle btn-xs"
                :disabled="!canLoadFeeding"
                @click="doClear(h)"
              >
                <Trash2 :size="11" /> 清料
              </button>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧：上料扫码防错比对终端 (Poka-Yoke) -->
      <div class="panel poka-panel">
        <div class="panel-header">
          <div class="header-title">
            <ScanLine :size="16" class="text-cyan" />
            <span>上料防错扫码核验台 (Poka-Yoke)</span>
          </div>
          <span class="badge badge-cyan mono">混料 / 超效期硬拦截</span>
        </div>

        <div v-if="!canLoadFeeding" class="alert-box info">
          <ShieldAlert :size="15" />
          <div>当前角色为只读观察；现场上料防错校验与消耗扣减需 <strong>OPERATOR / ADMIN</strong> 权限。</div>
        </div>

        <div class="quick-fill-row">
          <button class="btn btn-success btn-xs" :disabled="!selectedHopper" @click="fillCorrectScan">
            <CheckCircle2 :size="11" /> 填写入合规物料码 (测放行)
          </button>
          <button class="btn btn-danger btn-xs" :disabled="!selectedHopper" @click="fillWrongMaterialScan">
            <AlertTriangle :size="11" /> 模拟误投错料码 (测防错拦截)
          </button>
        </div>

        <div class="form-stack">
          <div class="field-item">
            <span class="field-label">目标供料料仓</span>
            <select v-model="form.hopperCode" class="select mono" @change="selectHopper(selectedHopper!)">
              <option v-for="h in hoppers" :key="h.hopperCode" :value="h.hopperCode">
                {{ h.hopperCode }} ({{ h.lineCode }} · 绑定 {{ h.materialCode }})
              </option>
            </select>
          </div>

          <div class="grid-2">
            <div class="field-item">
              <span class="field-label">关联 Spec 规格号 (可选)</span>
              <input v-model="form.specNum" class="input mono" placeholder="如 2850" />
            </div>
            <div class="field-item">
              <span class="field-label">本次补料数量</span>
              <input v-model.number="form.addQty" type="number" min="1" max="5000" class="input mono font-bold" />
            </div>
          </div>

          <div class="field-item">
            <span class="field-label">扫描物料编号 (Barcode PartNo)</span>
            <input v-model="form.materialCode" class="input mono font-bold" placeholder="扫码枪扫入物料编码" />
          </div>

          <div class="grid-2">
            <div class="field-item">
              <span class="field-label">原料批次号 (Batch)</span>
              <input v-model="form.batchNo" class="input mono" />
            </div>
            <div class="field-item">
              <span class="field-label">来料生产日期 (保质期核验)</span>
              <input v-model="form.productionDate" type="date" class="input mono" />
            </div>
          </div>

          <div class="field-item">
            <span class="field-label">供应商代码 (Supplier)</span>
            <input v-model="form.supplierCode" class="input mono" />
          </div>

          <button
            class="btn btn-primary"
            :disabled="verifying || !canLoadFeeding || !form.hopperCode"
            @click="submitVerifyLoad"
          >
            <PackageCheck :size="14" /> {{ verifying ? '校验入账中...' : '执行防错比对并投料补仓' }}
          </button>
        </div>

        <div v-if="alertInfo" class="alert-box mt-2" :class="alertInfo.ok ? 'success' : 'error'">
          <CheckCircle2 v-if="alertInfo.ok" :size="15" />
          <XCircle v-else :size="15" />
          <div>{{ alertInfo.text }}</div>
        </div>
      </div>
    </div>

    <!-- 下半区：上料防错比对与供料消耗审计流水 -->
    <div class="panel logs-panel">
      <div class="panel-header">
        <div class="header-title">
          <PackageCheck :size="16" class="text-running" />
          <span>上料防错检验与补料/消耗追踪流水</span>
        </div>
        <span class="badge badge-neutral mono">最近 {{ logs.length }} 条</span>
      </div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>料仓 / 工位</th>
              <th>动作类型</th>
              <th>扫描料号</th>
              <th>批次 / Spec</th>
              <th>数量变化</th>
              <th>操作后余量</th>
              <th>防错结论</th>
              <th>校验详情</th>
              <th>操作人</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="l in logs" :key="l.id">
              <td class="mono">
                <strong class="text-cyan">{{ l.hopperCode }}</strong>
                <div class="text-xs text-muted">{{ l.lineCode }} · {{ l.stationCode }}</div>
              </td>
              <td>
                <span
                  class="badge mono"
                  :class="l.actionType === 'POKA_YOKE_NG' ? 'badge-alarm' : l.actionType === 'LOAD' ? 'badge-running' : 'badge-neutral'"
                >
                  {{ l.actionType }}
                </span>
              </td>
              <td class="mono font-bold">{{ l.materialCode }}</td>
              <td class="mono text-xs">{{ l.scanBatch || '-' }} {{ l.specNum ? '· Spec ' + l.specNum : '' }}</td>
              <td class="mono font-bold" :class="l.qtyDelta > 0 ? 'text-running' : l.qtyDelta < 0 ? 'text-amber' : ''">
                {{ l.qtyDelta > 0 ? '+' + l.qtyDelta : l.qtyDelta }}
              </td>
              <td class="mono">{{ l.qtyAfter }}</td>
              <td>
                <span :class="l.verifyResult === 'OK' ? 'badge badge-running' : 'badge badge-alarm'">
                  {{ l.verifyResult }}
                </span>
              </td>
              <td class="text-xs">{{ l.verifyMessage }}</td>
              <td class="mono text-xs">{{ l.operatorId }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.feeding-layout {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.top-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.hoppers-panel, .poka-panel, .logs-panel {
  padding: 16px;
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  gap: 10px;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.hopper-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.hopper-card {
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  background: var(--bg-subpanel);
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 7px;
  cursor: pointer;
  transition: all 0.16s ease;
}

.hopper-card:hover {
  border-color: var(--border-strong);
  background: var(--bg-card-hover);
}

.hopper-card.selected {
  border-color: var(--accent-cyan);
  box-shadow: 0 0 0 1px var(--accent-cyan-subtle);
}

.hopper-card.shutdown {
  border-color: var(--status-alarm-border);
}

.hc-top {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}

.hc-code {
  font-size: 12px;
}

.hc-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.hc-meta {
  display: flex;
  justify-content: space-between;
  font-size: 11px;
  color: var(--text-muted);
}

.hc-mat {
  font-size: 12px;
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  align-items: baseline;
}

.hc-mat .label {
  color: var(--text-secondary);
}

.hc-qty-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 12.5px;
}

.progress-track {
  width: 100%;
  height: 7px;
  border-radius: 999px;
  background: var(--bg-elevated);
  overflow: hidden;
}

.progress-fill {
  height: 100%;
  border-radius: 999px;
  transition: width 0.25s ease;
}

.threshold-row {
  display: flex;
  justify-content: space-between;
  font-size: 10.5px;
  color: var(--text-muted);
}

.hc-actions {
  display: flex;
  gap: 8px;
  padding-top: 6px;
  border-top: 1px dashed var(--border-subtle);
}

.quick-fill-row {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.form-stack {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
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
  font-weight: 500;
}

.table-wrap {
  overflow-x: auto;
}

@media (max-width: 1120px) {
  .top-grid, .hopper-grid {
    grid-template-columns: 1fr;
  }
}
</style>
