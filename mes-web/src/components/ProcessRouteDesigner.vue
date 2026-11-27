<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { Graph } from '@antv/x6'
import {
  Activity,
  AlertTriangle,
  ArrowRight,
  Box,
  Cpu,
  Eye,
  Flame,
  GitFork,
  Maximize2,
  Play,
  Plus,
  Radio,
  RotateCcw,
  RotateCw,
  Save,
  Search,
  ShieldCheck,
  Trash2,
  Workflow,
  Zap,
  ZoomIn,
  ZoomOut
} from 'lucide-vue-next'
import type { MesProcessRoute, MesStation } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const { hasPermission } = useAuth()
const canEditRoute = hasPermission('action:route:edit')

const props = defineProps<{
  stations: MesStation[]
}>()

const canvasWrapperRef = ref<HTMLDivElement | null>(null)
const containerRef = ref<HTMLDivElement | null>(null)
let graph: Graph | null = null

const routes = ref<MesProcessRoute[]>([])
const activeRouteCode = ref('RT-ECU-V1')
const routeName = ref('车载ECU主板标准工艺路线')
const productCode = ref('PRD-ECU-2026')
const compiledSequence = ref('')
const feedback = ref('')
const saving = ref(false)
const selectedNodeId = ref<string | null>(null)
const selectedStationCode = ref<string | null>(null)
const zoomLevel = ref(1)
const ribbonScale = ref(1)
const ribbonUnscaledW = ref(0)
const autoFitMode = ref(true)
const autoRibbonFit = ref(true)
const ribbonScrollRef = ref<HTMLDivElement | null>(null)
const ribbonContentRef = ref<HTMLDivElement | null>(null)
let resizeObserver: ResizeObserver | null = null
let fitDebounceTimer: ReturnType<typeof setTimeout> | null = null
let isProgrammaticScale = false
let lastCanvasW = 0
let lastCanvasH = 0

// 解析 DAG 拓扑编译流向为可视步骤模块
const sequenceNodes = computed(() => {
  if (!compiledSequence.value) return []
  return compiledSequence.value.split(',').filter(Boolean).map((code, index) => {
    const st = props.stations.find((s) => s.stationCode === code)
    return {
      index: index + 1,
      code,
      name: st?.stationName || code,
      badge: st ? getStationTypeBadge(st) : { label: '工序', icon: Workflow, color: '#38bdf8', bg: 'rgba(56, 189, 248, 0.12)' }
    }
  })
})

const ribbonTrackStyle = computed(() => {
  const style: Record<string, string> = {
    transform: `scale(${ribbonScale.value})`,
    transformOrigin: 'left center'
  }
  if (ribbonScale.value < 1 && ribbonUnscaledW.value > 0) {
    style.marginRight = `-${Math.floor(ribbonUnscaledW.value * (1 - ribbonScale.value))}px`
  }
  return style
})

function zoomRibbonIn() {
  autoRibbonFit.value = false
  ribbonScale.value = Math.min(1.4, Number((ribbonScale.value + 0.1).toFixed(2)))
}

function zoomRibbonOut() {
  autoRibbonFit.value = false
  ribbonScale.value = Math.max(0.4, Number((ribbonScale.value - 0.1).toFixed(2)))
}

function setRibbonScale(scale: number) {
  autoRibbonFit.value = false
  ribbonScale.value = scale
}

function fitRibbonToView() {
  autoRibbonFit.value = true
  if (!ribbonScrollRef.value || !ribbonContentRef.value) return
  const containerW = ribbonScrollRef.value.clientWidth - 16
  const contentW = ribbonContentRef.value.scrollWidth
  ribbonUnscaledW.value = contentW
  if (contentW > 0 && containerW > 0) {
    const scale = Math.min(1, Math.max(0.35, Number((containerW / contentW).toFixed(2))))
    ribbonScale.value = scale
  }
}

function zoomIn() {
  if (!graph) return
  autoFitMode.value = false
  isProgrammaticScale = true
  try {
    graph.zoom(0.15)
    zoomLevel.value = Number(graph.zoom().toFixed(2))
  } finally {
    isProgrammaticScale = false
  }
}

function zoomOut() {
  if (!graph) return
  autoFitMode.value = false
  isProgrammaticScale = true
  try {
    graph.zoom(-0.15)
    zoomLevel.value = Number(graph.zoom().toFixed(2))
  } finally {
    isProgrammaticScale = false
  }
}

function zoomToFit() {
  if (!graph) return
  autoFitMode.value = true
  const nodes = graph.getNodes()
  if (nodes.length === 0) return
  isProgrammaticScale = true
  try {
    graph.zoomToFit({ padding: 36, maxScale: 1 })
    graph.centerContent()
    zoomLevel.value = Number(graph.zoom().toFixed(2))
  } finally {
    isProgrammaticScale = false
  }
}

function resetZoom() {
  if (!graph) return
  autoFitMode.value = false
  isProgrammaticScale = true
  try {
    graph.zoomTo(1)
    graph.centerContent()
    zoomLevel.value = 1
  } finally {
    isProgrammaticScale = false
  }
}

function syncGraphSize() {
  if (!canvasWrapperRef.value || !graph) return
  const w = Math.floor(canvasWrapperRef.value.clientWidth)
  const h = Math.floor(canvasWrapperRef.value.clientHeight)
  if (w > 50 && h > 50 && (Math.abs(w - lastCanvasW) > 1 || Math.abs(h - lastCanvasH) > 1)) {
    lastCanvasW = w
    lastCanvasH = h
    graph.resize(w, h)
    if (fitDebounceTimer) clearTimeout(fitDebounceTimer)
    fitDebounceTimer = setTimeout(() => {
      if (!graph) return
      if (autoFitMode.value) {
        zoomToFit()
      } else {
        graph.centerContent()
      }
    }, 90)
  }
}

function focusStation(code: string) {
  if (!graph) return
  selectedStationCode.value = code
  const node = graph.getNodes().find((n) => n.getData()?.stationCode === code)
  if (node) {
    selectedNodeId.value = node.id
    graph.centerCell(node)
    // 视觉脉冲高亮定位
    node.attr('body/strokeWidth', 3)
    setTimeout(() => {
      node.attr('body/strokeWidth', 1.8)
    }, 700)
  }
}

// 节点库搜索与筛选
const searchQuery = ref('')
const selectedLineFilter = ref<'ALL' | 'SLV' | 'SMT'>('ALL')

const filteredStations = computed(() => {
  return props.stations.filter((st) => {
    // 产线分类过滤
    if (selectedLineFilter.value === 'SLV' && st.lineCode !== 'LINE-SLV-03') return false
    if (selectedLineFilter.value === 'SMT' && st.lineCode === 'LINE-SLV-03') return false
    // 关键字搜索
    if (searchQuery.value.trim()) {
      const q = searchQuery.value.trim().toLowerCase()
      const codeMatch = st.stationCode.toLowerCase().includes(q)
      const nameMatch = st.stationName.toLowerCase().includes(q)
      const typeMatch = (st.stationType || '').toLowerCase().includes(q)
      return codeMatch || nameMatch || typeMatch
    }
    return true
  })
})

function getStationTypeBadge(st: MesStation) {
  switch (st.stationType) {
    case 'EXT':
      return { label: '挤出成型', icon: Flame, color: '#f59e0b', bg: 'rgba(245, 158, 11, 0.12)' }
    case 'COR':
      return { label: '帘线缠绕', icon: RotateCw, color: '#38bdf8', bg: 'rgba(56, 189, 248, 0.12)' }
    case 'LOADER':
      return { label: '首站打码', icon: Play, color: '#10b981', bg: 'rgba(16, 185, 129, 0.12)' }
    case 'CLEAN':
      return { label: '清洗抽检', icon: ShieldCheck, color: '#06b6d4', bg: 'rgba(6, 182, 212, 0.12)' }
    case 'EOL':
      return { label: '力学测试', icon: Activity, color: '#818cf8', bg: 'rgba(129, 140, 248, 0.12)' }
    case 'CON':
      return { label: '锥形加热', icon: Flame, color: '#f97316', bg: 'rgba(249, 115, 22, 0.12)' }
    case 'SI':
      return { label: '在线监测', icon: Radio, color: '#a855f7', bg: 'rgba(168, 85, 247, 0.12)' }
    case 'NOK':
      return { label: '不良分选', icon: AlertTriangle, color: '#f43f5e', bg: 'rgba(244, 63, 94, 0.12)' }
    case 'PACK':
      return { label: '脱模完工', icon: Box, color: '#10b981', bg: 'rgba(16, 185, 129, 0.12)' }
    case 'SMT':
      return { label: '高速贴片', icon: Cpu, color: '#38bdf8', bg: 'rgba(56, 189, 248, 0.12)' }
    case 'AOI':
      return { label: '3D光学', icon: Eye, color: '#c084fc', bg: 'rgba(192, 132, 252, 0.12)' }
    case 'ICT':
      return { label: 'ICT电测', icon: Zap, color: '#fbbf24', bg: 'rgba(251, 191, 36, 0.12)' }
    case 'AGING':
      return { label: '高温老化', icon: Flame, color: '#fb923c', bg: 'rgba(251, 146, 60, 0.12)' }
    default:
      return { label: st.stationType || '标准工位', icon: Workflow, color: '#94a3b8', bg: 'rgba(148, 163, 184, 0.12)' }
  }
}

function initGraph() {
  if (!containerRef.value || !canvasWrapperRef.value) return
  const initW = canvasWrapperRef.value.clientWidth || 800
  const initH = canvasWrapperRef.value.clientHeight || 480
  lastCanvasW = initW
  lastCanvasH = initH
  const isLight = document.documentElement.getAttribute('data-theme') === 'light'

  graph = new Graph({
    container: containerRef.value,
    width: initW,
    height: initH,
    autoResize: false,
    background: { color: isLight ? '#f8fafc' : '#090e17' },
    grid: { visible: true, type: 'dot', size: 16, args: { color: isLight ? 'rgba(100, 116, 139, 0.22)' : 'rgba(148, 163, 184, 0.1)', thickness: 1 } },
    panning: true,
    mousewheel: { enabled: true, modifiers: ['ctrl'] },
    connecting: {
      router: 'manhattan',
      connector: { name: 'rounded', args: { radius: 8 } },
      allowBlank: false,
      allowLoop: false,
      allowMulti: false,
      snap: true,
      createEdge() {
        const isL = document.documentElement.getAttribute('data-theme') === 'light'
        return graph!.createEdge({
          attrs: {
            line: {
              stroke: isL ? '#0284c7' : '#38bdf8',
              strokeWidth: 2,
              targetMarker: { name: 'block', width: 9, height: 6 }
            }
          }
        })
      }
    }
  })

  // 监听外层响应式包裹容器与流向轨道容器的尺寸变化，实现内容区缩放时自动同步画布尺寸与视口自适应
  resizeObserver = new ResizeObserver((entries) => {
    for (const entry of entries) {
      if (entry.target === canvasWrapperRef.value) {
        syncGraphSize()
      } else if (entry.target === ribbonScrollRef.value) {
        if (ribbonContentRef.value) {
          ribbonUnscaledW.value = ribbonContentRef.value.scrollWidth
        }
        if (autoRibbonFit.value) {
          fitRibbonToView()
        }
      }
    }
  })
  resizeObserver.observe(canvasWrapperRef.value)
  if (ribbonScrollRef.value) {
    resizeObserver.observe(ribbonScrollRef.value)
  }

  graph.on('node:click', ({ node }) => {
    selectedNodeId.value = node.id
    selectedStationCode.value = node.getData()?.stationCode || null
  })
  graph.on('blank:click', () => {
    selectedNodeId.value = null
    selectedStationCode.value = null
  })
  graph.on('scale', ({ sx }) => {
    zoomLevel.value = Number(sx.toFixed(2))
    if (!isProgrammaticScale) {
      autoFitMode.value = false
    }
  })
  graph.on('cell:changed', () => updateCompiledSequence())
  graph.on('edge:connected', () => updateCompiledSequence())
  graph.on('node:removed', () => updateCompiledSequence())
  graph.on('edge:removed', () => updateCompiledSequence())
}

function makePorts() {
  const isLight = document.documentElement.getAttribute('data-theme') === 'light'
  const portFill = isLight ? '#ffffff' : '#0f172a'
  return {
    groups: {
      in: {
        position: 'left',
        attrs: {
          circle: { r: 5, magnet: true, stroke: '#38bdf8', strokeWidth: 1.5, fill: portFill }
        }
      },
      out: {
        position: 'right',
        attrs: {
          circle: { r: 5, magnet: true, stroke: '#10b981', strokeWidth: 1.5, fill: portFill }
        }
      }
    },
    items: [
      { id: 'port-in', group: 'in' },
      { id: 'port-out', group: 'out' }
    ]
  }
}

function addStationNode(st: MesStation) {
  if (!graph) return
  const count = graph.getNodes().length
  const badgeInfo = getStationTypeBadge(st)
  const isLight = document.documentElement.getAttribute('data-theme') === 'light'

  graph.addNode({
    shape: 'rect',
    x: 60 + (count % 4) * 190,
    y: 80 + Math.floor(count / 4) * 120,
    width: 154,
    height: 64,
    data: { stationCode: st.stationCode, stationType: st.stationType },
    ports: makePorts(),
    attrs: {
      body: {
        fill: isLight ? '#ffffff' : '#131c2e',
        stroke: badgeInfo.color || '#38bdf8',
        strokeWidth: 1.8,
        rx: 8,
        ry: 8
      },
      label: {
        text: `${st.stationCode} ${st.processNum ? '#' + st.processNum : ''}\n${st.stationName}`,
        fill: isLight ? '#0f172a' : '#f1f5f9',
        fontSize: 11.5,
        fontFamily: 'monospace'
      }
    }
  })
  updateCompiledSequence()
}

function loadRouteIntoCanvas(route: MesProcessRoute) {
  if (!graph) return
  activeRouteCode.value = route.routeCode
  routeName.value = route.routeName
  productCode.value = route.productCode
  graph.clearCells()

  try {
    const parsed = JSON.parse(route.graphJson)
    if (Array.isArray(parsed.cells)) {
      const nodes = parsed.cells.filter((c: any) => c.shape !== 'edge')
      const edges = parsed.cells.filter((c: any) => c.shape === 'edge')

      nodes.forEach((n: any) => {
        const matchedSt = props.stations.find((s) => s.stationCode === n.data?.stationCode)
        const badgeInfo = matchedSt ? getStationTypeBadge(matchedSt) : { color: '#38bdf8' }
        const isLight = document.documentElement.getAttribute('data-theme') === 'light'

        graph!.addNode({
          id: n.id,
          shape: 'rect',
          x: n.x ?? 80,
          y: n.y ?? 100,
          width: n.width ?? 154,
          height: n.height ?? 64,
          data: n.data,
          ports: makePorts(),
          attrs: {
            body: { fill: isLight ? '#ffffff' : '#131c2e', stroke: badgeInfo.color, strokeWidth: 1.8, rx: 8, ry: 8 },
            label: {
              text: n.attrs?.label?.text || n.data?.stationCode || 'Station',
              fill: isLight ? '#0f172a' : '#f1f5f9',
              fontSize: 11.5,
              fontFamily: 'monospace'
            }
          }
        })
      })

      edges.forEach((e: any) => {
        const srcId = typeof e.source === 'string' ? e.source : e.source?.cell
        const tgtId = typeof e.target === 'string' ? e.target : e.target?.cell
        if (srcId && tgtId) {
          const isL = document.documentElement.getAttribute('data-theme') === 'light'
          graph!.addEdge({
            id: e.id,
            source: { cell: srcId, port: 'port-out' },
            target: { cell: tgtId, port: 'port-in' },
            router: 'manhattan',
            connector: { name: 'rounded', args: { radius: 8 } },
            attrs: {
              line: {
                stroke: isL ? '#0284c7' : '#38bdf8',
                strokeWidth: 2,
                targetMarker: { name: 'block', width: 9, height: 6 }
              }
            }
          })
        }
      })
    }
  } catch {
    feedback.value = '画布 JSON 解析失败'
  }
  updateCompiledSequence()
  autoFitMode.value = true
  autoRibbonFit.value = true
  setTimeout(() => {
    syncGraphSize()
    zoomToFit()
    fitRibbonToView()
  }, 120)
}

/** 拓扑排序将 AntV X6 有向无环图编译为 MES 状态机线性工位序列 */
function updateCompiledSequence() {
  if (!graph) return
  const nodes = graph.getNodes()
  const edges = graph.getEdges()
  if (nodes.length === 0) {
    compiledSequence.value = ''
    return
  }

  const inDegree = new Map<string, number>()
  const adj = new Map<string, string[]>()
  const codeMap = new Map<string, string>()

  nodes.forEach((n) => {
    inDegree.set(n.id, 0)
    adj.set(n.id, [])
    codeMap.set(n.id, n.getData()?.stationCode || n.id)
  })

  edges.forEach((e) => {
    const src = e.getSourceCellId()
    const tgt = e.getTargetCellId()
    if (src && tgt && adj.has(src) && inDegree.has(tgt)) {
      adj.get(src)!.push(tgt)
      inDegree.set(tgt, (inDegree.get(tgt) || 0) + 1)
    }
  })

  const queue: string[] = []
  inDegree.forEach((deg, id) => {
    if (deg === 0) queue.push(id)
  })

  const ordered: string[] = []
  while (queue.length > 0) {
    const cur = queue.shift()!
    ordered.push(codeMap.get(cur)!)
    for (const nxt of adj.get(cur) || []) {
      const nextDeg = (inDegree.get(nxt) || 1) - 1
      inDegree.set(nxt, nextDeg)
      if (nextDeg === 0) queue.push(nxt)
    }
  }

  compiledSequence.value = ordered.join(',')
  nextTick(() => {
    if (ribbonContentRef.value) {
      ribbonUnscaledW.value = ribbonContentRef.value.scrollWidth
    }
    if (autoRibbonFit.value) {
      fitRibbonToView()
    }
  })
}

function removeSelected() {
  if (!graph) return
  if (selectedNodeId.value && graph.hasCell(selectedNodeId.value)) {
    graph.removeNode(selectedNodeId.value)
    selectedNodeId.value = null
    updateCompiledSequence()
  } else {
    const nodes = graph.getNodes()
    if (nodes.length > 0) {
      graph.removeNode(nodes[nodes.length - 1])
      updateCompiledSequence()
    }
  }
}

async function saveRoute() {
  if (!graph) return
  updateCompiledSequence()
  if (!compiledSequence.value) {
    feedback.value = '请至少添加一个工位节点'
    return
  }
  saving.value = true
  feedback.value = ''
  try {
    const graphJson = JSON.stringify(graph.toJSON())
    await mesApi.saveRoute({
      routeCode: activeRouteCode.value,
      routeName: routeName.value,
      productCode: productCode.value,
      version: 'V1.0',
      graphJson,
      stationSequence: compiledSequence.value
    })
    feedback.value = `工艺路线已保存！DAG 编译序列: ${compiledSequence.value}`
    routes.value = await mesApi.listRoutes()
  } catch (err: any) {
    feedback.value = err.message
  } finally {
    saving.value = false
  }
}

function handleThemeChange(e: any) {
  const isL = (e.detail?.theme || document.documentElement.getAttribute('data-theme')) === 'light'
  if (!graph) return
  graph.drawBackground({ color: isL ? '#f8fafc' : '#090e17' })
  graph.drawGrid({
    type: 'dot',
    args: { color: isL ? 'rgba(100, 116, 139, 0.22)' : 'rgba(148, 163, 184, 0.1)', thickness: 1 }
  })
  graph.getNodes().forEach((node) => {
    node.attr('body/fill', isL ? '#ffffff' : '#131c2e')
    node.attr('label/fill', isL ? '#0f172a' : '#f1f5f9')
  })
  graph.getEdges().forEach((edge) => {
    edge.attr('line/stroke', isL ? '#0284c7' : '#38bdf8')
  })
}

onMounted(async () => {
  initGraph()
  window.addEventListener('resize', syncGraphSize)
  window.addEventListener('mes-theme-changed', handleThemeChange)
  routes.value = await mesApi.listRoutes()
  if (routes.value.length > 0) {
    loadRouteIntoCanvas(routes.value[0])
  }
})

onBeforeUnmount(() => {
  if (fitDebounceTimer) clearTimeout(fitDebounceTimer)
  window.removeEventListener('resize', syncGraphSize)
  window.removeEventListener('mes-theme-changed', handleThemeChange)
  resizeObserver?.disconnect()
  graph?.dispose()
})
</script>

<template>
  <div class="route-layout">
    <!-- ==================== 左侧：现代化工位节点资产库 (Palette) ==================== -->
    <div class="panel palette-panel">
      <!-- 节点库头部 -->
      <div class="palette-header">
        <div class="header-title">
          <Workflow :size="15" class="text-cyan" />
          <span>工位资产库</span>
          <span class="badge badge-neutral mono">{{ filteredStations.length }} 站</span>
        </div>
      </div>

      <!-- 搜索与筛选控制栏 -->
      <div class="palette-controls">
        <div class="search-box">
          <Search :size="13" class="search-icon" />
          <input
            v-model="searchQuery"
            class="input search-input"
            placeholder="搜索工位代码 / 名称 / 类型..."
          />
        </div>

        <!-- 产线筛选药丸按钮 -->
        <div class="filter-pills">
          <button
            class="filter-pill"
            :class="{ active: selectedLineFilter === 'ALL' }"
            @click="selectedLineFilter = 'ALL'"
          >
            全部
          </button>
          <button
            class="filter-pill"
            :class="{ active: selectedLineFilter === 'SLV' }"
            @click="selectedLineFilter = 'SLV'"
          >
            衬套线
          </button>
          <button
            class="filter-pill"
            :class="{ active: selectedLineFilter === 'SMT' }"
            @click="selectedLineFilter = 'SMT'"
          >
            SMT/装配
          </button>
        </div>
      </div>

      <!-- 工位卡片列表 (Industrial Component Stencil Cards) -->
      <div class="palette-list">
        <div v-if="filteredStations.length === 0" class="empty-stations text-xs text-muted">
          未检索到符合条件的工位节点
        </div>

        <div
          v-for="st in filteredStations"
          :key="st.stationCode"
          class="stencil-card"
          :style="{ opacity: canEditRoute ? 1 : 0.72, cursor: canEditRoute ? 'pointer' : 'not-allowed' }"
          @click="canEditRoute && addStationNode(st)"
          :title="canEditRoute ? '点击将该工位节点添加到右侧 X6 画布中' : '当前角色只读预览，工艺编辑需 PE / ADMIN 权限'"
        >
          <!-- 左侧工艺类别色彩条 -->
          <div class="stencil-stripe" :style="{ backgroundColor: getStationTypeBadge(st).color }"></div>

          <!-- 卡片主要内容 -->
          <div class="stencil-body">
            <!-- 头部：代码 + 工序号 + 类别徽章 -->
            <div class="sb-top">
              <div class="code-wrap">
                <span class="st-code mono">{{ st.stationCode }}</span>
                <span class="st-step mono" v-if="st.processNum">#{{ st.processNum }}</span>
              </div>
              <span
                class="st-type-chip"
                :style="{
                  color: getStationTypeBadge(st).color,
                  backgroundColor: getStationTypeBadge(st).bg
                }"
              >
                <component :is="getStationTypeBadge(st).icon" :size="10" />
                <span>{{ getStationTypeBadge(st).label }}</span>
              </span>
            </div>

            <!-- 工位中文名称 -->
            <div class="sb-name">
              {{ st.stationName }}
            </div>

            <!-- 底部协议与操作提示 -->
            <div class="sb-footer">
              <div class="meta-tags">
                <span class="tag-protocol mono">{{ st.protocolType }}</span>
                <span class="tag-line mono">{{ st.lineCode === 'LINE-SLV-03' ? 'SLV-03' : 'SMT/ASM' }}</span>
              </div>
              <div class="add-action-pill">
                <Plus :size="11" />
                <span>{{ canEditRoute ? '添加' : '只读' }}</span>
              </div>
            </div>
          </div>
        </div>
      </div>

      <!-- 底部拖拽/连线操作提示 -->
      <div class="palette-hint">
        <span class="hint-bullet">●</span>
        <span>点击卡片添加至画布；从节点右侧绿色桩拉线至目标节点左侧蓝色桩建立工艺流向。</span>
      </div>
    </div>

    <!-- ==================== 右侧：AntV X6 设计器与编译栏 ==================== -->
    <div class="panel designer-panel">
      <div class="toolbar">
        <div class="toolbar-fields">
          <div class="field-item">
            <span class="field-label">工艺编码 (RouteCode)</span>
            <input v-model="activeRouteCode" class="input mono font-bold" style="width:130px" placeholder="工艺编码" />
          </div>
          <div class="field-item">
            <span class="field-label">工艺名称</span>
            <input v-model="routeName" class="input" style="width:200px" placeholder="工艺名称" />
          </div>
          <div class="field-item">
            <span class="field-label">适用产品物料</span>
            <input v-model="productCode" class="input mono" style="width:130px" placeholder="产品编码" />
          </div>
        </div>

        <div class="toolbar-actions">
          <button
            class="btn btn-subtle"
            :disabled="!canEditRoute"
            :title="!canEditRoute ? '仅 PE / ADMIN 可修改工艺路线' : undefined"
            @click="removeSelected"
          >
            <Trash2 :size="13" /> 删除选中节点
          </button>
          <button
            class="btn btn-primary"
            :disabled="saving || !canEditRoute"
            :title="!canEditRoute ? '仅 PE / ADMIN 可发布保存工艺路线' : undefined"
            @click="saveRoute"
          >
            <Save :size="13" /> {{ saving ? '保存中...' : '编译 DAG 并保存' }}
          </button>
        </div>
      </div>

      <!-- ==================== DAG 拓扑编译流向模块与缩放控制 ==================== -->
      <div class="dag-sequence-card">
        <!-- 顶部操作条：标题、工序统计、模块流向缩放与画布缩放 -->
        <div class="dag-header-row">
          <div class="dag-title-group">
            <GitFork :size="15" class="text-running" />
            <span class="dag-title">DAG 拓扑编译流向</span>
            <span v-if="sequenceNodes.length > 0" class="badge badge-success mono">
              {{ sequenceNodes.length }} 站连续流
            </span>
            <span v-else class="badge badge-neutral mono">未生成工序流</span>
            <span v-if="feedback" class="feedback-text">{{ feedback }}</span>
          </div>

          <!-- 右侧：模块缩放 + 画布视角控制组 -->
          <div class="dag-scale-tools">
            <!-- 流向模块缩放栏 -->
            <div class="scale-group">
              <span class="scale-label">模块流向:</span>
              <button class="scale-btn" title="缩小流向模块" @click="zoomRibbonOut">
                <ZoomOut :size="12" />
              </button>
              <span class="scale-indicator mono">{{ Math.round(ribbonScale * 100) }}%</span>
              <button class="scale-btn" title="放大流向模块" @click="zoomRibbonIn">
                <ZoomIn :size="12" />
              </button>
              <button
                class="scale-btn scale-preset-btn"
                :class="{ active: ribbonScale === 0.75 }"
                title="75% 紧凑布局"
                @click="setRibbonScale(0.75)"
              >
                紧凑
              </button>
              <button
                class="scale-btn scale-preset-btn"
                :class="{ active: ribbonScale === 1 }"
                title="100% 原始大小"
                @click="setRibbonScale(1)"
              >
                1:1
              </button>
              <button
                class="scale-btn scale-fit-btn"
                title="自适应缩放以完整看全所有模块流向"
                @click="fitRibbonToView"
              >
                <Maximize2 :size="12" />
                <span>看全流向</span>
              </button>
            </div>

            <div class="tools-divider"></div>

            <!-- 画布视图控制 -->
            <div class="scale-group">
              <span class="scale-label">画布:</span>
              <button class="scale-btn scale-fit-btn" title="画布自适应全显所有工位 (Fit Content)" @click="zoomToFit">
                <Maximize2 :size="12" />
                <span>全显</span>
              </button>
              <button class="scale-btn" title="缩小画布" @click="zoomOut">
                <ZoomOut :size="12" />
              </button>
              <span class="scale-indicator mono">{{ Math.round(zoomLevel * 100) }}%</span>
              <button class="scale-btn" title="放大画布" @click="zoomIn">
                <ZoomIn :size="12" />
              </button>
              <button class="scale-btn" title="重置画布 100%" @click="resetZoom">
                <RotateCcw :size="12" />
              </button>
            </div>
          </div>
        </div>

        <!-- 下方：可缩放的 DAG 拓扑模块流向轨道 -->
        <div ref="ribbonScrollRef" class="dag-track-viewport">
          <div
            v-if="sequenceNodes.length > 0"
            ref="ribbonContentRef"
            class="dag-track-content"
            :style="ribbonTrackStyle"
          >
            <template v-for="(node, idx) in sequenceNodes" :key="node.code">
              <!-- 单个工艺步骤卡片 -->
              <div
                class="dag-step-chip"
                :class="{ 'chip-selected': selectedStationCode === node.code }"
                :style="{ borderColor: node.badge.color }"
                @click="focusStation(node.code)"
                :title="`第 ${node.index} 站: [${node.code}] ${node.name} (点击在画布定位居中)`"
              >
                <!-- 序号圆标 -->
                <span class="step-num-badge" :style="{ backgroundColor: node.badge.bg, color: node.badge.color }">
                  {{ node.index }}
                </span>

                <div class="step-info">
                  <div class="step-header">
                    <span class="step-code mono">{{ node.code }}</span>
                    <component :is="node.badge.icon" :size="11" :style="{ color: node.badge.color }" />
                  </div>
                  <span class="step-name">{{ node.name }}</span>
                </div>
              </div>

              <!-- 连接箭头 -->
              <div v-if="idx < sequenceNodes.length - 1" class="dag-step-arrow">
                <ArrowRight :size="13" class="arrow-icon" />
              </div>
            </template>
          </div>

          <!-- 空状态 -->
          <div v-else class="dag-empty-flow">
            <GitFork :size="14" class="text-muted" />
            <span class="text-muted text-xs">画布中尚未连接有效工序边或存在环路，请在画布中拖拽连接工位节点桩点</span>
          </div>
        </div>
      </div>

      <!-- X6 画布容器（外层响应式包裹 + 内层绝对定位挂载，避免 X6 内联 px 锁死缩放） -->
      <div ref="canvasWrapperRef" class="x6-canvas-wrapper">
        <div ref="containerRef" class="x6-canvas"></div>
        <!-- 画布悬浮视口工具栏 (Canvas HUD) -->
        <div class="canvas-hud">
          <button class="hud-btn" title="放大画布 (或按住 Ctrl + 鼠标滚轮)" @click="zoomIn">
            <ZoomIn :size="14" />
          </button>
          <span class="hud-zoom-val mono">{{ Math.round(zoomLevel * 100) }}%</span>
          <button class="hud-btn" title="缩小画布" @click="zoomOut">
            <ZoomOut :size="14" />
          </button>
          <div class="hud-divider"></div>
          <button class="hud-btn hud-btn-primary" title="一键自适应全显所有工位节点与连线" @click="zoomToFit">
            <Maximize2 :size="13" />
            <span>自适应全显</span>
          </button>
          <button class="hud-btn" title="还原 1:1 视角并居中" @click="resetZoom">
            <RotateCcw :size="13" />
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.route-layout {
  display: grid;
  grid-template-columns: 296px minmax(0, 1fr);
  gap: 16px;
  height: calc(100vh - 96px);
  min-height: 460px;
  align-items: stretch;
  width: 100%;
  max-width: 100%;
  min-width: 0;
  box-sizing: border-box;
}

/* ==================== 节点库面板 (Palette) ==================== */
.palette-panel {
  padding: 14px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
  max-width: 296px;
  height: 100%;
  min-height: 0;
  overflow: hidden;
  box-sizing: border-box;
}

.palette-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-shrink: 0;
}

.header-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
}

.palette-controls {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex-shrink: 0;
}

.search-box {
  position: relative;
  display: flex;
  align-items: center;
}

.search-icon {
  position: absolute;
  left: 10px;
  color: var(--text-muted);
  pointer-events: none;
}

.search-input {
  width: 100%;
  padding-left: 30px;
  font-size: 12px;
}

.filter-pills {
  display: flex;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 2px;
  gap: 2px;
}

.filter-pill {
  flex: 1;
  background: transparent;
  border: none;
  padding: 4px 6px;
  border-radius: 5px;
  font-size: 11px;
  color: var(--text-secondary);
  cursor: pointer;
  transition: all 0.15s;
}

.filter-pill:hover {
  color: var(--text-primary);
}

.filter-pill.active {
  background: var(--bg-card);
  color: var(--accent-cyan);
  font-weight: 600;
  box-shadow: var(--shadow-sm);
}

/* 工位卡片列表 */
.palette-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 2px 4px 2px 0;
}

.empty-stations {
  padding: 20px 0;
  text-align: center;
}

/* 工业元件卡片 (Stencil Card) */
.stencil-card {
  display: flex;
  flex-shrink: 0;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  overflow: hidden;
  cursor: pointer;
  transition: all 0.18s cubic-bezier(0.16, 1, 0.3, 1);
  user-select: none;
}

.stencil-card:hover {
  border-color: var(--accent-cyan);
  background: var(--bg-card-hover);
  transform: translateY(-1.5px);
  box-shadow: var(--shadow-card);
}

.stencil-card:active {
  transform: translateY(0);
}

.stencil-stripe {
  width: 4px;
  flex-shrink: 0;
}

.stencil-body {
  flex: 1;
  padding: 9px 11px;
  display: flex;
  flex-direction: column;
  gap: 5px;
  min-width: 0;
}

.sb-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 6px;
  min-width: 0;
}

.code-wrap {
  display: flex;
  align-items: center;
  gap: 5px;
  min-width: 0;
  overflow: hidden;
}

.st-code {
  font-size: 12.5px;
  font-weight: 700;
  color: var(--text-primary);
}

.stencil-card:hover .st-code {
  color: var(--accent-cyan);
}

.st-step {
  font-size: 10.5px;
  color: var(--text-muted);
}

.st-type-chip {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 600;
  flex-shrink: 0;
  white-space: nowrap;
}

.sb-name {
  font-size: 12px;
  color: var(--text-secondary);
  font-weight: 500;
  line-height: 1.38;
  white-space: normal;
  word-break: break-word;
}

.sb-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 2px;
}

.meta-tags {
  display: flex;
  align-items: center;
  gap: 5px;
}

.tag-protocol {
  font-size: 10px;
  color: var(--text-secondary);
  background: rgba(148, 163, 184, 0.08);
  padding: 1px 4px;
  border-radius: 3px;
  border: 1px solid rgba(148, 163, 184, 0.12);
}

.tag-line {
  font-size: 10px;
}

.add-action-pill {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  padding: 2px 6px;
  border-radius: 4px;
  background: rgba(56, 189, 248, 0.1);
  color: var(--accent-cyan);
  font-size: 10.5px;
  font-weight: 500;
  opacity: 0.7;
  transition: all 0.15s;
}

.stencil-card:hover .add-action-pill {
  opacity: 1;
  background: var(--accent-cyan);
  color: #ffffff;
}

.palette-hint {
  display: flex;
  align-items: flex-start;
  gap: 6px;
  font-size: 11px;
  color: var(--text-muted);
  line-height: 1.4;
  padding-top: 6px;
  border-top: 1px solid var(--border-subtle);
  flex-shrink: 0;
}

.hint-bullet {
  color: var(--accent-cyan);
  font-size: 9px;
  line-height: 1.6;
}

/* ==================== X6 设计器面板 (Designer) ==================== */
.designer-panel {
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 12px;
  min-width: 0;
  min-height: 0;
  height: 100%;
  max-width: 100%;
  overflow: hidden;
  box-sizing: border-box;
}

.toolbar {
  display: flex;
  justify-content: space-between;
  align-items: flex-end;
  flex-wrap: wrap;
  gap: 10px;
  min-width: 0;
  flex-shrink: 0;
}

.toolbar-fields {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.field-item {
  display: flex;
  flex-direction: column;
  gap: 3px;
}

.field-label {
  font-size: 11px;
  color: var(--text-secondary);
}

.toolbar-actions {
  display: flex;
  gap: 8px;
  flex-shrink: 0;
}

/* ==================== DAG 拓扑编译流向与缩放栏 ==================== */
.dag-sequence-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  padding: 10px 14px;
  min-width: 0;
  max-width: 100%;
  box-sizing: border-box;
  flex-shrink: 0;
}

.dag-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  flex-wrap: wrap;
  gap: 10px;
}

.dag-title-group {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.dag-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--text-primary);
}

.dag-scale-tools {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.scale-group {
  display: flex;
  align-items: center;
  gap: 4px;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  padding: 2px 6px;
}

.scale-label {
  font-size: 11px;
  color: var(--text-muted);
  margin-right: 2px;
}

.scale-btn {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 3px 6px;
  border-radius: 4px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--text-secondary);
  font-size: 11px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.scale-btn:hover {
  background: rgba(56, 189, 248, 0.12);
  color: var(--accent-cyan);
}

.scale-preset-btn {
  padding: 2px 5px;
  font-size: 10.5px;
}

.scale-preset-btn.active {
  background: rgba(56, 189, 248, 0.2);
  color: var(--accent-cyan);
  border-color: rgba(56, 189, 248, 0.4);
}

.scale-fit-btn {
  background: var(--status-running-bg);
  color: var(--text-running);
  border-color: var(--status-running-border);
  font-weight: 500;
}

.scale-fit-btn:hover {
  background: rgba(16, 185, 129, 0.22);
  color: var(--status-running);
}

.scale-indicator {
  font-size: 11px;
  color: var(--text-primary);
  min-width: 34px;
  text-align: center;
  font-weight: 600;
}

.tools-divider {
  width: 1px;
  height: 18px;
  background: var(--border-subtle);
}

/* DAG 模块流向轨道视口 */
.dag-track-viewport {
  width: 100%;
  min-width: 0;
  max-width: 100%;
  overflow-x: auto;
  overflow-y: hidden;
  padding: 6px 2px 10px 2px;
  box-sizing: border-box;
}

.dag-track-content {
  display: flex;
  align-items: center;
  gap: 8px;
  width: max-content;
  transition: transform 0.2s cubic-bezier(0.16, 1, 0.3, 1);
  will-change: transform;
}

/* 步骤卡片 */
.dag-step-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 6px 10px;
  cursor: pointer;
  transition: all 0.18s ease;
  flex-shrink: 0;
  user-select: none;
}

.dag-step-chip:hover {
  background: var(--bg-card-hover);
  transform: translateY(-2px);
  box-shadow: var(--shadow-card);
}

.dag-step-chip.chip-selected {
  border-color: var(--accent-cyan) !important;
  box-shadow: 0 0 0 2px rgba(56, 189, 248, 0.35);
}

.step-num-badge {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  font-size: 10.5px;
  font-weight: 700;
  font-family: monospace;
  flex-shrink: 0;
}

.step-info {
  display: flex;
  flex-direction: column;
  gap: 1px;
}

.step-header {
  display: flex;
  align-items: center;
  gap: 5px;
}

.step-code {
  font-size: 11px;
  font-weight: 700;
  color: var(--text-primary);
}

.step-name {
  font-size: 10.5px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.dag-step-arrow {
  display: flex;
  align-items: center;
  color: var(--text-muted);
  flex-shrink: 0;
  opacity: 0.6;
}

.dag-empty-flow {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 0;
}

.feedback-text {
  color: var(--text-cyan);
  font-size: 12px;
}

/* 画布悬浮 HUD */
.canvas-hud {
  position: absolute;
  right: 16px;
  bottom: 16px;
  display: flex;
  align-items: center;
  gap: 6px;
  background: var(--bg-hud);
  backdrop-filter: blur(8px);
  border: 1px solid var(--border-card);
  border-radius: 8px;
  padding: 4px 8px;
  z-index: 10;
  box-shadow: var(--shadow-card);
}

.hud-btn {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 6px;
  border-radius: 5px;
  border: 1px solid transparent;
  background: transparent;
  color: var(--text-secondary);
  font-size: 11px;
  cursor: pointer;
  transition: all 0.15s ease;
}

.hud-btn:hover {
  background: rgba(56, 189, 248, 0.12);
  color: var(--accent-cyan);
}

.hud-btn-primary {
  background: rgba(56, 189, 248, 0.15);
  color: var(--accent-cyan);
  border-color: rgba(56, 189, 248, 0.3);
  font-weight: 500;
}

.hud-btn-primary:hover {
  background: rgba(56, 189, 248, 0.28);
}

.hud-zoom-val {
  font-size: 11px;
  color: var(--text-primary);
  min-width: 38px;
  text-align: center;
  font-weight: 600;
}

.hud-divider {
  width: 1px;
  height: 16px;
  background: var(--border-subtle);
}

.x6-canvas-wrapper {
  flex: 1;
  width: 100%;
  min-height: 240px;
  min-width: 0;
  max-width: 100%;
  border: 1px solid var(--border-subtle);
  border-radius: 10px;
  overflow: hidden;
  position: relative;
  box-sizing: border-box;
}

.x6-canvas {
  position: absolute;
  inset: 0;
}

.text-cyan { color: var(--text-cyan); }
.text-running { color: var(--text-running); }

@media (max-width: 1060px) {
  .route-layout {
    grid-template-columns: 1fr;
    height: auto;
    min-height: 0;
  }
  .palette-panel {
    max-width: 100%;
    height: auto;
  }
  .palette-list {
    max-height: 300px;
  }
  .designer-panel {
    height: auto;
  }
  .x6-canvas-wrapper {
    flex: none;
    height: 460px;
  }
}
</style>
