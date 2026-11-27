<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import {
  ArrowRight,
  CheckCircle2,
  Database,
  GitBranch,
  Info,
  Layers,
  Plus,
  Save,
  ShieldCheck,
  Trash2,
  XCircle
} from 'lucide-vue-next'
import type {
  MesLine,
  MesRecipeProject,
  MesRecipeSpec,
  MesStation,
  ProductionRecipeBundle,
  SpecSyncResponse
} from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const { hasPermission } = useAuth()
const canEditRecipe = hasPermission('action:recipe:edit')

const props = defineProps<{
  stations: MesStation[]
  lines: MesLine[]
}>()

const emit = defineEmits<{
  (e: 'refresh'): void
}>()

const tier = ref<'production' | 'spec' | 'project'>('production')
const prodList = ref<ProductionRecipeBundle[]>([])
const specList = ref<MesRecipeSpec[]>([])
const projList = ref<MesRecipeProject[]>([])
const selectedProdId = ref<number | null>(null)
const specSyncData = ref<SpecSyncResponse | null>(null)
const tip = ref('')
const errTip = ref('')

// 新增 Production Recipe 表单
const prodForm = ref({
  recipeName: 'RP-STD-' + Math.floor(10 + Math.random() * 89),
  sleeveType: 'ZAX',
  stationCodes: ['030-0', '060-0', '080-0', '140-0', '160-0', '180-0', '200-0']
})

// 新增 Spec Recipe 表单
const specForm = ref({
  specName: 'SPEC-' + Math.floor(100 + Math.random() * 899),
  recipeProductionId: 1,
  specificationNum: '285',
  mandrelDiameter: 68.5,
  designMilestone: '1',
  mode: 'AUTO'
})

// 新增 Project Recipe 表单
const projForm = ref({
  projectName: 'PROJ-OEM-' + Math.floor(10 + Math.random() * 89),
  recipeSpecificationId: 1,
  projectReference: '7',
  sleeveLength: 142.5,
  isSiam: true
})

const sleeveStations = computed(() => props.stations.filter((s) => s.lineCode === 'LINE-SLV-03'))
const selectedBundle = computed(() => prodList.value.find((b) => b.recipe.id === selectedProdId.value) || prodList.value[0] || null)
const slvLine = computed(() => props.lines.find((l) => l.lineCode === 'LINE-SLV-03') || null)

async function loadAll() {
  const [p, s, pr] = await Promise.all([
    mesApi.listProductionRecipes(),
    mesApi.listSpecRecipes(),
    mesApi.listProjectRecipes()
  ])
  prodList.value = p
  specList.value = s
  projList.value = pr
  if (!selectedProdId.value && p.length > 0) {
    selectedProdId.value = p[0].recipe.id
  }
  if (p.length > 0 && !p.some((x) => x.recipe.id === specForm.value.recipeProductionId)) {
    specForm.value.recipeProductionId = p[0].recipe.id
  }
  if (s.length > 0) {
    if (!s.some((x) => x.id === projForm.value.recipeSpecificationId)) {
      projForm.value.recipeSpecificationId = s[0].id
    }
    await loadSpecParams(s[0].specificationNum)
  }
}

async function loadSpecParams(specNum: string) {
  errTip.value = ''
  try {
    specSyncData.value = await mesApi.getSpecSyncParams(specNum, 'LINE-SLV-03')
  } catch (e: any) {
    errTip.value = e.message
    specSyncData.value = null
  }
}

async function createProdRecipe() {
  errTip.value = ''
  tip.value = ''
  try {
    const created = await mesApi.saveProductionRecipe(prodForm.value)
    tip.value = `生产配方 [${created.recipeName}] 创建成功，请在右侧维护下一站工序号并触发工艺链校验！`
    selectedProdId.value = created.id
    prodForm.value.recipeName = 'RP-STD-' + Math.floor(10 + Math.random() * 89)
    await loadAll()
  } catch (e: any) {
    errTip.value = e.message
  }
}

async function saveSiteRow(siteId: number, nextProc: number | null, interval: number) {
  errTip.value = ''
  try {
    await mesApi.updateProductionSite(siteId, {
      nextProcessNum: nextProc || null,
      inspectionInterval: interval
    })
    tip.value = '站点流向已更新，已自动重置为【未校验】，请点击【工艺链校验】确认合法性'
    await loadAll()
  } catch (e: any) {
    errTip.value = e.message
  }
}

async function runChainCheck(prodId: number) {
  errTip.value = ''
  try {
    const res = await mesApi.checkProcessChain(prodId)
    if (res.passed) {
      tip.value = `工艺链校验通过：${res.message}`
    } else {
      errTip.value = `工艺链校验拦截：${res.message}`
    }
    await loadAll()
  } catch (e: any) {
    errTip.value = e.message
  }
}

async function createSpecRecipe() {
  errTip.value = ''
  try {
    const saved = await mesApi.saveSpecRecipe(specForm.value)
    tip.value = `规格配方已保存，规格号已自动4位补零为 [${saved.specificationNum}]`
    await loadAll()
  } catch (e: any) {
    errTip.value = e.message
  }
}

async function createProjRecipe() {
  errTip.value = ''
  try {
    const saved = await mesApi.saveProjectRecipe(projForm.value)
    tip.value = `项目配方已保存，参考号已自动2位补零为 [${saved.projectReference}]`
    await loadAll()
  } catch (e: any) {
    errTip.value = e.message
  }
}

async function removeRecipe(kind: 'prod' | 'spec' | 'proj', id: number) {
  errTip.value = ''
  tip.value = ''
  try {
    if (kind === 'prod') await mesApi.deleteProductionRecipe(id)
    if (kind === 'spec') await mesApi.deleteSpecRecipe(id)
    if (kind === 'proj') await mesApi.deleteProjectRecipe(id)
    tip.value = '配方删除成功'
    await loadAll()
  } catch (e: any) {
    errTip.value = e.message
  }
}

async function toggleDbMode(disconnected: boolean, fallback: boolean) {
  errTip.value = ''
  await mesApi.toggleCustomerDbMode('LINE-SLV-03', disconnected, fallback)
  emit('refresh')
  const firstSpec = specList.value[0]?.specificationNum || '2850'
  await loadSpecParams(firstSpec)
}

onMounted(loadAll)
</script>

<template>
  <div class="pyramid-container">
    <!-- 顶部配方金字塔逻辑拓扑图 (Visual Stepper & Reference Chain) -->
    <div class="panel pyramid-nav-panel">
      <div class="pyramid-stepper">
        <!-- 第 1 级 -->
        <button
          class="step-tab"
          :class="{ active: tier === 'production' }"
          @click="tier = 'production'"
        >
          <div class="tab-badge">Tier 1</div>
          <div class="tab-content">
            <div class="tab-title">
              <GitBranch :size="15" />
              <span>Production Recipe</span>
            </div>
            <div class="tab-desc">生产配方 · 站点工序流向 &amp; 5 大工艺约束校验</div>
          </div>
        </button>

        <div class="step-connector">
          <ArrowRight :size="16" />
        </div>

        <!-- 第 2 级 -->
        <button
          class="step-tab"
          :class="{ active: tier === 'spec' }"
          @click="tier = 'spec'"
        >
          <div class="tab-badge">Tier 2</div>
          <div class="tab-content">
            <div class="tab-title">
              <Database :size="15" />
              <span>Spec Recipe</span>
            </div>
            <div class="tab-desc">规格配方 · 芯轴尺寸 / 客户SPEC实时同步与降级</div>
          </div>
        </button>

        <div class="step-connector">
          <ArrowRight :size="16" />
        </div>

        <!-- 第 3 级 -->
        <button
          class="step-tab"
          :class="{ active: tier === 'project' }"
          @click="tier = 'project'"
        >
          <div class="tab-badge">Tier 3</div>
          <div class="tab-content">
            <div class="tab-title">
              <Layers :size="15" />
              <span>Project Recipe</span>
            </div>
            <div class="tab-desc">项目配方 · OEM 专属参考号、袖长与双胞胎件配置</div>
          </div>
        </button>
      </div>

      <div class="pyramid-hint">
        <Info :size="13" class="text-cyan" />
        <span>
          <strong>引用完整性保护：</strong>
          Production(工艺链) ◀── 引用 ── Spec(规格) ◀── 引用 ── Project(项目) ◀── 引用 ── Worksheet(排产工单)。被下游引用时严禁删除上层，保障生产工艺安全。
        </span>
      </div>
    </div>

    <!-- 成功与错误通知栏 -->
    <div v-if="!canEditRecipe" class="alert-box info">
      <Info :size="16" />
      <div><strong>只读浏览模式：</strong>当前角色无配方修改权限，增删改、工艺链校验及降级切换需 <strong>PE / QE / ADMIN</strong> 授权。</div>
    </div>
    <div v-if="tip" class="alert-box success">
      <CheckCircle2 :size="16" />
      <div>{{ tip }}</div>
    </div>
    <div v-if="errTip" class="alert-box error">
      <XCircle :size="16" />
      <div>{{ errTip }}</div>
    </div>

    <!-- ==================== Tier 1: Production Recipe ==================== -->
    <div v-if="tier === 'production'" class="tier-grid">
      <!-- 左侧：生产配方清单与创建 -->
      <div class="panel sub-panel">
        <div class="card-title">
          <div class="title-with-icon">
            <GitBranch :size="16" class="text-cyan" />
            <span>生产配方配置清单 (工艺路线基础)</span>
          </div>
          <span class="badge badge-neutral mono">{{ prodList.length }} 个配方</span>
        </div>

        <!-- 新增表单 -->
        <div class="inline-create-box">
          <div class="form-row">
            <div class="field-item" style="flex: 1.2">
              <span class="field-label">生产配方代号</span>
              <input v-model="prodForm.recipeName" class="input mono" placeholder="如 RP-STD-99" />
            </div>
            <div class="field-item" style="width: 140px">
              <span class="field-label">衬套袖型</span>
              <select v-model="prodForm.sleeveType" class="select">
                <option value="ZAX">ZAX (含挤出+缠绕)</option>
                <option value="STD">STD (标准袖套)</option>
              </select>
            </div>
            <button
              class="btn btn-primary self-end"
              :disabled="!canEditRecipe"
              :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : undefined"
              @click="createProdRecipe"
            >
              <Plus :size="14" /> 创建配方
            </button>
          </div>

          <!-- 站点多选框 -->
          <div class="field-item">
            <span class="field-label">包含车间工位 (勾选自动初始化工艺节点)</span>
            <div class="station-checkboxes">
              <label v-for="st in sleeveStations" :key="st.stationCode" class="station-chip">
                <input type="checkbox" :value="st.stationCode" v-model="prodForm.stationCodes" />
                <span class="mono font-bold">{{ st.stationCode }}</span>
                <span class="station-name">{{ st.stationName }}</span>
              </label>
            </div>
          </div>
        </div>

        <!-- 配方列表表格 -->
        <table class="data-table">
          <thead>
            <tr>
              <th>配方名称</th>
              <th>袖型</th>
              <th>工艺链校验状态</th>
              <th>工位数</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="b in prodList"
              :key="b.recipe.id"
              :class="{ 'row-active': selectedBundle?.recipe.id === b.recipe.id }"
              class="clickable-row"
              @click="selectedProdId = b.recipe.id"
            >
              <td class="mono font-bold text-cyan">{{ b.recipe.recipeName }}</td>
              <td><span class="badge badge-neutral mono">{{ b.recipe.sleeveType }}</span></td>
              <td>
                <span :class="b.recipe.processCheck === '1' ? 'badge badge-running' : 'badge badge-alarm'">
                  {{ b.recipe.processCheck === '1' ? '校验通过 (OK)' : '未校验/校验失败 (NG)' }}
                </span>
              </td>
              <td class="mono">{{ b.sites.length }} 站</td>
              <td>
                <button
                  class="btn btn-danger btn-xs"
                  :disabled="!canEditRecipe"
                  :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : '删除此生产配方'"
                  @click.stop="removeRecipe('prod', b.recipe.id)"
                >
                  <Trash2 :size="11" /> 删除
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 右侧：选中配方的工艺链明细与 5 大规则校验 -->
      <div class="panel sub-panel" v-if="selectedBundle">
        <div class="card-title justify-between">
          <div>
            <div class="title-with-icon">
              <ShieldCheck :size="16" class="text-running" />
              <span>工艺链路由明细 · {{ selectedBundle.recipe.recipeName }}</span>
            </div>
            <div class="text-xs text-secondary mt-1">
              状态信息: {{ selectedBundle.recipe.checkMessage || '待配置下一站工序号后执行校验' }}
            </div>
          </div>
          <button
            class="btn btn-success"
            :disabled="!canEditRecipe"
            :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : undefined"
            @click="runChainCheck(selectedBundle.recipe.id)"
          >
            <ShieldCheck :size="14" /> 执行工艺链 5 大规则校验
          </button>
        </div>

        <!-- 5 大规则快速提示条 -->
        <div class="rules-summary-bar">
          <div class="rule-chip"><span class="rule-idx">①</span> 首站工序必须为 1</div>
          <div class="rule-chip"><span class="rule-idx">②</span> 工序号严格递增</div>
          <div class="rule-chip"><span class="rule-idx">③</span> ZAX 须含 060-0与080-0</div>
          <div class="rule-chip"><span class="rule-idx">④</span> 140-0 清洗站须设抽检间隔</div>
          <div class="rule-chip"><span class="rule-idx">⑤</span> 200-0 脱模末站下站为空</div>
        </div>

        <!-- 站点工艺链配置表 -->
        <table class="data-table">
          <thead>
            <tr>
              <th>站点编号</th>
              <th>站点名称</th>
              <th>本工序号</th>
              <th>下一工序号</th>
              <th>抽检/清洗间隔 (次)</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="s in selectedBundle.sites" :key="s.id">
              <td class="mono font-bold">{{ s.siteNum }}</td>
              <td>{{ s.siteName }}</td>
              <td class="mono text-cyan font-bold">{{ s.processNum }}</td>
              <td>
                <input
                  v-model.number="s.nextProcessNum"
                  type="number"
                  class="input mono table-input"
                  placeholder="末站留空"
                />
              </td>
              <td>
                <div class="flex items-center gap-2">
                  <input
                    v-model.number="s.inspectionInterval"
                    type="number"
                    min="0"
                    class="input mono table-input"
                  />
                  <span class="text-xs text-muted">
                    {{ s.siteNum === '140-0' || s.siteNum === '145-0' ? '清洗门限' : '抽检门限' }}
                  </span>
                </div>
              </td>
              <td>
                <button
                  class="btn btn-subtle btn-xs"
                  :disabled="!canEditRecipe"
                  :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : '保存站位参数'"
                  @click="saveSiteRow(s.id, s.nextProcessNum, s.inspectionInterval)"
                >
                  <Save :size="12" /> 保存
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- ==================== Tier 2: Spec Recipe & Customer SPEC Fallback ==================== -->
    <div v-else-if="tier === 'spec'" class="tier-grid">
      <!-- 左侧：规格配方配置清单 -->
      <div class="panel sub-panel">
        <div class="card-title">
          <div class="title-with-icon">
            <Database :size="16" class="text-cyan" />
            <span>Spec Recipe 规格配方 (自动 4 位补零规范)</span>
          </div>
        </div>

        <!-- 新增 Spec 配方 -->
        <div class="inline-create-box">
          <div class="grid grid-cols-2 gap-2">
            <div class="field-item">
              <span class="field-label">规格配方名称</span>
              <input v-model="specForm.specName" class="input mono" placeholder="如 SPEC-310" />
            </div>
            <div class="field-item">
              <span class="field-label">绑定上层生产配方</span>
              <select v-model.number="specForm.recipeProductionId" class="select mono">
                <option v-for="b in prodList" :key="b.recipe.id" :value="b.recipe.id">
                  {{ b.recipe.recipeName }} ({{ b.recipe.sleeveType }})
                </option>
              </select>
            </div>
            <div class="field-item">
              <span class="field-label">4位规格号 (如输入 285 自动补为 2850)</span>
              <input v-model="specForm.specificationNum" class="input mono font-bold" placeholder="如 285" />
            </div>
            <div class="field-item">
              <span class="field-label">芯轴直径 (MandrelDiameter · mm)</span>
              <input v-model.number="specForm.mandrelDiameter" type="number" step="0.1" class="input mono" placeholder="如 68.5" />
            </div>
          </div>
          <div class="flex justify-between items-center mt-2">
            <div class="field-item" style="width: 140px">
              <span class="field-label">设计里程碑 (1位)</span>
              <input v-model="specForm.designMilestone" class="input mono" placeholder="如 1" />
            </div>
            <button
              class="btn btn-primary self-end"
              :disabled="!canEditRecipe"
              :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : undefined"
              @click="createSpecRecipe"
            >
              <Plus :size="14" /> 保存规格配方
            </button>
          </div>
        </div>

        <!-- 规格配方表格 -->
        <table class="data-table">
          <thead>
            <tr>
              <th>规格名称</th>
              <th>4位规格号</th>
              <th>芯轴直径</th>
              <th>里程碑</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="s in specList"
              :key="s.id"
              class="clickable-row"
              @click="loadSpecParams(s.specificationNum)"
            >
              <td class="mono font-bold text-cyan">{{ s.specName }}</td>
              <td class="mono font-bold">{{ s.specificationNum }}</td>
              <td class="mono">{{ s.mandrelDiameter }} mm</td>
              <td class="mono"><span class="badge badge-neutral mono">{{ s.designMilestone }}</span></td>
              <td>
                <button
                  class="btn btn-danger btn-xs"
                  :disabled="!canEditRecipe"
                  :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : '删除规格配方'"
                  @click.stop="removeRecipe('spec', s.id)"
                >
                  <Trash2 :size="11" /> 删除
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <!-- 右侧：客户 SPEC 参数与本地降级模拟 -->
      <div class="panel sub-panel">
        <div class="card-title justify-between">
          <div>
            <div class="title-with-icon">
              <Database :size="16" class="text-running" />
              <span>客户 SPEC 规格参数实时同步 &amp; 降级容灾</span>
            </div>
            <div class="text-xs text-secondary mt-1">
              当前数据源通道:
              <span class="badge mono" :class="specSyncData?.source === 'CUSTOMER_REMOTE_DB' ? 'badge-running' : 'badge-idle'">
                {{ specSyncData?.source === 'CUSTOMER_REMOTE_DB' ? '🟢 客户远程数据库在线' : '🟡 本地降级配方表 (Fallback 备用)' }}
              </span>
            </div>
          </div>

          <!-- 模拟断网与降级开关 -->
          <div class="flex gap-1.5 flex-wrap">
            <button
              class="btn btn-success btn-xs"
              :disabled="!canEditRecipe"
              :title="!canEditRecipe ? '需要 PE / QE / ADMIN 权限' : undefined"
              @click="toggleDbMode(false, true)"
            >
              在线客户库
            </button>
            <button
              class="btn btn-subtle btn-xs"
              :disabled="!canEditRecipe"
              :title="!canEditRecipe ? '需要 PE / QE / ADMIN 权限' : undefined"
              @click="toggleDbMode(true, true)"
            >
              模拟断联降级
            </button>
            <button
              class="btn btn-danger btn-xs"
              :disabled="!canEditRecipe"
              :title="!canEditRecipe ? '需要 PE / QE / ADMIN 权限' : undefined"
              @click="toggleDbMode(true, false)"
            >
              断网且禁降级(熔断)
            </button>
          </div>
        </div>

        <!-- 产线连接状态诊断条 -->
        <div class="db-status-bar" v-if="slvLine">
          <span>产线诊断:</span>
          <span class="mono">customerDbStatus={{ slvLine.customerDbStatus }}</span>
          <span>·</span>
          <span class="mono">localDbFallback={{ slvLine.localDbFallback ? 'ENABLED' : 'DISABLED' }}</span>
        </div>

        <!-- 参数与物料列表 -->
        <div v-if="specSyncData" class="spec-data-container">
          <table class="data-table">
            <thead>
              <tr>
                <th>工序</th>
                <th>参数/物料名称</th>
                <th>设定标准值</th>
                <th>单位</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="p in specSyncData.parameters" :key="p.id">
                <td class="mono font-bold">{{ p.processNumber }}</td>
                <td class="mono">{{ p.parameterName }}</td>
                <td class="mono font-bold text-cyan">
                  {{ p.parameterValueText ?? p.parameterValueDecimal ?? p.parameterValueNumber }}
                </td>
                <td class="text-muted">{{ p.unit || '-' }}</td>
              </tr>
              <tr v-for="m in specSyncData.materials" :key="'m' + m.id">
                <td class="mono font-bold">{{ m.processNumber }}</td>
                <td>原料牌号 (有效期 {{ m.shelfLifeInDays }} 天)</td>
                <td class="mono font-bold text-running">
                  {{ m.supplierMaterialNumber || m.internalMaterialNumber }}
                </td>
                <td class="text-muted">Batch</td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <!-- ==================== Tier 3: Project Recipe ==================== -->
    <div v-else class="panel sub-panel">
      <div class="card-title justify-between">
        <div class="title-with-icon">
          <Layers :size="16" class="text-cyan" />
          <span>Project Recipe 项目配方 (自动 2 位补零 &amp; 双胞胎件 IsSiam 配置)</span>
        </div>
        <span class="badge badge-neutral mono">{{ projList.length }} 个项目</span>
      </div>

      <!-- 新增项目配方 -->
      <div class="inline-create-box">
        <div class="form-row">
          <div class="field-item" style="flex: 1.2">
            <span class="field-label">项目配方名称</span>
            <input v-model="projForm.projectName" class="input mono" placeholder="如 PROJ-BMW-07" />
          </div>
          <div class="field-item" style="flex: 1.5">
            <span class="field-label">关联规格配方 (Tier 2)</span>
            <select v-model.number="projForm.recipeSpecificationId" class="select mono">
              <option v-for="s in specList" :key="s.id" :value="s.id">
                {{ s.specName }} (规格号 {{ s.specificationNum }})
              </option>
            </select>
          </div>
          <div class="field-item" style="width: 130px">
            <span class="field-label">2位参考号 (7->07)</span>
            <input v-model="projForm.projectReference" class="input mono font-bold" placeholder="如 7" />
          </div>
          <div class="field-item" style="width: 130px">
            <span class="field-label">衬套袖长 (mm)</span>
            <input v-model.number="projForm.sleeveLength" type="number" step="0.5" class="input mono" placeholder="如 142.5" />
          </div>
          <div class="field-item self-end mb-1">
            <label class="station-chip cursor-pointer">
              <input type="checkbox" v-model="projForm.isSiam" />
              <span class="font-bold">双胞胎件 (IsSiam)</span>
            </label>
          </div>
          <button
            class="btn btn-primary self-end"
            :disabled="!canEditRecipe"
            :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : undefined"
            @click="createProjRecipe"
          >
            <Plus :size="14" /> 保存项目配方
          </button>
        </div>
      </div>

      <!-- 项目配方表格 -->
      <table class="data-table">
        <thead>
          <tr>
            <th>ID</th>
            <th>项目配方名称</th>
            <th>关联规格配方</th>
            <th>项目参考号 (2位)</th>
            <th>设计袖长</th>
            <th>双胞胎配置 (IsSiam)</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="p in projList" :key="p.id">
            <td class="mono text-muted">#{{ p.id }}</td>
            <td class="mono font-bold text-cyan">{{ p.projectName }}</td>
            <td class="mono">Spec #{{ p.recipeSpecificationId }}</td>
            <td class="mono font-bold">{{ p.projectReference }}</td>
            <td class="mono">{{ p.sleeveLength }} mm</td>
            <td>
              <span :class="p.isSiam ? 'badge badge-cyan' : 'badge badge-neutral'">
                {{ p.isSiam ? '是 (双胞胎成对出产)' : '否 (单件流)' }}
              </span>
            </td>
            <td>
              <button
                class="btn btn-danger btn-xs"
                :disabled="!canEditRecipe"
                :title="!canEditRecipe ? '需要 PE / QE / ADMIN 配方编辑权限' : '删除项目配方'"
                @click="removeRecipe('proj', p.id)"
              >
                <Trash2 :size="11" /> 删除
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<style scoped>
.pyramid-container {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

/* 顶部金字塔导航面板 */
.pyramid-nav-panel {
  padding: 16px 20px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.pyramid-stepper {
  display: grid;
  grid-template-columns: 1fr auto 1fr auto 1fr;
  align-items: center;
  gap: 12px;
}

.step-tab {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 12px 16px;
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 12px;
  text-align: left;
  transition: all 0.2s ease;
}

.step-tab:hover {
  background: var(--bg-card-hover);
  border-color: var(--border-strong);
}

.step-tab.active {
  background: var(--bg-card);
  border-color: var(--accent-cyan);
  box-shadow: var(--shadow-card);
}

.tab-badge {
  font-size: 11px;
  font-weight: 700;
  font-family: var(--font-mono);
  background: var(--bg-elevated);
  color: var(--text-secondary);
  padding: 4px 8px;
  border-radius: 6px;
  border: 1px solid var(--border-subtle);
}

.step-tab.active .tab-badge {
  color: var(--accent-cyan);
  border-color: var(--border-accent);
  background: var(--accent-cyan-subtle);
}

.tab-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--text-primary);
}

.step-tab.active .tab-title {
  color: var(--text-cyan);
}

.tab-desc {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 3px;
  line-height: 1.4;
}

.step-connector {
  color: var(--text-dim);
  display: flex;
  align-items: center;
  justify-content: center;
}

.pyramid-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-secondary);
  background: rgba(56, 189, 248, 0.05);
  border: 1px solid rgba(56, 189, 248, 0.15);
  border-radius: 8px;
  padding: 8px 12px;
}

/* 子面板 */
.tier-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.15fr);
  gap: 16px;
  align-items: start;
  width: 100%;
  max-width: 100%;
  min-width: 0;
}

.sub-panel {
  padding: 18px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.card-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
}

.title-with-icon {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

/* 表单卡片 */
.inline-create-box {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 12px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.form-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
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

.station-checkboxes {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 2px;
}

.station-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  background: var(--bg-surface);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 4px 8px;
  font-size: 11.5px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.15s;
}

.station-chip:hover {
  border-color: var(--border-strong);
  color: var(--text-primary);
}

.station-name {
  color: var(--text-muted);
}

/* 5大规则快速提示条 */
.rules-summary-bar {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 6px 10px;
}

.rule-chip {
  font-size: 11px;
  color: var(--text-secondary);
  display: flex;
  align-items: center;
  gap: 4px;
}

.rule-idx {
  color: var(--accent-cyan);
  font-weight: 700;
}

.db-status-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 11.5px;
  color: var(--text-muted);
  background: var(--bg-subpanel-light);
  padding: 6px 10px;
  border-radius: 6px;
}

.table-input {
  width: 80px;
  padding: 4px 6px;
  font-size: 12px;
}

.btn-xs {
  padding: 3px 8px;
  font-size: 11.5px;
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

.text-cyan { color: var(--text-cyan); }
.text-running { color: var(--text-running); }

@media (max-width: 1060px) {
  .pyramid-stepper {
    grid-template-columns: 1fr;
  }
  .step-connector {
    transform: rotate(90deg);
  }
  .tier-grid {
    grid-template-columns: 1fr;
  }
}
</style>
