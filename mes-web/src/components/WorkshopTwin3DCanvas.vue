<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as THREE from 'three'
import { OrbitControls } from 'three/examples/jsm/controls/OrbitControls.js'
import { Compass, Eye, Focus, Maximize2, Minimize2, RotateCcw } from 'lucide-vue-next'
import type { MesLine, MesStation } from '../types/mes'

const props = defineProps<{
  lines: MesLine[]
  stations: MesStation[]
  selectedStationCode: string
  lineFilter: 'ALL' | 'SLV' | 'SMT'
  height?: string
}>()

const emit = defineEmits<{
  (e: 'select', stationCode: string): void
}>()

const wrapRef = ref<HTMLDivElement | null>(null)
const mountRef = ref<HTMLDivElement | null>(null)
const isFullscreen = ref(false)
const usingFallbackFullscreen = ref(false)
const hoveredStation = ref<MesStation | null>(null)
const hoverPos = ref<{ x: number; y: number }>({ x: 0, y: 0 })

interface StationVisual {
  group: THREE.Group
  statusRing: THREE.Mesh
  selectHalo: THREE.Mesh
  statusBulb: THREE.Mesh
  alarmWave: THREE.Mesh
  animatedPart: THREE.Object3D | null
  animMode: 'spin' | 'oscillate' | 'stroke' | 'none'
  labelCanvas: HTMLCanvasElement
  labelCtx: CanvasRenderingContext2D
  labelTexture: THREE.CanvasTexture
  labelSprite: THREE.Sprite
  lastSignature: string
  worldPos: THREE.Vector3
}

interface LineFlowRuntime {
  curve: THREE.CurvePath<THREE.Vector3> | THREE.CatmullRomCurve3
  carriers: THREE.Mesh[]
  runningRatio: number
  isAlarm: boolean
  headerCanvas: HTMLCanvasElement
  headerCtx: CanvasRenderingContext2D
  headerTexture: THREE.CanvasTexture
  headerSprite: THREE.Sprite
  borderMat: THREE.MeshBasicMaterial
  lastHeaderSig: string
}

let scene: THREE.Scene | null = null
let camera: THREE.PerspectiveCamera | null = null
let renderer: THREE.WebGLRenderer | null = null
let controls: OrbitControls | null = null
let gridHelper: THREE.GridHelper | null = null
let ambientLight: THREE.AmbientLight | null = null
let dirLight: THREE.DirectionalLight | null = null
let floorMesh: THREE.Mesh | null = null
let dynamicGroup: THREE.Group | null = null
let resizeObserver: ResizeObserver | null = null
let rafId = 0

const stationMap = new Map<string, StationVisual>()
const lineRuntimes: { lineCode: string; runtime: LineFlowRuntime }[] = []

let cameraLerpActive = false
const desiredCamPos = new THREE.Vector3(0, 18, 25)
const desiredTarget = new THREE.Vector3(0, 0, 0)

const raycaster = new THREE.Raycaster()
const pointerNdc = new THREE.Vector2()
let pointerDownXY = { x: 0, y: 0 }

const visibleLines = computed(() => {
  if (props.lineFilter === 'SLV') {
    return props.lines.filter((l) => l.lineCode === 'LINE-SLV-03')
  }
  if (props.lineFilter === 'SMT') {
    return props.lines.filter((l) => l.lineCode !== 'LINE-SLV-03')
  }
  return props.lines
})

const visibleStations = computed(() => {
  const allowed = new Set(visibleLines.value.map((l) => l.lineCode))
  return props.stations.filter((s) => allowed.has(s.lineCode))
})

const selectedStationInfo = computed<MesStation | null>(() => {
  if (!props.selectedStationCode) return null
  return visibleStations.value.find((s) => s.stationCode === props.selectedStationCode) || null
})

function isLightTheme(): boolean {
  return document.documentElement.getAttribute('data-theme') === 'light'
}

function statusHex(status: string): number {
  switch (status) {
    case 'RUNNING':
      return 0x10b981
    case 'IDLE':
      return 0xf59e0b
    case 'ALARM':
      return 0xf43f5e
    default:
      return 0x64748b
  }
}

function statusCss(status: string): string {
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

function computeStationWorldCoords(): Map<string, THREE.Vector3> {
  const coords = new Map<string, THREE.Vector3>()
  const lines = visibleLines.value
  const hasSlv = lines.some((l) => l.lineCode === 'LINE-SLV-03')
  const hasSmt = lines.some((l) => l.lineCode === 'LINE-SMT-01')
  const hasAsm = lines.some((l) => l.lineCode === 'LINE-ASM-02')

  // Z-offset partitioning so multiple lines coexist cleanly in 3D space without overlap
  const slvZOffset = props.lineFilter === 'ALL' && (hasSmt || hasAsm) ? -8.2 : 0
  const smtZOffset = props.lineFilter === 'ALL' && hasSlv ? 5.6 : -4.2
  const asmZOffset = props.lineFilter === 'ALL' && hasSlv ? 13.0 : 4.2

  const fixedCoords: Record<string, THREE.Vector3> = {
    // LINE-SLV-03 (U型回路)
    '010-0': new THREE.Vector3(-12.5, 0, slvZOffset - 3.6),
    '030-0': new THREE.Vector3(-7.0, 0, slvZOffset - 3.6),
    '060-0': new THREE.Vector3(-1.5, 0, slvZOffset - 3.6),
    '080-0': new THREE.Vector3(4.0, 0, slvZOffset - 3.6),
    '140-0': new THREE.Vector3(9.5, 0, slvZOffset - 3.6),
    '160-0': new THREE.Vector3(9.5, 0, slvZOffset + 3.6),
    '180-0': new THREE.Vector3(4.0, 0, slvZOffset + 3.6),
    '050-0': new THREE.Vector3(-1.5, 0, slvZOffset + 3.6),
    '200-0': new THREE.Vector3(-7.0, 0, slvZOffset + 3.6),

    // LINE-SMT-01
    'ST-LOAD-01': new THREE.Vector3(-11.0, 0, smtZOffset),
    'ST-SMT-02': new THREE.Vector3(-5.5, 0, smtZOffset),
    'ST-AOI-03': new THREE.Vector3(0.0, 0, smtZOffset),
    'ST-ICT-04': new THREE.Vector3(5.5, 0, smtZOffset),
    'ST-PACK-05': new THREE.Vector3(11.0, 0, smtZOffset),

    // LINE-ASM-02
    'ST-ASM-01': new THREE.Vector3(-6.5, 0, asmZOffset),
    'ST-AGING-02': new THREE.Vector3(0.0, 0, asmZOffset),
    'ST-PACK-06': new THREE.Vector3(6.5, 0, asmZOffset)
  }

  for (const st of visibleStations.value) {
    if (fixedCoords[st.stationCode]) {
      coords.set(st.stationCode, fixedCoords[st.stationCode])
    } else {
      const fx = ((st.posX || 200) - 500) / 42
      const fz = ((st.posY || 200) - 200) / 40
      coords.set(st.stationCode, new THREE.Vector3(fx, 0, fz))
    }
  }
  return coords
}

function buildMachineMesh(st: MesStation, bodyColor: number, accentColor: number): {
  model: THREE.Group
  animatedPart: THREE.Object3D | null
  animMode: 'spin' | 'oscillate' | 'stroke' | 'none'
} {
  const model = new THREE.Group()
  const baseMat = new THREE.MeshStandardMaterial({
    color: bodyColor,
    metalness: 0.45,
    roughness: 0.42
  })
  const trimMat = new THREE.MeshStandardMaterial({
    color: accentColor,
    metalness: 0.6,
    roughness: 0.28
  })
  const chromeMat = new THREE.MeshStandardMaterial({
    color: 0xcbd5e1,
    metalness: 0.85,
    roughness: 0.2
  })

  let animatedPart: THREE.Object3D | null = null
  let animMode: 'spin' | 'oscillate' | 'stroke' | 'none' = 'none'

  // Industrial plinth common to all stations
  const plinth = new THREE.Mesh(new THREE.BoxGeometry(2.5, 0.42, 2.0), baseMat)
  plinth.position.y = 0.21
  plinth.castShadow = true
  plinth.receiveShadow = true
  model.add(plinth)

  const t = st.stationType.toUpperCase()
  if (t === 'EXT') {
    // Extruder barrel + conical material hopper + die block
    const barrel = new THREE.Mesh(new THREE.CylinderGeometry(0.36, 0.36, 1.9, 18), chromeMat)
    barrel.rotation.z = Math.PI / 2
    barrel.position.set(0, 0.92, 0)
    barrel.castShadow = true
    model.add(barrel)

    const hopper = new THREE.Mesh(new THREE.ConeGeometry(0.45, 0.9, 16), trimMat)
    hopper.rotation.x = Math.PI
    hopper.position.set(-0.45, 1.58, 0)
    hopper.castShadow = true
    model.add(hopper)

    const screw = new THREE.Mesh(new THREE.CylinderGeometry(0.16, 0.16, 0.5, 8), trimMat)
    screw.rotation.z = Math.PI / 2
    screw.position.set(1.05, 0.92, 0)
    model.add(screw)
    animatedPart = screw
    animMode = 'spin'
  } else if (t === 'COR') {
    // Winding drum spools
    const frame = new THREE.Mesh(new THREE.BoxGeometry(1.9, 1.1, 1.3), baseMat)
    frame.position.y = 0.96
    frame.castShadow = true
    model.add(frame)

    const spoolGroup = new THREE.Group()
    spoolGroup.position.set(0, 1.55, 0)
    const drum1 = new THREE.Mesh(new THREE.TorusGeometry(0.42, 0.14, 12, 24), trimMat)
    const hub = new THREE.Mesh(new THREE.CylinderGeometry(0.14, 0.14, 0.8, 12), chromeMat)
    hub.rotation.x = Math.PI / 2
    spoolGroup.add(drum1, hub)
    model.add(spoolGroup)
    animatedPart = spoolGroup
    animMode = 'spin'
  } else if (t === 'CON' || t === 'AGING') {
    // Thermal heater / aging chamber with glowing viewport window
    const oven = new THREE.Mesh(new THREE.BoxGeometry(2.1, 1.85, 1.55), baseMat)
    oven.position.y = 1.34
    oven.castShadow = true
    model.add(oven)

    const glowWindow = new THREE.Mesh(
      new THREE.BoxGeometry(1.3, 0.36, 0.08),
      new THREE.MeshStandardMaterial({ color: 0xf97316, emissive: 0xea580c, emissiveIntensity: 1.4 })
    )
    glowWindow.position.set(0, 1.38, 0.78)
    model.add(glowWindow)

    const exhaust = new THREE.Mesh(new THREE.CylinderGeometry(0.18, 0.22, 0.65, 12), chromeMat)
    exhaust.position.set(-0.55, 2.55, 0)
    model.add(exhaust)
  } else if (t === 'SMT' || t === 'AOI' || t === 'SI') {
    // Gantry machine frame + moving placement/vision head
    const leftPost = new THREE.Mesh(new THREE.BoxGeometry(0.28, 1.35, 1.5), baseMat)
    leftPost.position.set(-0.92, 1.08, 0)
    const rightPost = leftPost.clone()
    rightPost.position.x = 0.92
    const bridge = new THREE.Mesh(new THREE.BoxGeometry(2.15, 0.28, 0.65), trimMat)
    bridge.position.set(0, 1.75, 0)
    leftPost.castShadow = rightPost.castShadow = bridge.castShadow = true
    model.add(leftPost, rightPost, bridge)

    const head = new THREE.Mesh(new THREE.BoxGeometry(0.48, 0.5, 0.48), chromeMat)
    head.position.set(0, 1.32, 0)
    head.castShadow = true
    model.add(head)
    animatedPart = head
    animMode = 'oscillate'
  } else if (t === 'ICT' || t === 'EOL') {
    // Press / mechanical test bench
    const backCol = new THREE.Mesh(new THREE.BoxGeometry(1.85, 1.65, 0.55), baseMat)
    backCol.position.set(0, 1.24, -0.42)
    const topArm = new THREE.Mesh(new THREE.BoxGeometry(1.85, 0.32, 1.35), trimMat)
    topArm.position.set(0, 1.98, 0)
    backCol.castShadow = topArm.castShadow = true
    model.add(backCol, topArm)

    const piston = new THREE.Mesh(new THREE.CylinderGeometry(0.22, 0.22, 0.72, 16), chromeMat)
    piston.position.set(0, 1.4, 0.1)
    model.add(piston)
    animatedPart = piston
    animMode = 'stroke'
  } else {
    // LOADER / PACK / CLEAN / NOK compact industrial cabinet + top unit
    const cabinet = new THREE.Mesh(new THREE.BoxGeometry(1.9, 1.25, 1.45), baseMat)
    cabinet.position.y = 1.04
    cabinet.castShadow = true
    model.add(cabinet)

    const turret = new THREE.Mesh(new THREE.CylinderGeometry(0.32, 0.42, 0.45, 16), trimMat)
    turret.position.set(0, 1.88, 0)
    turret.castShadow = true
    model.add(turret)
    animatedPart = turret
    animMode = 'spin'
  }

  return { model, animatedPart, animMode }
}

function drawRoundedRect(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  w: number,
  h: number,
  r: number
) {
  ctx.beginPath()
  ctx.moveTo(x + r, y)
  ctx.arcTo(x + w, y, x + w, y + h, r)
  ctx.arcTo(x + w, y + h, x, y + h, r)
  ctx.arcTo(x, y + h, x, y, r)
  ctx.arcTo(x, y, x + w, y, r)
  ctx.closePath()
}

function paintStationCard(vis: StationVisual, st: MesStation, selected: boolean) {
  const light = isLightTheme()
  const sig = `${st.status}|${st.currentTemp}|${st.currentTorque}|${st.cycleCount}|${selected}|${light}`
  if (vis.lastSignature === sig) return
  vis.lastSignature = sig

  const ctx = vis.labelCtx
  const w = vis.labelCanvas.width
  const h = vis.labelCanvas.height
  ctx.clearRect(0, 0, w, h)

  // Card background & border
  drawRoundedRect(ctx, 8, 8, w - 16, h - 16, 18)
  ctx.fillStyle = light ? 'rgba(255, 255, 255, 0.94)' : 'rgba(15, 23, 42, 0.92)'
  ctx.fill()
  ctx.lineWidth = selected ? 6 : 3.5
  ctx.strokeStyle = selected ? '#0ea5e9' : statusCss(st.status)
  ctx.stroke()

  // Top row: stationCode + status badge
  ctx.font = 'bold 34px Consolas, Monaco, monospace'
  ctx.fillStyle = light ? '#0f172a' : '#f1f5f9'
  ctx.textBaseline = 'middle'
  ctx.fillText(st.stationCode, 28, 48)

  // Status pill
  const sColor = statusCss(st.status)
  drawRoundedRect(ctx, w - 178, 25, 148, 44, 14)
  ctx.fillStyle = sColor
  ctx.fill()
  ctx.font = 'bold 24px Consolas, monospace'
  ctx.fillStyle = '#ffffff'
  ctx.textAlign = 'center'
  ctx.fillText(st.status, w - 104, 48)
  ctx.textAlign = 'left'

  // Station name
  ctx.font = '600 28px "Microsoft YaHei", sans-serif'
  ctx.fillStyle = light ? '#334155' : '#cbd5e1'
  const shortName = st.stationName.length > 12 ? st.stationName.slice(0, 12) + '…' : st.stationName
  ctx.fillText(shortName, 28, 102)

  // Telemetry line
  ctx.font = 'bold 25px Consolas, Monaco, monospace'
  ctx.fillStyle = light ? '#0284c7' : '#38bdf8'
  ctx.fillText(`${st.currentTemp}℃  |  ${st.currentTorque} N·m`, 28, 152)

  ctx.font = '600 22px Consolas, Monaco, monospace'
  ctx.fillStyle = light ? '#64748b' : '#94a3b8'
  ctx.textAlign = 'right'
  ctx.fillText(`#${st.cycleCount}`, w - 28, 152)
  ctx.textAlign = 'left'

  vis.labelTexture.needsUpdate = true
}

function paintLineHeader(rt: LineFlowRuntime, line: MesLine, lineStations: MesStation[]) {
  const light = isLightTheme()
  const running = lineStations.filter((s) => s.status === 'RUNNING').length
  const alarm = lineStations.filter((s) => s.status === 'ALARM').length
  const idle = lineStations.filter((s) => s.status === 'IDLE').length
  const total = lineStations.length
  const overall = alarm > 0 ? 'ALARM' : running > 0 ? 'RUNNING' : idle > 0 ? 'IDLE' : 'OFFLINE'

  rt.runningRatio = total === 0 ? 0 : running / total
  rt.isAlarm = alarm > 0

  const sig = `${overall}|${running}|${alarm}|${total}|${line.status}|${light}`
  if (rt.lastHeaderSig === sig) return
  rt.lastHeaderSig = sig

  rt.borderMat.color.setHex(statusHex(overall))

  const ctx = rt.headerCtx
  const w = rt.headerCanvas.width
  const h = rt.headerCanvas.height
  ctx.clearRect(0, 0, w, h)

  drawRoundedRect(ctx, 6, 6, w - 12, h - 12, 16)
  ctx.fillStyle = light ? 'rgba(248, 250, 252, 0.94)' : 'rgba(9, 14, 24, 0.92)'
  ctx.fill()
  ctx.lineWidth = 4
  ctx.strokeStyle = statusCss(overall)
  ctx.stroke()

  ctx.font = 'bold 30px "Microsoft YaHei", Consolas, sans-serif'
  ctx.fillStyle = light ? '#0f172a' : '#f8fafc'
  ctx.textBaseline = 'middle'
  ctx.fillText(`${line.lineCode} · ${line.lineName}`, 24, 42)

  drawRoundedRect(ctx, w - 180, 19, 152, 44, 14)
  ctx.fillStyle = statusCss(overall)
  ctx.fill()
  ctx.font = 'bold 23px Consolas, monospace'
  ctx.fillStyle = '#ffffff'
  ctx.textAlign = 'center'
  ctx.fillText(overall, w - 104, 42)
  ctx.textAlign = 'left'

  ctx.font = '600 24px "Microsoft YaHei", Consolas, monospace'
  ctx.fillStyle = light ? '#475569' : '#94a3b8'
  ctx.fillText(`运行 ${running}/${total} 站  ·  告警 ${alarm}  ·  节拍 ${line.taktTimeSec}s  ·  OEE目标 ${line.oeeTarget}%`, 24, 92)

  rt.headerTexture.needsUpdate = true
}

function disposeGroupResources(group: THREE.Group) {
  group.traverse((obj) => {
    if (obj instanceof THREE.Mesh || obj instanceof THREE.Line || obj instanceof THREE.Points) {
      obj.geometry.dispose()
      const mat = obj.material
      if (Array.isArray(mat)) mat.forEach((m) => m.dispose())
      else mat.dispose()
    } else if (obj instanceof THREE.Sprite) {
      obj.material.map?.dispose()
      obj.material.dispose()
    }
  })
}

function rebuildSceneContents() {
  if (!dynamicGroup) return
  disposeGroupResources(dynamicGroup)
  dynamicGroup.clear()
  stationMap.clear()
  lineRuntimes.length = 0

  const coords = computeStationWorldCoords()
  const light = isLightTheme()
  const bodyColor = light ? 0xe2e8f0 : 0x1e293b

  // 1. Build Line Bay Platforms, Conveyor Paths, Flow Pucks, and Line Headers
  for (const line of visibleLines.value) {
    const ls = visibleStations.value.filter((s) => s.lineCode === line.lineCode)
    const linePoints = ls.map((s) => coords.get(s.stationCode)).filter((v): v is THREE.Vector3 => Boolean(v))
    if (linePoints.length === 0) continue

    let minX = Infinity, maxX = -Infinity, minZ = Infinity, maxZ = -Infinity
    for (const p of linePoints) {
      minX = Math.min(minX, p.x)
      maxX = Math.max(maxX, p.x)
      minZ = Math.min(minZ, p.z)
      maxZ = Math.max(maxZ, p.z)
    }

    const padX = 2.6
    const padZ = 2.4
    const bayW = maxX - minX + padX * 2
    const bayD = maxZ - minZ + padZ * 2
    const cx = (minX + maxX) / 2
    const cz = (minZ + maxZ) / 2

    const bayFloor = new THREE.Mesh(
      new THREE.BoxGeometry(bayW, 0.14, bayD),
      new THREE.MeshStandardMaterial({
        color: light ? 0xf1f5f9 : 0x0f172a,
        metalness: 0.15,
        roughness: 0.85
      })
    )
    bayFloor.position.set(cx, 0.04, cz)
    bayFloor.receiveShadow = true
    dynamicGroup.add(bayFloor)

    // Glowing perimeter border frame reflecting line status
    const borderMat = new THREE.MeshBasicMaterial({ color: 0x10b981 })
    const borderThick = 0.09
    const topBar = new THREE.Mesh(new THREE.BoxGeometry(bayW, 0.05, borderThick), borderMat)
    topBar.position.set(cx, 0.13, cz - bayD / 2)
    const botBar = new THREE.Mesh(new THREE.BoxGeometry(bayW, 0.05, borderThick), borderMat)
    botBar.position.set(cx, 0.13, cz + bayD / 2)
    const leftBar = new THREE.Mesh(new THREE.BoxGeometry(borderThick, 0.05, bayD), borderMat)
    leftBar.position.set(cx - bayW / 2, 0.13, cz)
    const rightBar = new THREE.Mesh(new THREE.BoxGeometry(borderThick, 0.05, bayD), borderMat)
    rightBar.position.set(cx + bayW / 2, 0.13, cz)
    dynamicGroup.add(topBar, botBar, leftBar, rightBar)

    // Conveyor Curve for material flow
    let flowOrderCodes: string[] = []
    if (line.lineCode === 'LINE-SLV-03') {
      flowOrderCodes = ['030-0', '060-0', '080-0', '140-0', '160-0', '180-0', '050-0', '200-0']
    } else if (line.lineCode === 'LINE-SMT-01') {
      flowOrderCodes = ['ST-LOAD-01', 'ST-SMT-02', 'ST-AOI-03', 'ST-ICT-04', 'ST-PACK-05']
    } else if (line.lineCode === 'LINE-ASM-02') {
      flowOrderCodes = ['ST-ASM-01', 'ST-AGING-02', 'ST-PACK-06']
    } else {
      flowOrderCodes = ls.map((s) => s.stationCode)
    }

    const pathPts = flowOrderCodes
      .map((code) => coords.get(code))
      .filter((v): v is THREE.Vector3 => Boolean(v))
      .map((v) => new THREE.Vector3(v.x, 0.24, v.z))

    if (line.lineCode === 'LINE-SLV-03') {
      const p140 = coords.get('140-0')
      const p160 = coords.get('160-0')
      if (p140 && p160) {
        const idx160 = pathPts.findIndex((p) => Math.abs(p.x - p160.x) < 0.1 && Math.abs(p.z - p160.z) < 0.1)
        if (idx160 > 0) {
          pathPts.splice(idx160, 0, new THREE.Vector3(p140.x + 2.3, 0.24, (p140.z + p160.z) / 2))
        }
      }
      // NOK branch track between 030-0 and 010-0
      const p030 = coords.get('030-0')
      const p010 = coords.get('010-0')
      if (p030 && p010) {
        const nokCurve = new THREE.LineCurve3(
          new THREE.Vector3(p030.x, 0.22, p030.z),
          new THREE.Vector3(p010.x, 0.22, p010.z)
        )
        const nokTube = new THREE.Mesh(
          new THREE.TubeGeometry(nokCurve, 4, 0.08, 6, false),
          new THREE.MeshBasicMaterial({ color: 0xf43f5e })
        )
        dynamicGroup.add(nokTube)
      }
    }

    const curve =
      pathPts.length >= 2
        ? new THREE.CatmullRomCurve3(pathPts, false, 'catmullrom', 0.15)
        : new THREE.CatmullRomCurve3([new THREE.Vector3(minX, 0.24, cz), new THREE.Vector3(maxX, 0.24, cz)])

    if (pathPts.length >= 2) {
      const tube = new THREE.Mesh(
        new THREE.TubeGeometry(curve, 64, 0.12, 8, false),
        new THREE.MeshStandardMaterial({
          color: light ? 0x64748b : 0x334155,
          metalness: 0.7,
          roughness: 0.35
        })
      )
      dynamicGroup.add(tube)
    }

    const carriers: THREE.Mesh[] = []
    const puckCount = line.lineCode === 'LINE-SLV-03' ? 4 : 3
    for (let i = 0; i < puckCount; i++) {
      const puck = new THREE.Mesh(
        new THREE.BoxGeometry(0.42, 0.22, 0.42),
        new THREE.MeshStandardMaterial({
          color: 0x06b6d4,
          emissive: 0x0284c7,
          emissiveIntensity: 0.9
        })
      )
      dynamicGroup.add(puck)
      carriers.push(puck)
    }

    // Floating Line Header Board
    const hCanvas = document.createElement('canvas')
    hCanvas.width = 760
    hCanvas.height = 128
    const hCtx = hCanvas.getContext('2d')!
    const hTex = new THREE.CanvasTexture(hCanvas)
    hTex.colorSpace = THREE.SRGBColorSpace
    const hSprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: hTex, transparent: true, depthWrite: false }))
    hSprite.scale.set(7.4, 1.25, 1)
    hSprite.position.set(cx - bayW / 2 + 4.0, 4.15, cz - bayD / 2 + 0.3)
    dynamicGroup.add(hSprite)

    const runtime: LineFlowRuntime = {
      curve,
      carriers,
      runningRatio: 1,
      isAlarm: false,
      headerCanvas: hCanvas,
      headerCtx: hCtx,
      headerTexture: hTex,
      headerSprite: hSprite,
      borderMat,
      lastHeaderSig: ''
    }
    paintLineHeader(runtime, line, ls)
    lineRuntimes.push({ lineCode: line.lineCode, runtime })
  }

  // 2. Build 3D Machine Nodes per Station
  for (const st of visibleStations.value) {
    const pos = coords.get(st.stationCode) || new THREE.Vector3(0, 0, 0)
    const group = new THREE.Group()
    group.position.copy(pos)
    group.userData.stationCode = st.stationCode

    const accentColor = st.lineCode === 'LINE-SLV-03' ? 0x0ea5e9 : st.lineCode === 'LINE-SMT-01' ? 0x38bdf8 : 0x6366f1
    const { model, animatedPart, animMode } = buildMachineMesh(st, bodyColor, accentColor)
    model.traverse((obj) => {
      obj.userData.stationCode = st.stationCode
    })
    group.add(model)

    // Status floor ring around machine
    const ringMat = new THREE.MeshBasicMaterial({
      color: statusHex(st.status),
      side: THREE.DoubleSide
    })
    const statusRing = new THREE.Mesh(new THREE.RingGeometry(1.55, 1.72, 32), ringMat)
    statusRing.rotation.x = -Math.PI / 2
    statusRing.position.y = 0.13
    group.add(statusRing)

    // Selected cyan halo
    const selectHalo = new THREE.Mesh(
      new THREE.RingGeometry(1.85, 2.05, 36),
      new THREE.MeshBasicMaterial({ color: 0x06b6d4, side: THREE.DoubleSide })
    )
    selectHalo.rotation.x = -Math.PI / 2
    selectHalo.position.y = 0.14
    selectHalo.visible = st.stationCode === props.selectedStationCode
    group.add(selectHalo)

    // Expanding alarm shockwave ring
    const alarmWave = new THREE.Mesh(
      new THREE.RingGeometry(1.6, 1.82, 32),
      new THREE.MeshBasicMaterial({ color: 0xf43f5e, transparent: true, opacity: 0.75, side: THREE.DoubleSide })
    )
    alarmWave.rotation.x = -Math.PI / 2
    alarmWave.position.y = 0.15
    alarmWave.visible = st.status === 'ALARM'
    group.add(alarmWave)

    // Andon stack beacon mast on corner
    const mast = new THREE.Mesh(
      new THREE.CylinderGeometry(0.05, 0.05, 1.15, 8),
      new THREE.MeshStandardMaterial({ color: 0x94a3b8, metalness: 0.8, roughness: 0.25 })
    )
    mast.position.set(1.05, 0.95, 0.78)
    group.add(mast)

    const bulbMat = new THREE.MeshStandardMaterial({
      color: statusHex(st.status),
      emissive: statusHex(st.status),
      emissiveIntensity: 1.5,
      roughness: 0.2
    })
    const statusBulb = new THREE.Mesh(new THREE.SphereGeometry(0.18, 16, 16), bulbMat)
    statusBulb.position.set(1.05, 1.58, 0.78)
    statusBulb.userData.stationCode = st.stationCode
    group.add(statusBulb)

    // Floating 3D HUD status label sprite
    const lCanvas = document.createElement('canvas')
    lCanvas.width = 512
    lCanvas.height = 186
    const lCtx = lCanvas.getContext('2d')!
    const lTex = new THREE.CanvasTexture(lCanvas)
    lTex.colorSpace = THREE.SRGBColorSpace
    const lSprite = new THREE.Sprite(new THREE.SpriteMaterial({ map: lTex, transparent: true, depthWrite: false }))
    lSprite.scale.set(3.4, 1.24, 1)
    lSprite.position.set(0, 2.95, 0)
    lSprite.userData.stationCode = st.stationCode
    group.add(lSprite)

    dynamicGroup.add(group)

    const vis: StationVisual = {
      group,
      statusRing,
      selectHalo,
      statusBulb,
      alarmWave,
      animatedPart,
      animMode,
      labelCanvas: lCanvas,
      labelCtx: lCtx,
      labelTexture: lTex,
      labelSprite: lSprite,
      lastSignature: '',
      worldPos: pos
    }
    paintStationCard(vis, st, st.stationCode === props.selectedStationCode)
    stationMap.set(st.stationCode, vis)
  }
}

function syncDynamicTelemetry() {
  for (const st of visibleStations.value) {
    const vis = stationMap.get(st.stationCode)
    if (!vis) continue
    const selected = st.stationCode === props.selectedStationCode
    const colorHex = statusHex(st.status)
    ;(vis.statusRing.material as THREE.MeshBasicMaterial).color.setHex(colorHex)
    const bulbMat = vis.statusBulb.material as THREE.MeshStandardMaterial
    bulbMat.color.setHex(colorHex)
    bulbMat.emissive.setHex(colorHex)
    vis.selectHalo.visible = selected
    vis.alarmWave.visible = st.status === 'ALARM'
    paintStationCard(vis, st, selected)
  }

  for (const item of lineRuntimes) {
    const line = visibleLines.value.find((l) => l.lineCode === item.lineCode)
    if (!line) continue
    const ls = visibleStations.value.filter((s) => s.lineCode === line.lineCode)
    paintLineHeader(item.runtime, line, ls)
  }
}

function applySceneTheme() {
  if (!scene || !ambientLight || !dirLight) return
  const light = isLightTheme()
  scene.background = new THREE.Color(light ? 0xeaf1f8 : 0x070b14)
  scene.fog = new THREE.Fog(light ? 0xeaf1f8 : 0x070b14, 34, 78)
  ambientLight.intensity = light ? 1.15 : 0.72
  dirLight.intensity = light ? 1.3 : 1.1
  if (floorMesh) {
    ;(floorMesh.material as THREE.MeshStandardMaterial).color.setHex(light ? 0xf8fafc : 0x090e1a)
  }
  if (gridHelper) {
    scene.remove(gridHelper)
    gridHelper.geometry.dispose()
    if (Array.isArray(gridHelper.material)) gridHelper.material.forEach((m) => m.dispose())
    else gridHelper.material.dispose()
  }
  gridHelper = new THREE.GridHelper(64, 48, light ? 0x94a3b8 : 0x1e293b, light ? 0xcbd5e1 : 0x111a2e)
  gridHelper.position.y = 0.01
  scene.add(gridHelper)
  syncDynamicTelemetry()
}

function cancelCameraLerp() {
  cameraLerpActive = false
}

function setCameraPreset(preset: 'overview' | 'top' | 'focus', immediate = false) {
  if (preset === 'top') {
    desiredCamPos.set(0, 31, 4.5)
    desiredTarget.set(0, 0, props.lineFilter === 'ALL' ? 2.5 : 0)
  } else if (preset === 'focus' && props.selectedStationCode) {
    const vis = stationMap.get(props.selectedStationCode)
    if (vis) {
      desiredTarget.set(vis.worldPos.x, 0.9, vis.worldPos.z)
      desiredCamPos.set(vis.worldPos.x + 5.5, 6.8, vis.worldPos.z + 8.5)
    }
  } else {
    if (props.lineFilter === 'ALL' && visibleLines.value.length > 1) {
      desiredCamPos.set(0, 21, 27)
      desiredTarget.set(0, 0, 2.0)
    } else {
      desiredCamPos.set(0, 15.5, 19.5)
      desiredTarget.set(0, 0, 0)
    }
  }
  if (immediate && camera && controls) {
    camera.position.copy(desiredCamPos)
    controls.target.copy(desiredTarget)
    controls.update()
    cameraLerpActive = false
  } else {
    cameraLerpActive = true
  }
}

function handleCanvasResize() {
  const container = mountRef.value
  if (!container || !camera || !renderer) return
  const nw = container.clientWidth
  const nh = container.clientHeight
  if (nw <= 0 || nh <= 0) return
  camera.aspect = nw / nh
  camera.updateProjectionMatrix()
  renderer.setSize(nw, nh)
}

async function enterFullscreen() {
  const el = wrapRef.value
  if (!el) return
  try {
    if (el.requestFullscreen) {
      await el.requestFullscreen()
      usingFallbackFullscreen.value = false
      isFullscreen.value = true
    } else {
      usingFallbackFullscreen.value = true
      isFullscreen.value = true
    }
  } catch {
    usingFallbackFullscreen.value = true
    isFullscreen.value = true
  }
  await nextTick()
  requestAnimationFrame(handleCanvasResize)
}

async function exitFullscreen() {
  try {
    if (document.fullscreenElement === wrapRef.value && document.exitFullscreen) {
      await document.exitFullscreen()
    }
  } finally {
    usingFallbackFullscreen.value = false
    isFullscreen.value = false
    await nextTick()
    requestAnimationFrame(handleCanvasResize)
  }
}

function toggleFullscreen() {
  if (isFullscreen.value) {
    void exitFullscreen()
  } else {
    void enterFullscreen()
  }
}

function onFullscreenChange() {
  if (document.fullscreenElement === wrapRef.value) {
    isFullscreen.value = true
    usingFallbackFullscreen.value = false
  } else if (!usingFallbackFullscreen.value) {
    isFullscreen.value = false
  }
  void nextTick().then(() => {
    requestAnimationFrame(handleCanvasResize)
  })
}

function onKeyDown(evt: KeyboardEvent) {
  if (evt.key === 'Escape' && isFullscreen.value && usingFallbackFullscreen.value) {
    void exitFullscreen()
  }
}

function initThree() {
  const container = mountRef.value
  if (!container) return

  scene = new THREE.Scene()
  const w = container.clientWidth || 900
  const h = container.clientHeight || 500
  camera = new THREE.PerspectiveCamera(42, w / h, 0.1, 140)
  camera.position.set(0, 17.5, 22.5)

  renderer = new THREE.WebGLRenderer({ antialias: true, powerPreference: 'high-performance' })
  renderer.setSize(w, h)
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
  renderer.outputColorSpace = THREE.SRGBColorSpace
  renderer.shadowMap.enabled = true
  renderer.shadowMap.type = THREE.PCFSoftShadowMap
  container.appendChild(renderer.domElement)

  controls = new OrbitControls(camera, renderer.domElement)
  controls.enableDamping = true
  controls.dampingFactor = 0.08
  controls.maxPolarAngle = Math.PI / 2 - 0.06
  controls.minDistance = 6
  controls.maxDistance = 54
  controls.addEventListener('start', () => {
    cameraLerpActive = false
  })

  ambientLight = new THREE.AmbientLight(0xffffff, 0.9)
  scene.add(ambientLight)

  dirLight = new THREE.DirectionalLight(0xffffff, 1.2)
  dirLight.position.set(16, 28, 18)
  dirLight.castShadow = true
  dirLight.shadow.mapSize.set(1024, 1024)
  dirLight.shadow.camera.near = 2
  dirLight.shadow.camera.far = 70
  dirLight.shadow.camera.left = -26
  dirLight.shadow.camera.right = 26
  dirLight.shadow.camera.top = 26
  dirLight.shadow.camera.bottom = -26
  scene.add(dirLight)

  floorMesh = new THREE.Mesh(
    new THREE.PlaneGeometry(76, 62),
    new THREE.MeshStandardMaterial({ color: 0xf8fafc, roughness: 0.95 })
  )
  floorMesh.rotation.x = -Math.PI / 2
  floorMesh.receiveShadow = true
  scene.add(floorMesh)

  dynamicGroup = new THREE.Group()
  scene.add(dynamicGroup)

  applySceneTheme()
  rebuildSceneContents()
  setCameraPreset('overview', true)

  resizeObserver = new ResizeObserver(handleCanvasResize)
  resizeObserver.observe(container)

  const clock = new THREE.Clock()
  const animate = () => {
    rafId = requestAnimationFrame(animate)
    const elapsed = clock.getElapsedTime()

    if (cameraLerpActive && camera && controls) {
      camera.position.lerp(desiredCamPos, 0.12)
      controls.target.lerp(desiredTarget, 0.12)
      if (
        camera.position.distanceTo(desiredCamPos) < 0.08 &&
        controls.target.distanceTo(desiredTarget) < 0.08
      ) {
        camera.position.copy(desiredCamPos)
        controls.target.copy(desiredTarget)
        cameraLerpActive = false
      }
    }

    // Animate machine statuses
    for (const st of visibleStations.value) {
      const vis = stationMap.get(st.stationCode)
      if (!vis) continue
      const bulbMat = vis.statusBulb.material as THREE.MeshStandardMaterial

      if (st.status === 'RUNNING') {
        bulbMat.emissiveIntensity = 1.3 + Math.sin(elapsed * 3) * 0.25
        if (vis.animatedPart) {
          if (vis.animMode === 'spin') vis.animatedPart.rotation.y = elapsed * 2.2
          else if (vis.animMode === 'oscillate') vis.animatedPart.position.x = Math.sin(elapsed * 3.0) * 0.45
          else if (vis.animMode === 'stroke') vis.animatedPart.position.y = 1.4 + Math.sin(elapsed * 4.2) * 0.16
        }
      } else if (st.status === 'IDLE') {
        bulbMat.emissiveIntensity = 0.8 + Math.sin(elapsed * 2.0) * 0.55
      } else if (st.status === 'ALARM') {
        const flash = Math.sin(elapsed * 10) > 0 ? 2.4 : 0.25
        bulbMat.emissiveIntensity = flash
        const waveScale = 1 + ((elapsed * 1.4) % 1.0) * 0.55
        vis.alarmWave.scale.set(waveScale, waveScale, 1)
        ;(vis.alarmWave.material as THREE.MeshBasicMaterial).opacity = Math.max(0, 1 - ((elapsed * 1.4) % 1.0))
      } else {
        bulbMat.emissiveIntensity = 0.25
      }
    }

    // Animate conveyor carriers proportional to running ratio
    for (const item of lineRuntimes) {
      const speed = item.runtime.runningRatio > 0 ? 0.075 * item.runtime.runningRatio : 0
      const count = item.runtime.carriers.length
      for (let i = 0; i < count; i++) {
        const t = ((elapsed * speed + i / count) % 1 + 1) % 1
        const pt = item.runtime.curve.getPointAt(t)
        item.runtime.carriers[i].position.copy(pt)
        const cMat = item.runtime.carriers[i].material as THREE.MeshStandardMaterial
        if (item.runtime.isAlarm) {
          cMat.emissive.setHex(0xf43f5e)
          cMat.color.setHex(0xfb7185)
        } else {
          cMat.emissive.setHex(0x0284c7)
          cMat.color.setHex(0x38bdf8)
        }
      }
    }

    controls?.update()
    if (renderer && scene && camera) {
      renderer.render(scene, camera)
    }
  }
  animate()
}

function findStationFromPointer(evt: PointerEvent): MesStation | null {
  const container = mountRef.value
  if (!container || !camera || !dynamicGroup) return null
  const rect = container.getBoundingClientRect()
  pointerNdc.x = ((evt.clientX - rect.left) / rect.width) * 2 - 1
  pointerNdc.y = -((evt.clientY - rect.top) / rect.height) * 2 + 1
  raycaster.setFromCamera(pointerNdc, camera)
  const hits = raycaster.intersectObjects(dynamicGroup.children, true)
  for (const h of hits) {
    let curr: THREE.Object3D | null = h.object
    while (curr) {
      if (curr.userData?.stationCode) {
        return visibleStations.value.find((s) => s.stationCode === curr!.userData.stationCode) || null
      }
      curr = curr.parent
    }
  }
  return null
}

function onPointerMove(evt: PointerEvent) {
  const container = mountRef.value
  if (!container) return
  const st = findStationFromPointer(evt)
  hoveredStation.value = st
  if (st) {
    const rect = container.getBoundingClientRect()
    hoverPos.value = { x: evt.clientX - rect.left + 12, y: evt.clientY - rect.top - 10 }
  }
}

function onPointerDown(evt: PointerEvent) {
  cancelCameraLerp()
  pointerDownXY = { x: evt.clientX, y: evt.clientY }
}

function onPointerUp(evt: PointerEvent) {
  const dist = Math.hypot(evt.clientX - pointerDownXY.x, evt.clientY - pointerDownXY.y)
  if (dist > 6) return
  const st = findStationFromPointer(evt)
  if (st) {
    emit('select', st.stationCode)
  }
}

const sceneTopologyKey = computed(
  () => `${props.lineFilter}::${visibleStations.value.map((s) => s.stationCode).join(',')}`
)

watch(sceneTopologyKey, (newKey, oldKey) => {
  if (newKey === oldKey) return
  rebuildSceneContents()
  const [newFilter, newCodes] = newKey.split('::')
  const [oldFilter, oldCodes] = (oldKey || '').split('::')
  // Only re-frame camera when lineFilter switches or initial station list arrives
  if (newFilter !== oldFilter || (!oldCodes && Boolean(newCodes))) {
    setCameraPreset('overview')
  }
})

watch(
  () => [props.stations, props.selectedStationCode],
  () => {
    syncDynamicTelemetry()
  },
  { deep: true }
)

onMounted(() => {
  initThree()
  window.addEventListener('mes-theme-changed', applySceneTheme)
  document.addEventListener('fullscreenchange', onFullscreenChange)
  window.addEventListener('keydown', onKeyDown)
})

onBeforeUnmount(() => {
  cancelAnimationFrame(rafId)
  window.removeEventListener('mes-theme-changed', applySceneTheme)
  document.removeEventListener('fullscreenchange', onFullscreenChange)
  window.removeEventListener('keydown', onKeyDown)
  if (document.fullscreenElement === wrapRef.value && document.exitFullscreen) {
    void document.exitFullscreen().catch(() => {})
  }
  resizeObserver?.disconnect()
  controls?.dispose()
  if (dynamicGroup) disposeGroupResources(dynamicGroup)
  if (renderer) {
    renderer.dispose()
    renderer.domElement.remove()
  }
  stationMap.clear()
  lineRuntimes.length = 0
})
</script>

<template>
  <div
    ref="wrapRef"
    class="three-wrap"
    :class="{ 'is-fullscreen': isFullscreen }"
    :style="!isFullscreen && height ? { height } : undefined"
  >
    <!-- 顶部 3D 相机视角控制条 -->
    <div class="three-hud-top">
      <div class="hud-hint">
        <Compass :size="13" class="text-cyan" />
        <span>左键旋转 · 右键平移 · 滚轮缩放 · 点击 3D 设备查看工位控制</span>
      </div>
      <div class="hud-btns">
        <button class="btn btn-subtle btn-xs" @click="setCameraPreset('overview')">
          <RotateCcw :size="12" /> 全景视角
        </button>
        <button class="btn btn-subtle btn-xs" @click="setCameraPreset('top')">
          <Eye :size="12" /> 俯视视图
        </button>
        <button class="btn btn-primary btn-xs" :disabled="!selectedStationCode" @click="setCameraPreset('focus')">
          <Focus :size="12" /> 聚焦选中工位
        </button>
        <span class="hud-divider"></span>
        <button
          class="btn btn-subtle btn-xs"
          :title="isFullscreen ? '退出全屏 (Esc)' : '3D 大屏全屏展示'"
          @click="toggleFullscreen"
        >
          <Minimize2 v-if="isFullscreen" :size="12" />
          <Maximize2 v-else :size="12" />
          {{ isFullscreen ? '退出全屏' : '全屏显示' }}
        </button>
      </div>
    </div>

    <!-- 全屏模式下左下角当前工位态势浮窗 -->
    <div v-if="isFullscreen && selectedStationInfo" class="three-hud-bottom">
      <div class="fs-station-head">
        <span class="mono font-bold text-cyan">{{ selectedStationInfo.stationCode }}</span>
        <span class="fs-station-name">{{ selectedStationInfo.stationName }}</span>
        <span class="fs-station-status mono" :style="{ color: statusCss(selectedStationInfo.status) }">
          ● {{ selectedStationInfo.status }}
        </span>
      </div>
      <div class="fs-station-metrics mono">
        温度 {{ selectedStationInfo.currentTemp }}℃ · 扭矩 {{ selectedStationInfo.currentTorque }} N·m · 循环 #{{ selectedStationInfo.cycleCount }} · OK {{ selectedStationInfo.okQty ?? 0 }} / NG {{ selectedStationInfo.ngQty ?? 0 }}
      </div>
    </div>

    <!-- Three.js WebGL 挂载容器 -->
    <div
      ref="mountRef"
      class="three-canvas-host"
      :style="{ cursor: hoveredStation ? 'pointer' : 'grab' }"
      @pointermove="onPointerMove"
      @pointerdown="onPointerDown"
      @pointerup="onPointerUp"
      @wheel.passive="cancelCameraLerp"
      @pointerleave="hoveredStation = null"
    ></div>

    <!-- 鼠标悬停浮窗 -->
    <div
      v-if="hoveredStation"
      class="three-tooltip"
      :style="{ left: hoverPos.x + 'px', top: hoverPos.y + 'px' }"
    >
      <div class="tt-head">
        <span class="mono font-bold text-cyan">{{ hoveredStation.stationCode }}</span>
        <span class="tt-state mono">{{ hoveredStation.status }}</span>
      </div>
      <div class="tt-name">{{ hoveredStation.stationName }}</div>
      <div class="tt-metrics mono">
        {{ hoveredStation.currentTemp }}℃ · {{ hoveredStation.currentTorque }} N·m · OK {{ hoveredStation.okQty ?? 0 }} / NG {{ hoveredStation.ngQty ?? 0 }}
      </div>
    </div>
  </div>
</template>

<style scoped>
.three-wrap {
  position: relative;
  width: 100%;
  height: 465px;
  border-radius: 10px;
  overflow: hidden;
  border: 1px solid var(--border-subtle);
  background: var(--canvas-twin-bg);
}

.three-wrap:fullscreen,
.three-wrap.is-fullscreen {
  position: fixed;
  inset: 0;
  width: 100vw;
  height: 100vh;
  z-index: 3000;
  border-radius: 0;
  border: none;
}

.hud-divider {
  width: 1px;
  height: 14px;
  background: var(--border-subtle);
  margin: 0 2px;
}

.three-hud-bottom {
  position: absolute;
  left: 14px;
  bottom: 14px;
  z-index: 6;
  pointer-events: none;
  padding: 10px 14px;
  border-radius: 10px;
  background: var(--bg-card);
  border: 1px solid var(--border-accent);
  box-shadow: var(--shadow-card);
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.fs-station-head {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}

.fs-station-name {
  color: var(--text-primary);
  font-weight: 600;
}

.fs-station-status {
  font-size: 11.5px;
  font-weight: 700;
}

.fs-station-metrics {
  font-size: 11.5px;
  color: var(--text-secondary);
}

.three-canvas-host {
  width: 100%;
  height: 100%;
  touch-action: none;
  user-select: none;
}

.three-hud-top {
  position: absolute;
  top: 10px;
  left: 12px;
  right: 12px;
  z-index: 5;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  pointer-events: none;
  flex-wrap: wrap;
}

.hud-hint, .hud-btns {
  pointer-events: auto;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border-radius: 8px;
  background: var(--bg-card);
  border: 1px solid var(--border-subtle);
  box-shadow: var(--shadow-sm);
  font-size: 11.5px;
  color: var(--text-secondary);
}

.three-tooltip {
  position: absolute;
  z-index: 10;
  pointer-events: none;
  padding: 8px 10px;
  border-radius: 8px;
  background: var(--bg-card);
  border: 1px solid var(--border-accent);
  box-shadow: var(--shadow-card);
  min-width: 185px;
}

.tt-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
  font-size: 12px;
}

.tt-state {
  font-size: 10.5px;
  font-weight: 700;
  color: var(--text-primary);
}

.tt-name {
  font-size: 12px;
  color: var(--text-secondary);
  margin-top: 2px;
}

.tt-metrics {
  font-size: 11px;
  color: var(--text-muted);
  margin-top: 3px;
}
</style>
