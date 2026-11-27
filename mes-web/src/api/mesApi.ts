import type {
  ApiResponse,
  AuthUser,
  DemoAccount,
  GatewayStatus,
  MachineAuthInfo,
  MesAlarmCode,
  MesDowntimeAndon,
  MesFeedingHopper,
  MesFeedingLog,
  MesLine,
  MesPassLog,
  MesProcessExecHeader,
  MesProcessExecValue,
  MesProcessRoute,
  MesRecipeProduction,
  MesRecipeProductionSite,
  MesRecipeProject,
  MesRecipeSpec,
  MesReworkTicket,
  MesStation,
  MesToolingAsset,
  MesWipSn,
  MesWorkOrder,
  ProductionRecipeBundle,
  QualityAnalyticsDashboard,
  SpecSyncResponse,
  StationPassResponse,
  SysAuditLogRow,
  SysRoleRow,
  SysUserRow,
  TwinOverview,
  WaveformComparison
} from '../types/mes'
import { authToken, useAuth } from '../composables/useAuth'

async function request<T>(url: string, options?: RequestInit): Promise<T> {
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    ...((options?.headers as Record<string, string>) || {})
  }
  if (authToken.value && !headers['Authorization']) {
    headers['Authorization'] = `Bearer ${authToken.value}`
  }

  const resp = await fetch(url, {
    ...options,
    headers
  })

  let payload: ApiResponse<T> | null = null
  try {
    payload = (await resp.json()) as ApiResponse<T>
  } catch {
    payload = null
  }

  if (resp.status === 401 && !url.startsWith('/api/auth/login') && !url.startsWith('/api/auth/badge-login')) {
    useAuth().clearSession(payload?.message || '登录已过期或尚未授权，请先登录')
  }

  if (!resp.ok || !payload?.success) {
    throw new Error(payload?.message || `请求失败 (${resp.status})`)
  }
  return payload.data
}

export const mesApi = {
  getTwinOverview: () => request<TwinOverview>('/api/twin/overview'),

  updateStationStatus: (stationCode: string, status: string) =>
    request<MesStation>(`/api/twin/stations/${encodeURIComponent(stationCode)}/status?status=${status}`, {
      method: 'POST'
    }),

  listRoutes: () => request<MesProcessRoute[]>('/api/routes'),

  saveRoute: (body: {
    routeCode: string
    routeName: string
    productCode: string
    version: string
    graphJson: string
    stationSequence: string
  }) =>
    request<MesProcessRoute>('/api/routes', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  listWorkOrders: () => request<MesWorkOrder[]>('/api/work-orders'),

  createWorkOrder: (body: {
    woNo: string
    productCode: string
    productName: string
    lineCode: string
    routeCode: string
    planQty: number
    recipeProjectId?: number | null
    clearFlag?: string
    sortOrder?: number | null
  }) =>
    request<MesWorkOrder>('/api/work-orders', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  updateWorkOrderStatus: (woNo: string, status: string) =>
    request<MesWorkOrder>(`/api/work-orders/${encodeURIComponent(woNo)}/status?status=${status}`, {
      method: 'POST'
    }),

  listWip: () => request<MesWipSn[]>('/api/wip'),

  generateSn: (woNo: string, count = 5) =>
    request<MesWipSn[]>(`/api/wip/generate?woNo=${encodeURIComponent(woNo)}&count=${count}`, {
      method: 'POST'
    }),

  passStation: (body: {
    requestId: string
    sn: string
    stationCode: string
    result: 'PASS' | 'FAIL'
    defectCode?: string
    cycleMs?: number
    operatorId?: string
  }) =>
    request<StationPassResponse>('/api/wip/pass', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  reworkRelease: (sn: string) =>
    request<MesWipSn>(`/api/wip/${encodeURIComponent(sn)}/rework-release`, {
      method: 'POST'
    }),

  getSnTrace: (sn: string) => request<MesPassLog[]>(`/api/wip/${encodeURIComponent(sn)}/trace`),

  listRecentLogs: () => request<MesPassLog[]>('/api/wip/logs'),

  getGatewayStatus: () => request<GatewayStatus>('/api/telemetry/gateway/status'),

  setGatewayOffline: (offline: boolean) =>
    request<GatewayStatus>(`/api/telemetry/gateway/offline?offline=${offline}`, {
      method: 'POST'
    }),

  getWaveform: (stationCode = 'ST-SMT-02', rawPoints = 800, bucketPoints = 80) =>
    request<WaveformComparison>(
      `/api/telemetry/waveform?stationCode=${encodeURIComponent(stationCode)}&rawPoints=${rawPoints}&bucketPoints=${bucketPoints}`
    ),

  // ---- 三级配方体系 & 客户SPEC降级 ----
  listProductionRecipes: () => request<ProductionRecipeBundle[]>('/api/recipe-pyramid/production'),

  saveProductionRecipe: (body: { id?: number | null; recipeName: string; sleeveType: string; stationCodes: string[] }) =>
    request<MesRecipeProduction>('/api/recipe-pyramid/production', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  updateProductionSite: (siteRowId: number, body: { nextProcessNum: number | null; inspectionInterval: number }) =>
    request<MesRecipeProductionSite>(`/api/recipe-pyramid/production/site/${siteRowId}`, {
      method: 'PUT',
      body: JSON.stringify(body)
    }),

  checkProcessChain: (productionId: number) =>
    request<{ passed: boolean; processCheck: string; message: string; errors: string[] }>(
      `/api/recipe-pyramid/production/${productionId}/check`,
      { method: 'POST' }
    ),

  deleteProductionRecipe: (id: number) =>
    request<void>(`/api/recipe-pyramid/production/${id}`, { method: 'DELETE' }),

  listSpecRecipes: () => request<MesRecipeSpec[]>('/api/recipe-pyramid/spec'),

  saveSpecRecipe: (body: {
    id?: number | null
    specName: string
    recipeProductionId: number
    specificationNum: string
    mandrelDiameter: number
    designMilestone: string
    mode: string
  }) =>
    request<MesRecipeSpec>('/api/recipe-pyramid/spec', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  deleteSpecRecipe: (id: number) =>
    request<void>(`/api/recipe-pyramid/spec/${id}`, { method: 'DELETE' }),

  getSpecSyncParams: (specNum: string, lineCode = 'LINE-SLV-03') =>
    request<SpecSyncResponse>(
      `/api/recipe-pyramid/spec/${encodeURIComponent(specNum)}/sync-params?lineCode=${encodeURIComponent(lineCode)}`
    ),

  toggleCustomerDbMode: (lineCode: string, disconnected: boolean, localFallback: boolean) =>
    request<MesLine>(
      `/api/recipe-pyramid/customer-db/mode?lineCode=${encodeURIComponent(lineCode)}&disconnected=${disconnected}&localFallback=${localFallback}`,
      { method: 'POST' }
    ),

  listProjectRecipes: () => request<MesRecipeProject[]>('/api/recipe-pyramid/project'),

  saveProjectRecipe: (body: {
    id?: number | null
    projectName: string
    recipeSpecificationId: number
    projectReference: string
    sleeveLength: number
    isSiam: boolean
  }) =>
    request<MesRecipeProject>('/api/recipe-pyramid/project', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  deleteProjectRecipe: (id: number) =>
    request<void>(`/api/recipe-pyramid/project/${id}`, { method: 'DELETE' }),

  // ---- SCADA 配方下发、清线防混料、进出站与追溯 ----
  downrecipe: (woNo: string) =>
    request<{ workOrder: MesWorkOrder; specSource: string; scadaEndpoint: string; sitesArray: any[] }>(
      `/api/scada-sim/work-orders/${encodeURIComponent(woNo)}/downrecipe`,
      { method: 'POST' }
    ),

  updateWoSchedule: (woNo: string, body: { sortOrder?: number | null; clearFlag?: string; recipeProjectId?: number | null }) =>
    request<MesWorkOrder>(`/api/scada-sim/work-orders/${encodeURIComponent(woNo)}/schedule`, {
      method: 'PUT',
      body: JSON.stringify(body)
    }),

  confirmClearLine: (lineCode: string) =>
    request<MesLine>(`/api/scada-sim/lines/${encodeURIComponent(lineCode)}/confirm-clear`, {
      method: 'POST'
    }),

  siteIn: (body: { lineCode: string; siteNum: string; trayId: string; proKey?: string }) =>
    request<any>('/api/scada-sim/site-in', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  siteOut: (body: {
    lineCode: string
    siteNum: string
    barcode: string
    result: number
    resultDetail?: string
    trayId?: string
    lastProcess?: number
    lastStation?: string
    cycleTimeSec?: number
    processingTimeSec?: number
    stationDatas?: any[]
  }) =>
    request<any>('/api/scada-sim/site-out', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  siteInHeater: (body: { lineCode: string; siteNum: string; barcode: string }) =>
    request<any>('/api/scada-sim/site-in-heater', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  traceByBarcode: (barcode: string) =>
    request<{
      segments: any
      wip: MesWipSn | null
      records: { header: MesProcessExecHeader; values: MesProcessExecValue[] }[]
    }>(`/api/scada-sim/trace/${encodeURIComponent(barcode)}`),

  listRecentExecutions: () => request<MesProcessExecHeader[]>('/api/scada-sim/executions'),

  // ---- 身份认证、RBAC 与关键操作审计 ----
  login: (empNo: string, password: string) =>
    request<{ token: string; authChannel: string; user: AuthUser }>('/api/auth/login', {
      method: 'POST',
      body: JSON.stringify({ empNo, password })
    }),

  badgeLogin: (badgeCode: string) =>
    request<{ token: string; authChannel: string; user: AuthUser }>('/api/auth/badge-login', {
      method: 'POST',
      body: JSON.stringify({ badgeCode })
    }),

  listDemoAccounts: () => request<DemoAccount[]>('/api/auth/demo-accounts'),

  getMe: () => request<AuthUser>('/api/auth/me'),

  logout: () => request<void>('/api/auth/logout', { method: 'POST' }),

  listUsers: () => request<SysUserRow[]>('/api/iam/users'),

  saveUser: (body: {
    id?: number | null
    empNo: string
    displayName: string
    password?: string
    badgeCode?: string | null
    lineScope: string
    roleCodes: string[]
  }) =>
    request<SysUserRow>('/api/iam/users', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  toggleUserStatus: (id: number, enabled: boolean) =>
    request<any>(`/api/iam/users/${id}/status?enabled=${enabled}`, { method: 'PATCH' }),

  listRoles: () => request<SysRoleRow[]>('/api/iam/roles'),

  updateRolePermissions: (roleId: number, permissions: string[]) =>
    request<SysRoleRow>(`/api/iam/roles/${roleId}/permissions`, {
      method: 'PUT',
      body: JSON.stringify({ permissions })
    }),

  listAuditLogs: () => request<SysAuditLogRow[]>('/api/iam/audit-logs'),

  getMachineAuthInfo: () => request<MachineAuthInfo>('/api/iam/machine-auth-info'),

  // ---- 上料防错与振动盘监控 ----
  listFeedingHoppers: () => request<MesFeedingHopper[]>('/api/feeding/hoppers'),

  listFeedingLogs: () => request<MesFeedingLog[]>('/api/feeding/logs'),

  verifyAndLoadFeeding: (body: {
    hopperCode: string
    materialCode: string
    batchNo?: string
    supplierCode?: string
    specNum?: string
    productionDate?: string
    addQty: number
  }) =>
    request<{ verifyResult: 'OK' | 'NG'; message: string; hopper: MesFeedingHopper; log: MesFeedingLog }>(
      '/api/feeding/verify-load',
      {
        method: 'POST',
        body: JSON.stringify(body)
      }
    ),

  consumeFeeding: (hopperCode: string, cycles = 5) =>
    request<MesFeedingHopper>(
      `/api/feeding/hoppers/${encodeURIComponent(hopperCode)}/consume?cycles=${cycles}`,
      { method: 'POST' }
    ),

  clearFeeding: (hopperCode: string) =>
    request<MesFeedingHopper>(
      `/api/feeding/hoppers/${encodeURIComponent(hopperCode)}/clear`,
      { method: 'POST' }
    ),

  // ---- 工装模具寿命健康与 Andon 停机 ----
  listToolings: () => request<MesToolingAsset[]>('/api/equipment/toolings'),

  useTooling: (toolCode: string, cycles = 200) =>
    request<MesToolingAsset>(
      `/api/equipment/toolings/${encodeURIComponent(toolCode)}/use?cycles=${cycles}`,
      { method: 'POST' }
    ),

  replaceTooling: (toolCode: string, body: { snNo: string; maxTimes?: number | null }) =>
    request<MesToolingAsset>(
      `/api/equipment/toolings/${encodeURIComponent(toolCode)}/replace`,
      {
        method: 'POST',
        body: JSON.stringify(body)
      }
    ),

  listAlarmCodes: () => request<MesAlarmCode[]>('/api/equipment/alarm-codes'),

  listAndonRecords: () => request<MesDowntimeAndon[]>('/api/equipment/andon'),

  triggerAndon: (body: {
    lineCode?: string
    stationCode: string
    alarmCode: string
    downType: string
    downReason?: string
  }) =>
    request<MesDowntimeAndon>('/api/equipment/andon/trigger', {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  ackAndon: (id: number) =>
    request<MesDowntimeAndon>(`/api/equipment/andon/${id}/ack`, { method: 'POST' }),

  resolveAndon: (id: number, solutionNote: string) =>
    request<MesDowntimeAndon>(`/api/equipment/andon/${id}/resolve`, {
      method: 'POST',
      body: JSON.stringify({ solutionNote })
    }),

  // ---- 质量 FPY / OEE 分析与单站返修报废闭环 ----
  getQualityAnalytics: () => request<QualityAnalyticsDashboard>('/api/quality/analytics'),

  listReworkTickets: () => request<MesReworkTicket[]>('/api/quality/tickets'),

  reworkDisposition: (sn: string, body: { targetStation?: string; remark?: string }) =>
    request<MesWipSn>(`/api/quality/wip/${encodeURIComponent(sn)}/rework-disposition`, {
      method: 'POST',
      body: JSON.stringify(body)
    }),

  scrapWip: (sn: string, reason: string) =>
    request<MesWipSn>(`/api/quality/wip/${encodeURIComponent(sn)}/scrap`, {
      method: 'POST',
      body: JSON.stringify({ reason })
    })
}
