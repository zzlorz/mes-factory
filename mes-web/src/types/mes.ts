export interface MesLine {
  id: number
  lineCode: string
  lineName: string
  workshopCode: string
  status: string
  taktTimeSec: number
  oeeTarget: number
  lineNum?: string
  customerDbStatus?: string
  localDbFallback?: string
  clearLineConfirmed?: boolean
}

export interface MesStation {
  id: number
  stationCode: string
  stationName: string
  lineCode: string
  stationType: string
  protocolType: string
  endpointUrl: string
  posX: number
  posY: number
  status: 'RUNNING' | 'IDLE' | 'ALARM' | 'OFFLINE'
  currentTemp: number
  currentTorque: number
  cycleCount: number
  processNum?: number
  nextProcessNum?: number | null
  siteCategory?: string
  defaultUse?: boolean
  inspectionInterval?: number
  okQty?: number
  ngQty?: number
  updatedAt?: string
}

export interface TwinOverview {
  kpis: {
    oeePercent: number
    yieldPercent: number
    runningStations: number
    alarmStations: number
    totalStations: number
    totalOutput: number
    totalNg: number
    activeWipCount: number
  }
  lines: MesLine[]
  stations: MesStation[]
}

export interface MesProcessRoute {
  id: number
  routeCode: string
  routeName: string
  productCode: string
  version: string
  isActive: boolean
  graphJson: string
  stationSequence: string
  updatedAt?: string
}

export interface MesWorkOrder {
  id: number
  woNo: string
  productCode: string
  productName: string
  lineCode: string
  routeCode: string
  planQty: number
  completedQty: number
  ngQty: number
  status: string
  recipeProjectId?: number | null
  clearFlag?: string
  sortOrder?: number | null
  firstDate?: string | null
  finishDate?: string | null
  version: number
  createdAt?: string
}

export interface MesWipSn {
  id: number
  sn: string
  woNo: string
  routeCode: string
  currentStation: string | null
  nextStation: string | null
  state: 'INIT' | 'IN_PROCESS' | 'NG_HOLD' | 'DONE' | 'SCRAP'
  lastResult: string
  trayId?: string | null
  finishFlag?: string
  okFlag?: string
  scrapFlag?: string
  scrapReason?: string | null
  reworkCount?: number
  version: number
  updatedAt?: string
}

export interface MesPassLog {
  id: number
  requestId: string
  sn: string
  woNo: string
  stationCode: string
  fromState: string
  toState: string
  result: string
  defectCode: string | null
  cycleMs: number
  operatorId: string
  createdAt?: string
}

export interface StationPassResponse {
  idempotentHit: boolean
  requestId: string
  sn: string
  woNo: string
  stationCode: string
  fromState: string
  toState: string
  nextStation: string | null
  result: string
  message: string
}

export interface GatewayStatus {
  gatewayOffline: boolean
  bufferedCount: number
  lastFlushCount: number
  wsClients: number
}

export interface WaveformPoint {
  t: number
  v: number
}

export interface WaveformComparison {
  stationCode: string
  rawPoints: number
  compressedPoints: number
  compressionRatioPercent: number
  rawSeries: WaveformPoint[]
  compressedSeries: WaveformPoint[]
}

export interface MesRecipeProduction {
  id: number
  recipeName: string
  sleeveType: string
  processCheck: string
  checkMessage: string | null
}

export interface MesRecipeProductionSite {
  id: number
  recipeProductionId: number
  siteId: number
  siteNum: string
  siteName: string
  processNum: number
  nextProcessNum: number | null
  inspectionInterval: number
}

export interface ProductionRecipeBundle {
  recipe: MesRecipeProduction
  sites: MesRecipeProductionSite[]
}

export interface MesRecipeSpec {
  id: number
  specName: string
  recipeProductionId: number
  specificationNum: string
  mandrelDiameter: number
  designMilestone: string
  mode: string
}

export interface MesRecipeProject {
  id: number
  projectName: string
  recipeSpecificationId: number
  projectReference: string
  sleeveLength: number
  isSiam: boolean
}

export interface SpecSyncResponse {
  specificationNum: string
  source: string
  customerDbDisconnected: boolean
  localDbFallback: boolean
  parameters: {
    id: number
    processNumber: number
    parameterName: string
    parameterValueText: string | null
    parameterValueDecimal: number | null
    parameterValueNumber: number | null
    unit: string
  }[]
  materials: {
    id: number
    processNumber: number
    supplierMaterialNumber: string | null
    internalMaterialNumber: string | null
    shelfLifeInDays: number
  }[]
}

export interface BarcodeSegments {
  designMilestone: string
  productionLocation: string
  specNo: string
  projectReference: string
  productionDate: string
  productionDateFormatted: string
  lineMachineNumber: string
  consecutiveNumber: string
  barcodeSleeve: string
  sleeveSegmentNumber: string | null
}

export interface MesProcessExecHeader {
  id: number
  traceBucket: string
  barcodeSleeve: string
  specNumber: string
  projectReference: string
  designMilestone: string
  stationMachine: string
  processStep: string
  processStepNum: number
  result: number
  resultDetail: string
  cycleTimeSec: number
  processingTimeSec: number
  trayId: string | null
  createdAt: string
}

export interface MesProcessExecValue {
  id: number
  headerId: number
  parameterName: string
  parameterType: string
  parameterUnit: string
  parameterValueText: string | null
  parameterValueDecimal: number | null
  parameterValueNumber: number | null
  parameterValueBoolean: boolean | null
  valueResult: string
}

export interface ApiResponse<T> {
  success: boolean
  code: string
  message: string
  data: T
  timestamp: string
}

export interface AuthUser {
  id: number
  empNo: string
  displayName: string
  badgeCode?: string | null
  lineScope: string
  authChannel?: string
  roles: string[]
  roleNames?: string[]
  permissions: string[]
}

export interface DemoAccount {
  empNo: string
  displayName: string
  badgeCode: string
  lineScope: string
  roles: string[]
  roleNames: string[]
}

export interface SysUserRow {
  id: number
  empNo: string
  displayName: string
  badgeCode?: string | null
  lineScope: string
  enabled: boolean
  lastLoginAt?: string | null
  createdAt?: string
  roles: string[]
  roleNames: string[]
  permissions: string[]
}

export interface SysRoleRow {
  id: number
  roleCode: string
  roleName: string
  description?: string
  permissions: string
}

export interface SysAuditLogRow {
  id: number
  operatorEmpNo: string
  operatorName: string
  operatorRoles: string
  authChannel: string
  moduleName: string
  actionName: string
  targetKey?: string
  detail?: string
  clientIp?: string
  resultStatus: 'SUCCESS' | 'DENIED' | 'FAILED'
  createdAt: string
}

export interface MachineAuthInfo {
  headerName: string
  deviceIdHeader: string
  sampleToken: string
  allowedPaths: string[]
  description: string
}


export interface MesFeedingHopper {
  id: number
  hopperCode: string
  hopperName: string
  lineCode: string
  stationCode: string
  feederType: 'HOPPER' | 'SIDE_PLATE' | 'REEL'
  materialCode: string
  materialName: string
  currentBatch: string | null
  supplierCode: string | null
  useQty: number
  nowQty: number
  maxQty: number
  remindQty: number
  warningQty: number
  shutdownQty: number
  status: 'NORMAL' | 'REMIND' | 'WARNING' | 'SHUTDOWN'
  updatedAt?: string
}

export interface MesFeedingLog {
  id: number
  hopperCode: string
  lineCode: string
  stationCode: string
  actionType: 'LOAD' | 'CONSUME' | 'CLEAR' | 'POKA_YOKE_NG'
  specNum?: string | null
  materialCode: string
  scanBatch?: string | null
  supplierCode?: string | null
  qtyDelta: number
  qtyAfter: number
  verifyResult: 'OK' | 'NG'
  verifyMessage?: string | null
  operatorId?: string | null
  createdAt?: string
}

export interface MesToolingAsset {
  id: number
  toolCode: string
  toolName: string
  toolType: string
  lineCode: string
  stationCode: string
  snNo: string
  nowTimes: number
  maxTimes: number
  warnRatioPercent: number
  installDate: string
  expireDate: string
  healthStatus: 'HEALTHY' | 'ADVENT' | 'EXPIRED'
  updatedAt?: string
}

export interface MesAlarmCode {
  id: number
  lineCode: string
  alarmCode: string
  alarmName: string
  severity: 'INFO' | 'WARN' | 'CRITICAL'
  solution: string
}

export interface MesDowntimeAndon {
  id: number
  lineCode: string
  stationCode: string
  alarmCode: string
  alarmName: string
  downType: 'EQUIPMENT' | 'MATERIAL' | 'TOOLING' | 'QUALITY'
  downReason?: string | null
  startTime: string
  endTime?: string | null
  durationSec: number
  andonStatus: 'OPEN' | 'ACK' | 'RESOLVED'
  solutionNote?: string | null
  reportedBy: string
  resolvedBy?: string | null
}

export interface MesReworkTicket {
  id: number
  sn: string
  woNo: string
  lineCode: string
  stationCode: string
  defectCode: string
  defectDesc?: string | null
  disposition: 'REWORK' | 'SCRAP'
  ticketStatus: 'PENDING' | 'RELEASED' | 'SCRAPPED'
  createdBy: string
  closedBy?: string | null
  remark?: string | null
  createdAt?: string
  closedAt?: string | null
}

export interface QualityAnalyticsDashboard {
  summary: {
    fpyPercent: number
    oeePercent: number
    totalOutput: number
    totalNg: number
    scrapCount: number
    ngHoldCount: number
    ppm: number
    totalDowntimeMin: number
    pendingTicketCount: number
  }
  lineMetrics: {
    lineCode: string
    lineName: string
    oeeTarget: number
    oeeActual: number
    fpyActual: number
    completedQty: number
    ngQty: number
    scrapQty: number
    downtimeMin: number
  }[]
  dailyTrend: {
    date: string
    passCount: number
    failCount: number
    fpyPercent: number
  }[]
  defectPareto: {
    defectCode: string
    count: number
    percent: number
  }[]
  downtimePareto: {
    downType: string
    count: number
    durationMin: number
  }[]
  ngHoldWips: MesWipSn[]
  tickets: MesReworkTicket[]
}

export type TabKey =
  | 'home'
  | 'twin'
  | 'twin3d'
  | 'equipment'
  | 'quality'
  | 'pyramid'
  | 'workorder'
  | 'execution'
  | 'feeding'
  | 'route'
  | 'wip'
  | 'telemetry'
  | 'iam'
