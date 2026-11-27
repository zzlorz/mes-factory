# 智造 MES 工业全栈基础平台 (L1-L3)

基于工业全栈工程师核心知识体系构建的 MES（制造执行系统）基础工程，包含 **MySQL 5.7 数据库脚本**、**Spring Boot 3 后端** 与 **Vue 3 + TypeScript + AntV X6 前端**。

## 目录结构

- `sql/init_mes.sql`: 数据库建表脚本与初始化演示数据（产线、工位、工艺路线、工单、WIP SN、过站流水、时序采样）
- `mes-backend/`: Spring Boot 3.2.5 + Java 17 + JPA + WebSocket 后端服务
- `mes-web/`: Vue 3 + TypeScript + Vite + AntV X6 工业组态前端

## 核心功能模块与知识体系映射

1. **【工业前端与组态】**
   - **2D 车间数字孪生** (`WorkshopTwinView.vue`): SVG 产线布局、AGV/载具流动动画、设备运行状态联动（RUNNING/IDLE/ALARM/OFFLINE）。
   - **AntV X6 流程图编排** (`ProcessRouteDesigner.vue`): 基于 `@antv/x6` 的有向无环图（DAG）工艺路线编排，支持拓扑排序编译为工位序列并持久化至 MySQL。
   - **高频数据流渲染优化** (`TelemetryWaveformPanel.vue`): 原生 Canvas 渲染 100Hz 高频波形，支持 Min-Max 包络压缩对比（保留瞬态冲击峰值，削减 ~90% 渲染点数）。
2. **【工业后端与业务流】**
   - **幂等过站状态机** (`WipStateMachineService.java`): 基于 `request_id` 唯一索引实现扫码枪/PLC 重复请求幂等防重；基于 `SELECT ... FOR UPDATE` 行锁 + `@Version` 乐观锁保障并发过站安全；严格校验防跳站与 `INIT -> IN_PROCESS -> NG_HOLD / DONE` 状态跃迁。
   - **工单与批量赋码** (`WorkOrderService.java`): 工单创建、下达/暂停、批量生成 WIP SN 条码。
3. **【工业协议与边缘计算 / 时序数据】**
   - **边缘网关模拟与断网续传 (Store & Forward)** (`EdgeTelemetryService.java`): 模拟 OPC UA / MQTT / Modbus TCP 周期采集与 WebSocket `/ws/telemetry` 实时推送；支持一键切换“断网模式”进入本地队列缓存，恢复网络后批量补传落库 (`source_mode = STORE_FWD`)。

## 本地启动说明

### 1. 数据库配置
已初始化本地 MySQL 数据库 `mes_factory`（`root` / `123456`），如需重新初始化：
```bash
mysql --default-character-set=utf8mb4 -u root -p123456 < sql/init_mes.sql
```

### 2. 启动后端 (`http://localhost:8080`)
```bash
cd mes-backend
mvn spring-boot:run
```

### 3. 启动前端 (`http://localhost:5173`)
```bash
cd mes-web
pnpm dev
```
