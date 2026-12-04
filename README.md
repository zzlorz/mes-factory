# 智造 MES 工业全栈协同平台 (L1–L3)

面向离散与流水线混合制造车间的 **MES（制造执行系统）全栈平台**，围绕工业 L1/L2 设备边缘采集与 L3 制造执行管理构建，提供从 **2D/3D 数字孪生可视化**、**三级配方与工艺路线编排**、**工单防错执行与 20 位条码追溯** 到 **工装寿命/Andon 停机闭环、FPY/OEE 质量分析与 RBAC 安全审计** 的完整业务闭环。

系统当前内置 3 条示范产线协同运行：
- **`LINE-SLV-03`（空气衬套 3 号线）**：U 型双层主线与 NOK 不良品分选支线
- **`LINE-SMT-01`（电子 SMT 贴片线）**：上料、贴片、AOI、ICT 与包装全自动流水线
- **`LINE-ASM-02`（精密模组装配线）**：装配、老化试验与包装工段

---

## 技术栈

| 层级 | 核心技术与依赖 |
| --- | --- |
| **前端控制台** | Vue `3.5.13` · TypeScript `5.6.2` · Vite `6.0.0` · Three.js `0.187.0` · AntV X6 `2.18.1` · Lucide Icons |
| **后端服务** | Java `17` · Spring Boot `3.2.5`（Web · Data JPA · WebSocket · Validation）· HikariCP · MySQL Connector/J |
| **数据库与脚本** | MySQL `5.7+`（`utf8mb4`，库名 `mes_factory`） |
| **安全与实时通信** | JWT 双通道用户鉴权（工号口令 / RFID 刷卡）· L1/L2 设备 `X-Device-Token` M2M 鉴权 · WebSocket `/ws/telemetry` |

---

## 目录结构

```text
factory-project/
├── README.md                                  # 项目说明文档
├── sql/                                       # MySQL 5.7+ 建表与扩展数据脚本
│   ├── init_mes.sql                           # 核心库表（产线、工位、工艺路线、工单、WIP、过站流水、时序采样）
│   ├── upgrade_recipe_mes.sql                 # 三级配方、客户 SPEC 本地降级缓存、清线防混料与分工序追溯扩展
│   ├── upgrade_auth_rbac.sql                  # 用户、RBAC 五角色矩阵、产线数据域与审计日志扩展
│   └── upgrade_mes_extensions.sql             # 上料防错与振动盘、工装寿命与 Andon 停机、质量返工/报废扩展
├── mes-backend/                               # Spring Boot 3.2.5 后端服务（默认端口 8080）
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/factory/mes/
│       │   ├── config/                        # 启动种子数据 AuthSeedInitializer、CORS、WebSocketConfig
│       │   ├── controller/                    # 12 个 REST API 控制器
│       │   ├── dto/                           # 请求与响应数据传输对象
│       │   ├── entity/                        # JPA 数据实体
│       │   ├── repository/                    # Spring Data JPA 仓储层
│       │   ├── security/                      # JWT 工具、双通道 AuthInterceptor、@RequirePermission
│       │   ├── service/                       # 核心业务领域服务（状态机、配方链、SCADA 执行、边缘网关等）
│       │   ├── util/                          # 条码生成工具
│       │   └── websocket/                     # WebSocket 实时遥测广播处理器
│       ├── main/resources/application.yml     # 端口、MySQL 数据源、JWT 与设备密钥配置
│       └── test/java/com/factory/mes/         # 安全与核心业务逻辑单元测试
└── mes-web/                                   # Vue 3 + TypeScript 前端工程（默认端口 5173）
    ├── package.json
    ├── vite.config.ts                         # Vite 开发服务器与 /api、/ws 反向代理配置
    └── src/
        ├── App.vue                            # 主壳层（悬浮可折叠侧边栏、页签管理、亮/暗主题切换、WS 同步）
        ├── api/                               # 前端 REST API 封装
        ├── composables/                       # 登录态、RBAC 权限与产线数据域校验 (useAuth.ts)
        ├── types/                             # TypeScript 领域类型定义 (mes.ts)
        └── components/                        # 14 个功能视图与交互组件
```

---

## 核心功能模块

### 1. 生产总控与操作交互壳层（`App.vue` · `DashboardHomePanel.vue`）
- **控制台首页（`DashboardHomePanel.vue`）**：汇总 OEE、直通良率（FPY）、在线工位、在产工单与待处置告警 5 维 KPI，内嵌 **Three.js 3D 产线实时监控卡片**（支持产线过滤、工位点击遥测条与全屏预览），并提供 9 步标准作业快速导航、授权产线健康矩阵、在产工单进度、即时异常待办中心与快捷入口。
- **高效作业工作台壳层（`App.vue`）**：
  - **悬浮延时折叠侧边栏**：左侧导航默认折叠为图标栏，支持点击展开/收起，以及鼠标滑入延时展开（`180ms`）、移开延时折叠（`320ms`）、`Esc` 收起与点击内容区收起。
  - **多页签快捷切换**：顶部展示已打开页面页签栏（`控制台首页` 常驻），支持一键切换、单页签关闭与“关闭其他”。
  - **亮/暗工业主题同步**：支持 `light` / `dark` 一键切换，并通过 `mes-theme-changed` 事件驱动 Canvas / SVG / 3D 场景灯光与背景实时联动。

### 2. 车间监视与数字孪生
- **3D 车间数字孪生（`WorkshopTwin3DCanvas.vue`）**：
  - 基于 **Three.js** 构建多产线台区、发光边框状态轨、`TubeGeometry` 传送带与随产线在线率动态调速的物料载具滑块。
  - 按工位类型（`EXT` 挤出机、`COR` 缠绕滚筒、`CON`/`AGING` 热处理炉、`SMT`/`AOI`/`SI` 龙门、`ICT`/`EOL` 测试压机及通用机柜）生成 3D 设备模型与运行部件动画，配合角柱三色安灯、告警地面扩散波纹、青色选中光环与高分辨率 3D 悬浮 HUD 遥测卡实时呈现设备状态。
  - 支持 `OrbitControls` 自由旋转/平移/缩放、预设视角切换（全景视图、俯视视图、聚焦选中工位）、射线悬停提示与点击选站，内置 **全屏显示**（原生 Fullscreen API + 视口固定全屏回退 + 全屏左下角选中工位态势浮窗）。
- **2D 车间数字孪生（`WorkshopTwinView.vue`）**：SVG 产线布局（含 SLV-03 U 型回路与 SMT/ASM 流水线）、2D 组态与 3D Three.js 双模式一键切换、右侧工位详情面板与 PLC 状态联动控制（`RUNNING` / `IDLE` / `ALARM`）。
- **工装寿命与停机 Andon（`EquipmentAndonPanel.vue` / `EquipmentHealthAndonService.java`）**：监控工装模具使用次数与到期阈值预警（健康/临期/超期），维护标准故障代码库并支持现场 Andon 停机触发、响应与解决闭环。
- **质量 FPY 与 OEE 分析（`QualityAnalyticsPanel.vue` / `QualityAnalyticsService.java`）**：统计各产线 OEE/FPY 指标对标、良率趋势、缺陷 Pareto 分布及单站返工/报废处置闭环。
- **高频波形与断网续传（`TelemetryWaveformPanel.vue` / `EdgeTelemetryService.java`）**：模拟边缘网关周期采集与 WebSocket `/ws/telemetry` 实时广播；支持切换“断网模式”进入本地缓存队列，恢复在线后执行批量续传落库（Store & Forward），并通过原生 Canvas 实现高频波形及 Min-Max 包络压缩展示。

### 3. 工艺配方与工单排产
- **三级配方与工艺链（`RecipePyramidPanel.vue` / `RecipePyramidService.java`）**：实现 `Production → Spec → Project` 三级配方金字塔、客户库容灾降级切换与 5 大工艺链参数约束校验。
- **工单排产与配方下发（`WorkOrderPanel.vue` / `WorkOrderService.java`）**：支持工单新建、优先级排产、换单清线防混料标识控制、WIP 条码批量赋码与 SCADA 全线配方下发。
- **AntV X6 工艺路线编排（`ProcessRouteDesigner.vue` / `ProcessRouteService.java`）**：基于 `@antv/x6` 的有向无环图（DAG）可视化工艺路径拖拽编排、拓扑排序编译前置工序并持久化至 MySQL。

### 4. 生产执行与追溯台
- **上位机进出站与追溯（`ScadaExecutionTracePanel.vue` / `LineExecutionService.java`）**：模拟 SCADA/LabVIEW 上位机 20 位条码首站进站打码、多工序分库路由、烘烤保温时长校验及工艺执行数值追溯。
- **上料防错与振动盘（`FeedingPokaYokePanel.vue` / `FeedingPokaYokeService.java`）**：扫描物料条码与 Spec/保质期防错校验，实时监控振动盘三级料位预警（`NORMAL` / `WARNING` / `SHUTDOWN`）与缺料停机联锁。
- **扫码过站状态机终端（`WipPassTerminal.vue` / `WipStateMachineService.java`）**：基于 `request_id` 唯一键实现重复扫码幂等防重；基于 `SELECT ... FOR UPDATE` 行锁 + `@Version` 乐观锁保障并发过站安全；严格校验 `INIT -> IN_PROCESS -> NG_HOLD / DONE` 状态跃迁与防跳站拦截。

### 5. 安全治理与权限审计（`IamManagementPanel.vue` · `AuthService.java` · `AuditService.java`）
- **人机双轨鉴权**：
  - **人工端（JWT）**：支持工号密码登录与 RFID 工牌刷卡交接班登录，校验账号启用状态、角色权限注解 `@RequirePermission` 与产线数据域（`lineScope`）。
  - **设备端（M2M）**：面向边缘网关、SCADA 与扫码终端提供 `X-Device-Token` + `X-Device-Id` 通道，严格限制仅可访问现场采集与过站相关接口。
- **合规安全审计**：记录登录/登出、高危操作及越权拦截事件，支持审计追踪查询与用户/角色管理。

---

## 标准产线作业流程（9 步 SOP）

系统控制台首页内置 9 步产线标准作业导航条，按岗位职责衔接全制造链路：

1. **01 工装与设备点检**（`PE / 班长`）➔ 核查工装寿命、点检设备并消除遗留 Andon
2. **02 工艺与三级配方**（`PE`）➔ 校验 Production / Spec / Project 三级配方与工艺链约束
3. **03 工单排产与下发**（`PMC`）➔ 排产下发工单、配置清线标志并批量生成 WIP 条码
4. **04 上料防错与备料**（`操作员`）➔ 校验 Spec 物料批次与保质期，确认振动盘料位正常
5. **05 清线与进出站执行**（`操作员`）➔ 完成换单清线解锁，触发上位机首站打码与分工序路由
6. **06 扫码过站状态机**（`操作员`）➔ 逐站扫码过站执行幂等校验、防跳站控制与采集落库
7. **07 停机 Andon 闭环**（`PE / 操作员`）➔ 异常停机触发 Andon 呼叫、定位故障代码并响应恢复
8. **08 不良返修与报废**（`QE`）➔ 对 `NG_HOLD` 隔离在制品执行返修评估、放行重投或报废处置
9. **09 权限与合规审计**（`ADMIN / QE`）➔ 维护角色权限与产线域隔离并审计关键变更日志

---

## 内置演示账号与权限说明

后端启动时由 `AuthSeedInitializer` 自动初始化以下 5 类角色与 6 个演示账号（初始口令均为 **`123456`**）：

| 工号 (`empNo`) | 姓名/岗位 | 角色 (`roleCode`) | RFID 工牌码 (`badgeCode`) | 产线数据域 (`lineScope`) | 典型职责权限 |
| --- | --- | --- | --- | --- | --- |
| `admin` | 系统管理员 | `ADMIN` | `RFID-ADMIN-0001` | `ALL` | 全厂区全模块配置、设备与网关控制、用户授权与安全审计 |
| `pe01` | 张工 (PE工艺) | `PE` | `RFID-PE-1001` | `ALL` | AntV X6 工艺路线编排、三级配方配置、孪生监控、工装/Andon 维护 |
| `pmc01` | 李调度 (PMC计划) | `PMC` | `RFID-PMC-2001` | `ALL` | 工单排产优先级、清线控制标志设定、下达开工与配方下发 |
| `qe01` | 王工 (QE质量) | `QE` | `RFID-QE-3001` | `ALL` | 质量 FPY/OEE 分析、`NG_HOLD` 不良品返修放行、配方微调与审计查看 |
| `op01` | 陈师傅 (衬套线班长) | `OPERATOR` | `RFID-OP-4001` | `LINE-SLV-03` | 仅限 `LINE-SLV-03` 内清线确认、上位机仿真、扫码过站、上料与 Andon |
| `op02` | 赵师傅 (SMT电子线) | `OPERATOR` | `RFID-OP-4002` | `LINE-SMT-01,LINE-ASM-02` | 仅限 `LINE-SMT-01` / `LINE-ASM-02` 内现场生产执行与扫码过站 |

---

## 本地安装与启动指南

### 环境要求
- **JDK**：17+
- **Maven**：3.8+
- **Node.js / pnpm**：Node.js 18+，推荐使用 `pnpm`
- **MySQL**：5.7+（运行在 `localhost:3306`）

### 1. 初始化 MySQL 数据库
默认数据源配置位于 [application.yml](mes-backend/src/main/resources/application.yml)（库名 `mes_factory`，用户名 `root`，密码读取环境变量 `MES_DB_PASSWORD`，默认 `123456`）。按以下顺序导入基础与扩展脚本：

```bash
mysql --default-character-set=utf8mb4 -u root -p123456 < sql/init_mes.sql
mysql --default-character-set=utf8mb4 -u root -p123456 < sql/upgrade_recipe_mes.sql
mysql --default-character-set=utf8mb4 -u root -p123456 < sql/upgrade_auth_rbac.sql
mysql --default-character-set=utf8mb4 -u root -p123456 < sql/upgrade_mes_extensions.sql
```

### 2. 启动后端服务 (`http://localhost:8080`)
```bash
cd mes-backend
mvn spring-boot:run
```
或打包后运行：
```bash
cd mes-backend
mvn clean package
java -jar target/mes-backend-1.0.0.jar
```

### 3. 启动前端开发服务 (`http://localhost:5173`)
```bash
cd mes-web
pnpm install
pnpm dev
```
> 说明：[vite.config.ts](mes-web/vite.config.ts) 已配置将 `/api` 代理至 `http://localhost:8080`，将 `/ws` 代理至 `ws://localhost:8080`。

---

## 核心接口分组与 WebSocket 端点

| 模块分类 | 路由前缀 / 端点 | 说明 |
| --- | --- | --- |
| **认证与会话** | `/api/auth` | 工号密码登录（`/login`）、RFID 刷卡（`/badge-login`）、演示账号列表（`/demo-accounts`）、当前档案（`/me`）、退出（`/logout`） |
| **数字孪生监控** | `/api/twin` | 全厂/授权产线总览、产线健康指标、工位状态与遥测联动 |
| **设备与 Andon** | `/api/equipment` | 工装模具台账与寿命维护、故障对策库、Andon 停机触发与闭环 |
| **质量 FPY/OEE** | `/api/quality` | OEE/FPY 统计、不良趋势 Pareto、返工与报废工单处置 |
| **遥测与边缘网关** | `/api/telemetry` | 高频采样波形查询、边缘网关在线/断网续传状态切换 |
| **实时遥测推送** | `ws://localhost:8080/ws/telemetry` | WebSocket 实时推送工位运行状态、遥测波动与同步事件 |
| **三级配方金字塔** | `/api/recipe-pyramid` | Production / Spec / Project 配方管理、工艺链校验与客户库容灾控制 |
| **工单排产** | `/api/work-orders` | 工单创建、排产下发、清线防混料控制与批量赋码 |
| **工艺路线编排** | `/api/routes` | AntV X6 图模型保存、DAG 拓扑校验与工位路由编译 |
| **上位机仿真执行** | `/api/scada-sim` | 首站进站打码、多工序分库执行与烘烤保温时长校验 |
| **上料防错** | `/api/feeding` | 上料条码 Spec 防错校验、振动盘补料与缺料水位告警 |
| **扫码过站状态机** | `/api/wip` | WIP 在制品列表、扫码过站状态跃迁与全流程追溯 |
| **权限与审计** | `/api/iam` | RBAC 角色列表、用户启停/产线域授权与安全审计日志 |

---

## 构建与测试验证

### 后端单元测试（JUnit 5）
```bash
cd mes-backend
mvn test
```
包含 `AuthSecurityTest`、`WipStateMachineServiceTest`、`RecipePyramidServiceTest`、`MesExtensionsUnitTest` 四个测试套件。

### 前端类型检查与生产构建
```bash
cd mes-web
pnpm run build
```
执行 `vue-tsc -b && vite build`，输出静态产物至 `mes-web/dist/`。
