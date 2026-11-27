<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import {
  Cpu,
  FileSearch,
  KeyRound,
  Plus,
  RefreshCw,
  Save,
  ShieldAlert,
  ShieldCheck,
  UserCheck,
  UserX,
  Users
} from 'lucide-vue-next'
import type { MachineAuthInfo, MesLine, SysAuditLogRow, SysRoleRow, SysUserRow } from '../types/mes'
import { mesApi } from '../api/mesApi'
import { useAuth } from '../composables/useAuth'

const props = defineProps<{
  lines: MesLine[]
}>()

const { hasPermission } = useAuth()
const canManage = hasPermission('action:iam:manage')

const subTab = ref<'users' | 'roles' | 'audit' | 'machine'>('users')
const users = ref<SysUserRow[]>([])
const roles = ref<SysRoleRow[]>([])
const auditLogs = ref<SysAuditLogRow[]>([])
const machineInfo = ref<MachineAuthInfo | null>(null)
const feedback = ref('')
const errMsg = ref('')

const ALL_PERMISSION_CATALOG = [
  { key: 'view:twin', label: '查看 · 2D车间数字孪生' },
  { key: 'view:telemetry', label: '查看 · 高频波形与断网续传' },
  { key: 'view:pyramid', label: '查看 · 三级配方与工艺链' },
  { key: 'view:workorder', label: '查看 · 工单排产与配方下发' },
  { key: 'view:route', label: '查看 · AntV X6 工艺路线' },
  { key: 'view:execution', label: '查看 · 上位机进出站与追溯' },
  { key: 'view:wip', label: '查看 · 扫码过站状态机终端' },
  { key: 'view:feeding', label: '查看 · 上料防错与振动盘监控' },
  { key: 'view:equipment', label: '查看 · 工装寿命与停机Andon' },
  { key: 'view:quality', label: '查看 · 质量FPY与OEE分析' },
  { key: 'view:iam', label: '查看 · 权限中心与审计日志' },
  { key: 'action:station:control', label: '操作 · 切换设备运行/告警状态' },
  { key: 'action:gateway:control', label: '操作 · 模拟边缘网关断网/恢复' },
  { key: 'action:feeding:load', label: '操作 · 上料防错扫码/补料/消耗' },
  { key: 'action:equipment:maintain', label: '操作 · 工装寿命校准与换新复位' },
  { key: 'action:andon:handle', label: '操作 · 停机Andon呼救响应与关闭' },
  { key: 'action:recipe:edit', label: '高危 · 增删改配方/工艺链校验/降级切换' },
  { key: 'action:route:edit', label: '高危 · 编辑与发布 X6 工艺路线' },
  { key: 'action:workorder:manage', label: '操作 · 创建工单/排产/下发全线配方' },
  { key: 'action:line:clear', label: '防错 · 产线清线防混料确认' },
  { key: 'action:wip:pass', label: '操作 · 扫码过站与批量赋码' },
  { key: 'action:wip:rework', label: '高危 · NG_HOLD 不良品返修放行(QE)' },
  { key: 'action:scada:sim', label: '操作 · 上位机进出站仿真采集' },
  { key: 'action:iam:manage', label: '管理 · 人员授权与角色权限修改' }
]

const userForm = reactive({
  id: null as number | null,
  empNo: '',
  displayName: '',
  password: '',
  badgeCode: '',
  lineScope: 'ALL',
  roleCodes: ['OPERATOR'] as string[]
})

const editingRolePerms = reactive<Record<number, string[]>>({})

async function loadAll() {
  errMsg.value = ''
  try {
    const [u, r, a, m] = await Promise.all([
      mesApi.listUsers(),
      mesApi.listRoles(),
      mesApi.listAuditLogs(),
      mesApi.getMachineAuthInfo()
    ])
    users.value = u
    roles.value = r
    auditLogs.value = a
    machineInfo.value = m
    r.forEach((role) => {
      editingRolePerms[role.id] = (role.permissions || '')
        .split(',')
        .map((s) => s.trim())
        .filter(Boolean)
    })
  } catch (err: any) {
    errMsg.value = err.message
  }
}

function editUser(u: SysUserRow) {
  userForm.id = u.id
  userForm.empNo = u.empNo
  userForm.displayName = u.displayName
  userForm.password = ''
  userForm.badgeCode = u.badgeCode || ''
  userForm.lineScope = u.lineScope || 'ALL'
  userForm.roleCodes = [...u.roles]
}

function resetUserForm() {
  userForm.id = null
  userForm.empNo = ''
  userForm.displayName = ''
  userForm.password = ''
  userForm.badgeCode = ''
  userForm.lineScope = 'ALL'
  userForm.roleCodes = ['OPERATOR']
}

async function submitUser() {
  feedback.value = ''
  errMsg.value = ''
  try {
    await mesApi.saveUser({
      id: userForm.id,
      empNo: userForm.empNo,
      displayName: userForm.displayName,
      password: userForm.password || undefined,
      badgeCode: userForm.badgeCode || null,
      lineScope: userForm.lineScope,
      roleCodes: userForm.roleCodes
    })
    feedback.value = `人员 [${userForm.empNo}] 权限配置已保存`
    resetUserForm()
    await loadAll()
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function toggleUser(u: SysUserRow) {
  feedback.value = ''
  errMsg.value = ''
  try {
    await mesApi.toggleUserStatus(u.id, !u.enabled)
    feedback.value = `账号 [${u.empNo}] 已${!u.enabled ? '启用' : '停用'}`
    await loadAll()
  } catch (err: any) {
    errMsg.value = err.message
  }
}

async function saveRolePerms(role: SysRoleRow) {
  feedback.value = ''
  errMsg.value = ''
  try {
    await mesApi.updateRolePermissions(role.id, editingRolePerms[role.id] || [])
    feedback.value = `角色 [${role.roleName}] 权限矩阵已即时生效`
    await loadAll()
  } catch (err: any) {
    errMsg.value = err.message
  }
}

onMounted(loadAll)
</script>

<template>
  <div class="iam-container">
    <!-- 顶部子导航条 -->
    <div class="panel iam-nav-panel">
      <div class="iam-nav-row">
        <div class="nav-pills">
          <button class="nav-pill" :class="{ active: subTab === 'users' }" @click="subTab = 'users'">
            <Users :size="14" /> 人员与产线数据域 ({{ users.length }})
          </button>
          <button class="nav-pill" :class="{ active: subTab === 'roles' }" @click="subTab = 'roles'">
            <KeyRound :size="14" /> 角色权限矩阵 (RBAC)
          </button>
          <button class="nav-pill" :class="{ active: subTab === 'audit' }" @click="subTab = 'audit'">
            <FileSearch :size="14" /> 关键操作与越权审计 ({{ auditLogs.length }})
          </button>
          <button class="nav-pill" :class="{ active: subTab === 'machine' }" @click="subTab = 'machine'">
            <Cpu :size="14" /> 设备双轨鉴权规范
          </button>
        </div>

        <button class="btn btn-subtle btn-xs" @click="loadAll">
          <RefreshCw :size="12" /> 刷新数据
        </button>
      </div>

      <div v-if="!canManage" class="alert-box info">
        <ShieldCheck :size="15" />
        <div>当前岗位仅具备查看审计权限（只读模式），新增人员、启停账号与调整权限矩阵需 <strong>ADMIN</strong> 角色授权。</div>
      </div>
      <div v-if="feedback" class="alert-box success">{{ feedback }}</div>
      <div v-if="errMsg" class="alert-box error">{{ errMsg }}</div>
    </div>

    <!-- ==================== 1. 人员与产线数据域管理 ==================== -->
    <div v-if="subTab === 'users'" class="users-grid">
      <div class="panel sub-panel" v-if="canManage">
        <div class="panel-header">
          <div class="header-title">
            <Plus :size="15" class="text-cyan" />
            <span>{{ userForm.id ? '编辑员工权限与数据域' : '新增员工 / 绑定 RFID 工牌' }}</span>
          </div>
          <button v-if="userForm.id" class="btn btn-subtle btn-xs" @click="resetUserForm">取消编辑</button>
        </div>

        <div class="form-stack">
          <div class="field-item">
            <span class="field-label">工号 (登录账号)</span>
            <input v-model="userForm.empNo" :disabled="Boolean(userForm.id)" class="input mono" placeholder="如 op03" />
          </div>
          <div class="field-item">
            <span class="field-label">姓名 / 岗位称谓</span>
            <input v-model="userForm.displayName" class="input" placeholder="如 刘工 (终检QE)" />
          </div>
          <div class="field-item">
            <span class="field-label">RFID 工牌卡号 (刷卡登录唯一码)</span>
            <input v-model="userForm.badgeCode" class="input mono" placeholder="如 RFID-OP-4003" />
          </div>
          <div class="field-item">
            <span class="field-label">{{ userForm.id ? '重置密码 (留空则保持原密码)' : '初始密码 (默认 123456)' }}</span>
            <input v-model="userForm.password" type="password" class="input mono" placeholder="123456" />
          </div>
          <div class="field-item">
            <span class="field-label">产线数据域隔离 (Line Scope)</span>
            <select v-model="userForm.lineScope" class="select mono">
              <option value="ALL">ALL · 全厂区所有产线可见可操作</option>
              <option v-for="l in props.lines" :key="l.lineCode" :value="l.lineCode">
                {{ l.lineCode }} · 仅限{{ l.lineName }}
              </option>
              <option value="LINE-SMT-01,LINE-ASM-02">LINE-SMT-01,LINE-ASM-02 · 仅限电子与装配线</option>
            </select>
          </div>
          <div class="field-item">
            <span class="field-label">分配岗位角色 (可多选)</span>
            <div class="role-checks">
              <label v-for="r in roles" :key="r.roleCode" class="role-check-chip">
                <input type="checkbox" :value="r.roleCode" v-model="userForm.roleCodes" />
                <span>{{ r.roleName }}</span>
              </label>
            </div>
          </div>

          <button class="btn btn-primary mt-1" @click="submitUser">
            <Save :size="14" /> {{ userForm.id ? '保存权限变更' : '创建并授权员工' }}
          </button>
        </div>
      </div>

      <div class="panel sub-panel" :style="!canManage ? 'grid-column: 1 / -1' : ''">
        <div class="panel-header">
          <div class="header-title">
            <Users :size="15" class="text-running" />
            <span>车间人员、工牌与产线数据隔离台账</span>
          </div>
        </div>
        <div class="table-wrap">
          <table class="data-table">
            <thead>
              <tr>
                <th>工号</th>
                <th>姓名</th>
                <th>RFID 工牌</th>
                <th>角色</th>
                <th>产线数据域</th>
                <th>状态</th>
                <th v-if="canManage">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="u in users" :key="u.id">
                <td class="mono font-bold text-cyan">{{ u.empNo }}</td>
                <td>{{ u.displayName }}</td>
                <td class="mono text-xs text-secondary">{{ u.badgeCode || '-' }}</td>
                <td>
                  <span v-for="rc in u.roles" :key="rc" class="badge badge-cyan mono mr-1">{{ rc }}</span>
                </td>
                <td>
                  <span class="badge mono" :class="u.lineScope === 'ALL' ? 'badge-running' : 'badge-idle'">
                    {{ u.lineScope }}
                  </span>
                </td>
                <td>
                  <span class="badge" :class="u.enabled ? 'badge-running' : 'badge-alarm'">
                    {{ u.enabled ? '启用' : '已停用' }}
                  </span>
                </td>
                <td v-if="canManage">
                  <div class="flex gap-1.5">
                    <button class="btn btn-subtle btn-xs" @click="editUser(u)">编辑</button>
                    <button
                      v-if="u.empNo !== 'admin'"
                      class="btn btn-xs"
                      :class="u.enabled ? 'btn-danger' : 'btn-success'"
                      @click="toggleUser(u)"
                    >
                      <UserX v-if="u.enabled" :size="11" />
                      <UserCheck v-else :size="11" />
                      <span>{{ u.enabled ? '停用' : '启用' }}</span>
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <!-- ==================== 2. 角色权限矩阵 ==================== -->
    <div v-else-if="subTab === 'roles'" class="roles-list">
      <div v-for="r in roles" :key="r.id" class="panel sub-panel">
        <div class="panel-header">
          <div>
            <div class="header-title">
              <span class="badge badge-cyan mono">{{ r.roleCode }}</span>
              <span>{{ r.roleName }}</span>
            </div>
            <div class="text-xs text-secondary mt-1">{{ r.description }}</div>
          </div>
          <button
            v-if="canManage && r.roleCode !== 'ADMIN'"
            class="btn btn-primary btn-xs"
            @click="saveRolePerms(r)"
          >
            <Save :size="12" /> 保存此角色权限
          </button>
          <span v-else-if="r.roleCode === 'ADMIN'" class="badge badge-neutral text-xs">系统超级角色不可裁剪</span>
        </div>

        <div class="perm-matrix">
          <label
            v-for="p in ALL_PERMISSION_CATALOG"
            :key="p.key"
            class="perm-item"
            :class="{
              'perm-checked': (editingRolePerms[r.id] || []).includes(p.key),
              'perm-danger': p.label.startsWith('高危') || p.label.startsWith('防错')
            }"
          >
            <input
              type="checkbox"
              :value="p.key"
              v-model="editingRolePerms[r.id]"
              :disabled="!canManage || r.roleCode === 'ADMIN'"
            />
            <span>{{ p.label }}</span>
          </label>
        </div>
      </div>
    </div>

    <!-- ==================== 3. 关键操作与越权审计日志 ==================== -->
    <div v-else-if="subTab === 'audit'" class="panel sub-panel">
      <div class="panel-header">
        <div>
          <div class="header-title">
            <ShieldAlert :size="16" class="text-amber" />
            <span>关键业务操作 &amp; 越权拦截审计台账 (Audit Trail)</span>
          </div>
          <div class="text-xs text-secondary mt-1">
            完整记录登录刷卡、配方变更、X6工艺发布、清线确认、NG_HOLD 返修放行以及所有 403 越权拦截日志
          </div>
        </div>
      </div>

      <div class="table-wrap">
        <table class="data-table">
          <thead>
            <tr>
              <th>时间</th>
              <th>操作人</th>
              <th>角色</th>
              <th>认证通道</th>
              <th>模块</th>
              <th>动作</th>
              <th>对象标识</th>
              <th>详情 / 拦截原因</th>
              <th>结果</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="log in auditLogs" :key="log.id">
              <td class="mono text-xs text-muted">{{ (log.createdAt || '').replace('T', ' ').slice(0, 19) }}</td>
              <td class="mono font-bold">{{ log.operatorEmpNo }} ({{ log.operatorName }})</td>
              <td class="mono text-xs">{{ log.operatorRoles }}</td>
              <td>
                <span class="badge badge-neutral mono">{{ log.authChannel }}</span>
              </td>
              <td>{{ log.moduleName }}</td>
              <td class="font-medium">{{ log.actionName }}</td>
              <td class="mono text-cyan text-xs">{{ log.targetKey || '-' }}</td>
              <td class="text-xs text-secondary">{{ log.detail }}</td>
              <td>
                <span
                  class="badge mono"
                  :class="log.resultStatus === 'SUCCESS' ? 'badge-running' : 'badge-alarm'"
                >
                  {{ log.resultStatus }}
                </span>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <!-- ==================== 4. 人机双轨鉴权规范 ==================== -->
    <div v-else class="panel sub-panel">
      <div class="panel-header">
        <div class="header-title">
          <Cpu :size="16" class="text-cyan" />
          <span>SCADA / LabVIEW / 边缘网关双轨鉴权接入指南</span>
        </div>
      </div>
      <div class="text-xs text-secondary">
        {{ machineInfo?.description }}
      </div>
      <div class="machine-box" v-if="machineInfo">
        <div class="mb-item">
          <span class="field-label">设备鉴权 Header</span>
          <code class="mono text-cyan">{{ machineInfo.headerName }}: {{ machineInfo.sampleToken }}</code>
        </div>
        <div class="mb-item">
          <span class="field-label">机台身份标识 Header (用于审计归属)</span>
          <code class="mono">{{ machineInfo.deviceIdHeader }}: EDGE-GW-SLV03</code>
        </div>
        <div class="mb-item">
          <span class="field-label">授权访问通道</span>
          <div class="flex gap-2 flex-wrap mt-1">
            <span v-for="p in machineInfo.allowedPaths" :key="p" class="badge badge-cyan mono">{{ p }}</span>
          </div>
        </div>
        <div class="mb-item">
          <span class="field-label">上位机调用示例 (无需人工 JWT 登录，永不过期)</span>
          <pre class="code-example mono">curl -X POST http://localhost:8080/api/scada-sim/site-in \
  -H "Content-Type: application/json" \
  -H "{{ machineInfo.headerName }}: {{ machineInfo.sampleToken }}" \
  -H "{{ machineInfo.deviceIdHeader }}: LABVIEW-030" \
  -d '{"lineCode":"LINE-SLV-03","siteNum":"030-0","trayId":"TRAY-09"}'</pre>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.iam-container {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.iam-nav-panel, .sub-panel {
  padding: 16px 18px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.iam-nav-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}

.nav-pills {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.nav-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 12px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
  background: var(--bg-subpanel);
  color: var(--text-secondary);
  font-size: 12.5px;
  font-weight: 500;
  cursor: pointer;
  transition: all 0.15s ease;
}

.nav-pill:hover {
  color: var(--text-primary);
  border-color: var(--border-strong);
}

.nav-pill.active {
  background: var(--accent-cyan-subtle);
  border-color: var(--border-accent);
  color: var(--accent-cyan);
  font-weight: 600;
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

.users-grid {
  display: grid;
  grid-template-columns: 330px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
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
  font-weight: 500;
}

.role-checks {
  display: flex;
  flex-direction: column;
  gap: 6px;
  background: var(--bg-subpanel);
  padding: 8px 10px;
  border-radius: 8px;
  border: 1px solid var(--border-subtle);
}

.role-check-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-primary);
  cursor: pointer;
}

.roles-list {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.perm-matrix {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 8px;
}

.perm-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 7px;
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  font-size: 12px;
  color: var(--text-secondary);
  cursor: pointer;
}

.perm-item.perm-checked {
  background: var(--accent-cyan-subtle);
  border-color: var(--border-accent);
  color: var(--text-primary);
  font-weight: 500;
}

.perm-item.perm-checked.perm-danger {
  background: var(--status-alarm-bg);
  border-color: var(--status-alarm-border);
  color: var(--text-alarm);
}

.table-wrap {
  overflow-x: auto;
}

.mr-1 { margin-right: 4px; }
.btn-xs { padding: 3px 8px; font-size: 11.5px; }

.machine-box {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.mb-item {
  background: var(--bg-subpanel);
  border: 1px solid var(--border-subtle);
  border-radius: 8px;
  padding: 10px 14px;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.code-example {
  margin: 4px 0 0 0;
  padding: 10px 12px;
  background: var(--bg-elevated);
  border: 1px solid var(--border-subtle);
  border-radius: 6px;
  font-size: 12px;
  color: var(--text-cyan);
  overflow-x: auto;
}

@media (max-width: 1060px) {
  .users-grid {
    grid-template-columns: 1fr;
  }
}
</style>
