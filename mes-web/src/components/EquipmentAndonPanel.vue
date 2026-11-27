<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import {
  AlertTriangle,
  BellRing,
  CheckCircle2,
  Hammer,
  RefreshCw,
  RotateCcw,
  ShieldCheck,
  Wrench
} from 'lucide-vue-next'
import type { MesAlarmCode, MesDowntimeAndon, MesStation, MesToolingAsset } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const props = defineProps<{
  stations: MesStation[]
}>()

const emit = defineEmits<{ refresh: [] }>()

const { hasPermission } = useAuth()
const canMaintainTooling = hasPermission('action:equipment:maintain')
const canHandleAndon = hasPermission('action:andon:handle')

const toolings = ref<MesToolingAsset[]>([])
const alarmCodes = ref<MesAlarmCode[]>([])
const andons = ref<MesDowntimeAndon[]>([])
const feedback = ref('')
const errMsg = ref('')

const replaceTarget = ref<MesToolingAsset | null>(null)
const replaceForm = reactive({
  snNo: '',
  maxTimes: 12000
})

const andonForm = reactive({
  stationCode: '',
  alarmCode: 'ALM-202',
  downType: 'EQUIPMENT',
  downReason: ''
})

const resolveNotes = reactive<Record<number, string>>({})

async function loadAll() {
  errMsg.value = ''
  try {
    const [t, c, a] = await Promise.all([
      mesApi.listToolings(),
      mesApi.listAlarmCodes(),
      mesApi.listAndonRecords()
    ])
    toolings.value = t
    alarmCodes.value = c
    andons.value = a
    if (!andonForm.stationCode && props.stations.length > 0) {
      andonForm.stationCode = props.stations[0].stationCode
    }
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function simulateUsage(t: MesToolingAsset) {
  feedback.value = ''
  errMsg.value = ''
  try {
    const updated = await mesApi.useTooling(t.toolCode, 500)
    feedback.value =
      updated.healthStatus === 'EXPIRED'
        ? `工装 [${updated.toolCode}] 已达到寿命阈值 (${updated.nowTimes}/${updated.maxTimes})，已触发超期预警与 Andon！`
        : `工装 [${updated.toolCode}] 累计运行次数更新为 ${updated.nowTimes}/${updated.maxTimes} (${updated.healthStatus})`
    await loadAll()
    emit('refresh')
  } catch (err: any) {
    errMsg.value = err.message
  }
}

function openReplace(t: MesToolingAsset) {
  replaceTarget.value = t
  replaceForm.snNo = 'SN-NEW-' + new Date().toISOString().slice(11, 19).replace(/:/g, '')
  replaceForm.maxTimes = t.maxTimes
}

async function submitReplace() {
  if (!replaceTarget.value) return
  feedback.value = ''
  errMsg.value = ''
  try {
    await mesApi.replaceTooling(replaceTarget.value.toolCode, {
      snNo: replaceForm.snNo,
      maxTimes: replaceForm.maxTimes
    })
    feedback.value = `工装 [${replaceTarget.value.toolCode}] 已更换为 [${replaceForm.snNo}]，寿命已归零并关闭相关工装超期停机单！`
    replaceTarget.value = null
    await loadAll()
    emit('refresh')
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function submitAndonTrigger() {
  if (!andonForm.stationCode) return
  feedback.value = ''
  errMsg.value = ''
  try {
    const st = props.stations.find((s) => s.stationCode === andonForm.stationCode)
    await mesApi.triggerAndon({
      lineCode: st?.lineCode,
      stationCode: andonForm.stationCode,
      alarmCode: andonForm.alarmCode,
      downType: andonForm.downType,
      downReason: andonForm.downReason
    })
    feedback.value = `工位 [${andonForm.stationCode}] 已发布 Andon 异常呼救并联动切换工位状态`
    andonForm.downReason = ''
    await loadAll()
    emit('refresh')
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function handleAck(id: number) {
  feedback.value = ''
  errMsg.value = ''
  try {
    await mesApi.ackAndon(id)
    feedback.value = `Andon #${id} 已响应签收，维护人员已到位`
    await loadAll()
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function handleResolve(id: number) {
  feedback.value = ''
  errMsg.value = ''
  try {
    const note = resolveNotes[id] || '故障排查处理完毕，设备恢复正常生产'
    await mesApi.resolveAndon(id, note)
    feedback.value = `Andon #${id} 已关闭并计算停机时间，工位状态已自动恢复 RUNNING`
    await loadAll()
    emit('refresh')
  } catch (err: any) {
    errMsg.value = err.message
  }
}

function healthBadge(status: string) {
  if (status === 'EXPIRED') return 'badge badge-alarm'
  if (status === 'ADVENT') return 'badge badge-idle'
  return 'badge badge-running'
}

function andonBadge(status: string) {
  if (status === 'OPEN') return 'badge badge-alarm'
  if (status === 'ACK') return 'badge badge-idle'
  return 'badge badge-running'
}

function usagePct(t: MesToolingAsset) {
  return Math.min(100, Math.round((t.nowTimes * 100) / Math.max(1, t.maxTimes)))
}

onMounted(loadAll)
</script>

<template>
  <div class="eq-layout">
    <div v-if="feedback" class="alert-box success">
      <CheckCircle2 :size="15" />
      <div>{{ feedback }}</div>
    </div>
    <div v-if="errMsg" class="alert-box error">
      <AlertTriangle :size="15" />
      <div>{{ errMsg }}</div>
    </div>

    <!-- 上半区：左工装寿命台账 + 右现场 Andon 停机触发台 -->
    <div class="top-grid">
      <!-- 工装模具寿命健康管理 -->
      <div class="panel card-pad">
        <div class="panel-header">
          <div class="header-title">
            <Wrench :size="16" class="text-cyan" />
            <span>关键工装 / 模具寿命监控与换新台账</span>
          </div>
          <button class="btn btn-subtle btn-xs" @click="loadAll">
            <RefreshCw :size="12" /> 刷新
          </button>
        </div>

        <!-- 换新小窗 -->
        <div v-if="replaceTarget" class="replace-box">
          <div class="text-xs font-bold text-cyan mb-2">
            正在更换工装: {{ replaceTarget.toolCode }} ({{ replaceTarget.toolName }} · 原SN {{ replaceTarget.snNo }})
          </div>
          <div class="flex gap-2 flex-wrap items-center">
            <input v-model="replaceForm.snNo" class="input mono" placeholder="新工装序列号" style="flex:1.2" />
            <input v-model.number="replaceForm.maxTimes" type="number" min="100" class="input mono" placeholder="额定次数" style="width:120px" />
            <button class="btn btn-success btn-xs" @click="submitReplace">
              <ShieldCheck :size="12" /> 确认换新并清零
            </button>
            <button class="btn btn-subtle btn-xs" @click="replaceTarget = null">取消</button>
          </div>
        </div>

        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>工装编号 / 名称</th>
                <th>产线 / 工位</th>
                <th>在机序列号</th>
                <th>寿命次数进度</th>
                <th>有效期至</th>
                <th>健康态</th>
                <th>维保操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="t in toolings" :key="t.toolCode">
                <td>
                  <div class="mono font-bold text-cyan">{{ t.toolCode }}</div>
                  <div class="text-xs text-muted">{{ t.toolName }}</div>
                </td>
                <td class="mono text-xs">{{ t.lineCode }} · {{ t.stationCode }}</td>
                <td class="mono text-xs">{{ t.snNo }}</td>
                <td style="min-width:140px">
                  <div class="text-xs mono">{{ t.nowTimes }} / {{ t.maxTimes }} ({{ usagePct(t) }}%)</div>
                  <div class="life-track">
                    <div
                      class="life-fill"
                      :style="{
                        width: usagePct(t) + '%',
                        background: t.healthStatus === 'EXPIRED' ? 'var(--status-alarm)' : t.healthStatus === 'ADVENT' ? 'var(--status-idle)' : 'var(--status-running)'
                      }"
                    ></div>
                  </div>
                </td>
                <td class="mono text-xs">{{ t.expireDate }}</td>
                <td>
                  <span :class="healthBadge(t.healthStatus)">
                    {{ t.healthStatus === 'EXPIRED' ? '已超期' : t.healthStatus === 'ADVENT' ? '临期预警' : '健康' }}
                  </span>
                </td>
                <td>
                  <div class="flex gap-1.5">
                    <button
                      class="btn btn-subtle btn-xs"
                      :disabled="!canMaintainTooling"
                      :title="!canMaintainTooling ? '需要 PE / ADMIN 设备维保权限' : '模拟运行500次'"
                      @click="simulateUsage(t)"
                    >
                      +500次
                    </button>
                    <button
                      class="btn btn-primary btn-xs"
                      :disabled="!canMaintainTooling"
                      :title="!canMaintainTooling ? '需要 PE / ADMIN 设备维保权限' : '更换新工装并复位计数'"
                      @click="openReplace(t)"
                    >
                      <RotateCcw :size="11" /> 换新
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>

      <!-- 现场 Andon 停机呼救面板 -->
      <div class="panel card-pad">
        <div class="panel-header">
          <div class="header-title">
            <BellRing :size="16" class="text-alarm" />
            <span>Andon 现场异常呼救与停机上报</span>
          </div>
        </div>

        <div class="form-stack">
          <div class="field-item">
            <span class="field-label">异常工位 (自动绑定产线)</span>
            <select v-model="andonForm.stationCode" class="select mono">
              <option v-for="s in props.stations" :key="s.stationCode" :value="s.stationCode">
                {{ s.stationCode }} · {{ s.stationName }} ({{ s.lineCode }})
              </option>
            </select>
          </div>

          <div class="field-item">
            <span class="field-label">标准故障代码</span>
            <select v-model="andonForm.alarmCode" class="select mono">
              <option v-for="c in alarmCodes" :key="c.alarmCode" :value="c.alarmCode">
                {{ c.alarmCode }} · {{ c.alarmName }} ({{ c.severity }})
              </option>
            </select>
          </div>

          <div class="field-item">
            <span class="field-label">停机损失归类</span>
            <select v-model="andonForm.downType" class="select">
              <option value="EQUIPMENT">EQUIPMENT · 设备机械/电气故障</option>
              <option value="TOOLING">TOOLING · 模具/工装寿命异常</option>
              <option value="MATERIAL">MATERIAL · 缺料/来料异常等待</option>
              <option value="QUALITY">QUALITY · 质量首检/连续不良锁机</option>
            </select>
          </div>

          <div class="field-item">
            <span class="field-label">异常现场描述</span>
            <textarea
              v-model="andonForm.downReason"
              rows="2"
              class="input"
              placeholder="输入异常现象细节（留空则沿用标准故障名称）"
            ></textarea>
          </div>

          <button
            class="btn btn-danger"
            :disabled="!canHandleAndon || !andonForm.stationCode"
            :title="!canHandleAndon ? '需要 Andon 处理权限' : undefined"
            @click="submitAndonTrigger"
          >
            <BellRing :size="14" /> 发起 Andon 异常停机呼救
          </button>
        </div>

        <!-- 故障码标准处理对策速查 -->
        <div class="solution-box mt-3">
          <div class="text-xs font-bold text-secondary mb-1">标准故障知识库 (SOP)</div>
          <div v-for="c in alarmCodes" :key="c.alarmCode" class="sol-item">
            <span class="mono font-bold text-cyan">{{ c.alarmCode }}</span>
            <span class="text-xs text-primary">{{ c.alarmName }}：</span>
            <span class="text-xs text-muted">{{ c.solution }}</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 下半区：Andon 停机闭环处置队列 -->
    <div class="panel card-pad">
      <div class="panel-header">
        <div class="header-title">
          <Hammer :size="16" class="text-amber" />
          <span>Andon 报警与停机维修闭环履历</span>
        </div>
        <span class="badge badge-neutral mono">共 {{ andons.length }} 笔停机单</span>
      </div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>#ID / 产线工位</th>
              <th>告警码与类别</th>
              <th>停机原因</th>
              <th>状态</th>
              <th>停机耗时</th>
              <th>发起人 / 关闭人</th>
              <th>维修对策与闭环操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="a in andons" :key="a.id">
              <td class="mono">
                <strong>#{{ a.id }}</strong>
                <div class="text-xs text-cyan">{{ a.lineCode }} · {{ a.stationCode }}</div>
              </td>
              <td>
                <div class="mono font-bold">{{ a.alarmCode }} · {{ a.alarmName }}</div>
                <span class="badge badge-neutral mono mt-1">{{ a.downType }}</span>
              </td>
              <td class="text-xs">{{ a.downReason }}</td>
              <td><span :class="andonBadge(a.andonStatus)">{{ a.andonStatus }}</span></td>
              <td class="mono font-bold">{{ a.durationSec > 0 ? a.durationSec + 's' : '进行中' }}</td>
              <td class="mono text-xs">
                <div>报: {{ a.reportedBy }}</div>
                <div class="text-muted">修: {{ a.resolvedBy || '-' }}</div>
              </td>
              <td style="min-width:260px">
                <div v-if="a.andonStatus === 'RESOLVED'" class="text-xs text-running">
                  {{ a.solutionNote }}
                </div>
                <div v-else class="flex gap-1.5 items-center flex-wrap">
                  <button
                    v-if="a.andonStatus === 'OPEN'"
                    class="btn btn-subtle btn-xs"
                    :disabled="!canHandleAndon"
                    @click="handleAck(a.id)"
                  >
                    签收响应
                  </button>
                  <input
                    v-model="resolveNotes[a.id]"
                    class="input input-xs"
                    placeholder="处理对策说明"
                    style="width:140px; padding:4px 8px; font-size:12px"
                  />
                  <button
                    class="btn btn-success btn-xs"
                    :disabled="!canHandleAndon"
                    @click="handleResolve(a.id)"
                  >
                    <CheckCircle2 :size="11" /> 闭环恢复
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.eq-layout {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.top-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.55fr) minmax(0, 1fr);
  gap: 16px;
  align-items: start;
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

.replace-box {
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--accent-cyan-subtle);
  border: 1px solid var(--border-accent);
  margin-bottom: 12px;
}

.life-track {
  width: 100%;
  height: 6px;
  border-radius: 999px;
  background: var(--bg-elevated);
  margin-top: 4px;
  overflow: hidden;
}

.life-fill {
  height: 100%;
  border-radius: 999px;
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

.solution-box {
  padding: 10px;
  border-radius: 8px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.sol-item {
  display: flex;
  gap: 6px;
  align-items: baseline;
  flex-wrap: wrap;
}

.mt-3 { margin-top: 12px; }
.mb-2 { margin-bottom: 8px; }
.table-wrap { overflow-x: auto; }

@media (max-width: 1120px) {
  .top-grid {
    grid-template-columns: 1fr;
  }
}
</style>
