<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
  CheckCircle,
  CheckCircle2,
  ChevronDown,
  ChevronUp,
  ClipboardList,
  Code2,
  Cpu,
  Pause,
  Play,
  Plus,
  Send,
  Tag,
  Zap
} from 'lucide-vue-next'
import type { MesLine, MesProcessRoute, MesRecipeProject, MesWorkOrder } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const { hasPermission, hasAnyPermission, canAccessLine } = useAuth()
const canManageWo = hasPermission('action:workorder:manage')
const canGenSn = hasAnyPermission(['action:wip:pass', 'action:workorder:manage'])

const props = defineProps<{
  lines: MesLine[]
}>()

const emit = defineEmits<{
  (e: 'refresh'): void
}>()

const workOrders = ref<MesWorkOrder[]>([])
const routes = ref<MesProcessRoute[]>([])
const projects = ref<MesRecipeProject[]>([])
const message = ref('')
const errMessage = ref('')
const downrecipeResult = ref<any>(null)
const showRawDownrecipe = ref(false)

const form = ref({
  woNo: 'WO-VC-' + Math.floor(100 + Math.random() * 899),
  productCode: '2850-01',
  productName: 'ZAX 空气悬架减震套管',
  lineCode: 'LINE-SLV-03',
  routeCode: 'RT-ECU-V1',
  planQty: 20,
  recipeProjectId: 1 as number | null,
  clearFlag: '0',
  sortOrder: 2
})

async function loadOrders() {
  const [wo, rt, pr] = await Promise.all([
    mesApi.listWorkOrders(),
    mesApi.listRoutes(),
    mesApi.listProjectRecipes()
  ])
  workOrders.value = wo
  routes.value = rt
  projects.value = pr
  if (pr.length > 0 && !pr.some((p) => p.id === form.value.recipeProjectId)) {
    form.value.recipeProjectId = pr[0].id
  }
}

async function createOrder() {
  message.value = ''
  errMessage.value = ''
  try {
    await mesApi.createWorkOrder(form.value)
    message.value = `工单 ${form.value.woNo} 创建成功，已按优先级写入排产队列`
    form.value.woNo = 'WO-VC-' + Math.floor(100 + Math.random() * 899)
    await loadOrders()
    emit('refresh')
  } catch (err: any) {
    errMessage.value = err.message
  }
}

async function changeStatus(woNo: string, status: string) {
  errMessage.value = ''
  await mesApi.updateWorkOrderStatus(woNo, status)
  await loadOrders()
  emit('refresh')
}

async function triggerDownrecipe(woNo: string) {
  message.value = ''
  errMessage.value = ''
  try {
    const res = await mesApi.downrecipe(woNo)
    downrecipeResult.value = res
    message.value = `工单 ${woNo} 配方已成功推送至 SCADA (${res.sitesArray.length} 个工位下发完成) 并激活当前工单为 RUNNING`
    await loadOrders()
    emit('refresh')
  } catch (err: any) {
    errMessage.value = err.message
  }
}

async function toggleClearFlag(wo: MesWorkOrder) {
  errMessage.value = ''
  const nextFlag = wo.clearFlag === '1' ? '0' : '1'
  await mesApi.updateWoSchedule(wo.woNo, {
    clearFlag: nextFlag,
    sortOrder: wo.sortOrder,
    recipeProjectId: wo.recipeProjectId
  })
  message.value = `工单 ${wo.woNo} 清线标志已切换为 ${nextFlag === '1' ? '1 (完工必须人工确认清线防混料)' : '0 (连续生产自动切单)'}`
  await loadOrders()
}

async function generateSns(woNo: string) {
  const created = await mesApi.generateSn(woNo, 5)
  message.value = `工单 ${woNo} 已批量生成 ${created.length} 个在制 WIP SN 批次码 (${created[0]?.sn} ...)`
  emit('refresh')
}

function woBadge(status: string) {
  if (status === 'RUNNING') return 'badge badge-running'
  if (status === 'COMPLETED') return 'badge badge-running'
  if (status === 'RELEASED') return 'badge badge-cyan'
  if (status === 'PAUSED') return 'badge badge-idle'
  return 'badge badge-offline'
}

onMounted(loadOrders)
</script>

<template>
  <div class="wo-container">
    <!-- 新建生产工单面板 -->
    <div class="panel create-panel">
      <div class="panel-header">
        <div class="header-title">
          <ClipboardList :size="16" class="text-cyan" />
          <span>新建生产工单 (绑定 Project Recipe · 清线防混料 · 优先级排产)</span>
        </div>
        <span class="badge badge-neutral mono">LINE-SLV-03 专线排产</span>
      </div>

      <div v-if="!canManageWo" class="alert-box info">
        <div><strong>只读浏览模式：</strong>新建工单、下达开工与全线配方下载需 <strong>PMC / ADMIN</strong> 排产管理权限。</div>
      </div>

      <div class="form-grid">
        <div class="field-item">
          <span class="field-label">工单编号 (WoNo)</span>
          <input v-model="form.woNo" class="input mono font-bold" placeholder="如 WO-VC-101" />
        </div>
        <div class="field-item">
          <span class="field-label">物料代码</span>
          <input v-model="form.productCode" class="input mono" placeholder="如 2850-01" />
        </div>
        <div class="field-item" style="flex: 1.4">
          <span class="field-label">产品名称</span>
          <input v-model="form.productName" class="input" placeholder="产品型号规格描述" />
        </div>
        <div class="field-item">
          <span class="field-label">目标生产线</span>
          <select v-model="form.lineCode" class="select mono">
            <option
              v-for="l in props.lines.filter((item) => canAccessLine(item.lineCode))"
              :key="l.lineCode"
              :value="l.lineCode"
            >
              {{ l.lineCode }} - {{ l.lineName }}
            </option>
          </select>
        </div>
        <div class="field-item" style="flex: 1.5">
          <span class="field-label">绑定项目配方 (Project Recipe)</span>
          <select v-model.number="form.recipeProjectId" class="select mono">
            <option :value="null">(仅走 X6 流程图路线)</option>
            <option v-for="p in projects" :key="p.id" :value="p.id">
              Project: {{ p.projectName }} (Ref {{ p.projectReference }})
            </option>
          </select>
        </div>
        <div class="field-item" style="width: 170px">
          <span class="field-label">清线防混料控制 (clearFlag)</span>
          <select v-model="form.clearFlag" class="select">
            <option value="0">0 · 连续生产无需清线</option>
            <option value="1">1 · 必须人工确认清线</option>
          </select>
        </div>
        <div class="field-item" style="width: 110px">
          <span class="field-label">计划数量 (pcs)</span>
          <input v-model.number="form.planQty" type="number" min="1" class="input mono font-bold" />
        </div>
        <div class="field-item" style="width: 100px">
          <span class="field-label">排产序号</span>
          <input v-model.number="form.sortOrder" type="number" min="1" class="input mono" />
        </div>
        <button
          class="btn btn-primary self-end"
          :disabled="!canManageWo"
          :title="!canManageWo ? '需要 PMC / ADMIN 排产管理权限' : undefined"
          @click="createOrder"
        >
          <Plus :size="14" /> 创建生产工单
        </button>
      </div>

      <div v-if="message" class="alert-box success">
        <CheckCircle2 :size="15" />
        <div>{{ message }}</div>
      </div>
      <div v-if="errMessage" class="alert-box error">
        <div>{{ errMessage }}</div>
      </div>
    </div>

    <!-- 工单执行与排产列表 -->
    <div class="panel list-panel">
      <div class="panel-header">
        <div class="header-title">
          <Zap :size="16" class="text-running" />
          <span>车间工单执行队列 · 清线防混料控制 &amp; SCADA 全线配方下载</span>
        </div>
        <span class="badge badge-neutral mono">{{ workOrders.length }} 张工单在排</span>
      </div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>排产序</th>
              <th>工单号</th>
              <th>产品物料名称</th>
              <th>产线 / 绑定配方</th>
              <th>清线标志 (clearFlag)</th>
              <th>生产进度 (完工 / 计划)</th>
              <th>不良品</th>
              <th>工单状态</th>
              <th>生产调度操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="wo in workOrders" :key="wo.woNo">
              <td class="mono font-bold text-center" style="width: 50px">#{{ wo.sortOrder ?? '-' }}</td>
              <td class="mono font-bold text-cyan">{{ wo.woNo }}</td>
              <td>{{ wo.productName }}</td>
              <td class="mono text-xs">
                {{ wo.lineCode }} ·
                <span class="text-cyan">{{ wo.recipeProjectId ? 'Proj #' + wo.recipeProjectId : wo.routeCode }}</span>
              </td>
              <td>
                <button
                  class="badge clickable-badge"
                  :class="wo.clearFlag === '1' ? 'badge-alarm' : 'badge-running'"
                  :disabled="!canManageWo"
                  :title="!canManageWo ? '需要 PMC / ADMIN 排产管理权限' : '点击可直接切换此工单的清线控制标志'"
                  @click="toggleClearFlag(wo)"
                >
                  {{ wo.clearFlag === '1' ? '1 · 必须清线' : '0 · 自动切单' }}
                </button>
              </td>
              <td>
                <div class="progress-container">
                  <span class="mono text-xs font-bold">{{ wo.completedQty }} / {{ wo.planQty }}</span>
                  <div class="progress-track">
                    <div
                      class="progress-bar"
                      :style="{ width: `${Math.min(100, (wo.completedQty / wo.planQty) * 100)}%` }"
                    ></div>
                  </div>
                </div>
              </td>
              <td class="mono font-bold" :class="wo.ngQty > 0 ? 'text-alarm' : 'text-muted'">
                {{ wo.ngQty }}
              </td>
              <td><span :class="woBadge(wo.status)">{{ wo.status }}</span></td>
              <td>
                <div class="action-btn-row">
                  <button
                    v-if="wo.recipeProjectId && wo.status !== 'RUNNING'"
                    class="btn btn-primary btn-xs"
                    :disabled="!canManageWo"
                    :title="!canManageWo ? '需要 PMC / ADMIN 排产管理权限' : '触发全线工位配方下发至 SCADA/PLC'"
                    @click="triggerDownrecipe(wo.woNo)"
                  >
                    <Send :size="11" /> 下发全线配方
                  </button>
                  <button
                    v-if="wo.status === 'CREATED' || wo.status === 'PAUSED'"
                    class="btn btn-success btn-xs"
                    :disabled="!canManageWo"
                    :title="!canManageWo ? '需要 PMC / ADMIN 排产管理权限' : undefined"
                    @click="changeStatus(wo.woNo, 'RELEASED')"
                  >
                    <Play :size="11" /> 下达开工
                  </button>
                  <button
                    v-if="wo.status === 'RUNNING'"
                    class="btn btn-subtle btn-xs"
                    :disabled="!canManageWo"
                    :title="!canManageWo ? '需要 PMC / ADMIN 排产管理权限' : undefined"
                    @click="changeStatus(wo.woNo, 'COMPLETED')"
                  >
                    <CheckCircle :size="11" /> 完工结束
                  </button>
                  <button
                    v-if="wo.status === 'RUNNING'"
                    class="btn btn-subtle btn-xs"
                    :disabled="!canManageWo"
                    :title="!canManageWo ? '需要 PMC / ADMIN 排产管理权限' : undefined"
                    @click="changeStatus(wo.woNo, 'PAUSED')"
                  >
                    <Pause :size="11" /> 暂停工单
                  </button>
                  <button
                    class="btn btn-subtle btn-xs"
                    :disabled="!canGenSn"
                    :title="!canGenSn ? '需要 OPERATOR / PMC / ADMIN 权限' : '为该工单批量生成 5 个单件流水 WIP SN'"
                    @click="generateSns(wo.woNo)"
                  >
                    <Tag :size="11" /> +5 SN
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- 结构化 SCADA 全线配方下发分布看板 (取代生硬的 JSON 块) -->
    <div v-if="downrecipeResult" class="panel scada-result-panel">
      <div class="panel-header">
        <div class="header-title">
          <Cpu :size="16" class="text-cyan" />
          <span>SCADA 全线工位配方参数分布看板</span>
          <span class="mono text-xs text-muted">({{ downrecipeResult.scadaEndpoint }})</span>
        </div>
        <div class="flex items-center gap-2">
          <span class="badge mono" :class="downrecipeResult.specSource === 'CUSTOMER_REMOTE_DB' ? 'badge-running' : 'badge-idle'">
            数据来源: {{ downrecipeResult.specSource }}
          </span>
          <button class="raw-toggle-btn" @click="showRawDownrecipe = !showRawDownrecipe">
            <Code2 :size="12" />
            <span>{{ showRawDownrecipe ? '收起 JSON' : '查看原始报文' }}</span>
            <component :is="showRawDownrecipe ? ChevronUp : ChevronDown" :size="12" />
          </button>
        </div>
      </div>

      <!-- 结构化工位配方卡片网格 -->
      <div class="sites-param-grid">
        <div
          v-for="site in downrecipeResult.sitesArray"
          :key="site.siteNum"
          class="site-param-card"
        >
          <div class="sp-header">
            <span class="mono font-bold text-cyan">{{ site.siteNum }}</span>
            <span class="badge badge-neutral mono">工序 #{{ site.processNum }}</span>
          </div>

          <div class="sp-body" v-if="site.parameters && site.parameters.length > 0">
            <div
              v-for="p in site.parameters"
              :key="p.id"
              class="sp-row"
            >
              <span class="sp-name">{{ p.parameterName }}:</span>
              <span class="sp-val mono font-bold text-cyan">
                {{ p.parameterValueDecimal ?? p.parameterValueNumber ?? p.parameterValueText }}
              </span>
              <span class="sp-unit text-muted">{{ p.unit }}</span>
            </div>
          </div>
          <div v-else class="sp-empty text-muted text-xs">
            该工位执行标准动作，无需特定尺寸配方
          </div>
        </div>
      </div>

      <!-- 折叠的原始 JSON -->
      <pre v-if="showRawDownrecipe" class="raw-json-block mono">{{ JSON.stringify(downrecipeResult.sitesArray, null, 2) }}</pre>
    </div>
  </div>
</template>

<style scoped>
.wo-container {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.create-panel, .list-panel, .scada-result-panel {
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
  gap: 10px;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.form-grid {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 14px;
  align-items: center;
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

.self-end {
  align-self: flex-end;
}

.table-wrap {
  overflow-x: auto;
}

.clickable-badge {
  cursor: pointer;
  transition: transform 0.15s;
}

.clickable-badge:hover {
  transform: scale(1.05);
}

.progress-container {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 100px;
}

.progress-track {
  width: 100%;
  height: 5px;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 999px;
  overflow: hidden;
}

.progress-bar {
  height: 100%;
  background: #10b981;
  border-radius: 999px;
  transition: width 0.3s ease;
}

.action-btn-row {
  display: flex;
  gap: 5px;
  flex-wrap: wrap;
}

.btn-xs {
  padding: 3px 8px;
  font-size: 11.5px;
}

/* SCADA 配方分布看板 */
.sites-param-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: 10px;
}

.site-param-card {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 10px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sp-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  border-bottom: 1px solid var(--border-subtle);
  padding-bottom: 6px;
}

.sp-body {
  display: flex;
  flex-direction: column;
  gap: 5px;
}

.sp-row {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
}

.sp-name {
  color: var(--text-secondary);
}

.sp-empty {
  padding: 6px 0;
}

.raw-toggle-btn {
  background: transparent;
  border: 1px solid var(--border-subtle);
  border-radius: 5px;
  padding: 3px 8px;
  color: var(--text-secondary);
  font-size: 11.5px;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 4px;
}

.raw-toggle-btn:hover {
  color: var(--text-primary);
  border-color: var(--border-strong);
}

.raw-json-block {
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 10px 14px;
  font-size: 11.5px;
  color: var(--accent-cyan);
  max-height: 220px;
  overflow: auto;
  margin: 0;
}

.text-cyan { color: var(--text-cyan); }
.text-running { color: var(--text-running); }
.text-alarm { color: var(--text-alarm); }
</style>
