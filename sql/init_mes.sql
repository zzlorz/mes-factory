-- ============================================================================
-- MES (Manufacturing Execution System) Core Database Schema (MySQL 5.7+)
-- Aligned with L1-L3 Industrial Full-Stack Architecture
-- ============================================================================

CREATE DATABASE IF NOT EXISTS `mes_factory`
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_unicode_ci;

USE `mes_factory`;

-- 1. 车间与产线配置 (Workshop & Production Line)
CREATE TABLE IF NOT EXISTS `mes_line` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `line_code` VARCHAR(32) NOT NULL COMMENT '产线编码 e.g. LINE-SMT-01',
  `line_name` VARCHAR(64) NOT NULL COMMENT '产线名称',
  `workshop_code` VARCHAR(32) NOT NULL COMMENT '所属车间',
  `status` VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/IDLE/ALARM/MAINTENANCE',
  `takt_time_sec` INT NOT NULL DEFAULT 30 COMMENT '标准节拍(秒)',
  `oee_target` DECIMAL(5,2) NOT NULL DEFAULT 85.00 COMMENT '目标OEE(%)',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_line_code` (`line_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='产线主数据表';

-- 2. 工位与边缘设备映射 (Station & Edge Gateway Tag Mapping)
CREATE TABLE IF NOT EXISTS `mes_station` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `station_code` VARCHAR(32) NOT NULL COMMENT '工位编码',
  `station_name` VARCHAR(64) NOT NULL COMMENT '工位名称',
  `line_code` VARCHAR(32) NOT NULL COMMENT '所属产线',
  `station_type` VARCHAR(32) NOT NULL COMMENT 'LOADER/SMT/SPI/AOI/ICT/AGING/PACK',
  `protocol_type` VARCHAR(24) NOT NULL DEFAULT 'OPC_UA' COMMENT 'OPC_UA/MQTT/MODBUS_TCP',
  `endpoint_url` VARCHAR(128) NOT NULL COMMENT '采集端点地址',
  `pos_x` INT NOT NULL DEFAULT 100 COMMENT '2D数字孪生X坐标',
  `pos_y` INT NOT NULL DEFAULT 100 COMMENT '2D数字孪生Y坐标',
  `status` VARCHAR(16) NOT NULL DEFAULT 'RUNNING' COMMENT 'RUNNING/IDLE/ALARM/OFFLINE',
  `current_temp` DECIMAL(6,2) DEFAULT 25.00 COMMENT '实时温度(℃)',
  `current_torque` DECIMAL(6,2) DEFAULT 1.20 COMMENT '实时扭矩/压力',
  `cycle_count` BIGINT NOT NULL DEFAULT 0 COMMENT '累计过站计数',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_station_code` (`station_code`),
  KEY `idx_line_code` (`line_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工位与边缘采集节点表';

-- 3. 工艺路线与 AntV X6 编排图 (Process Route & X6 Graph)
CREATE TABLE IF NOT EXISTS `mes_process_route` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `route_code` VARCHAR(32) NOT NULL COMMENT '工艺路线编码',
  `route_name` VARCHAR(64) NOT NULL COMMENT '工艺路线名称',
  `product_code` VARCHAR(32) NOT NULL COMMENT '适用物料/产品编码',
  `version` VARCHAR(16) NOT NULL DEFAULT 'V1.0' COMMENT '版本号',
  `is_active` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用',
  `graph_json` LONGTEXT NOT NULL COMMENT 'AntV X6 拓扑画布JSON',
  `station_sequence` VARCHAR(512) NOT NULL COMMENT '编译后的有序工位序列(逗号分隔)',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_route_code` (`route_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工艺路线编排表';

-- 4. 生产工单 (Work Order)
CREATE TABLE IF NOT EXISTS `mes_work_order` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `wo_no` VARCHAR(32) NOT NULL COMMENT '工单号',
  `product_code` VARCHAR(32) NOT NULL COMMENT '产品编码',
  `product_name` VARCHAR(64) NOT NULL COMMENT '产品名称',
  `line_code` VARCHAR(32) NOT NULL COMMENT '排产产线',
  `route_code` VARCHAR(32) NOT NULL COMMENT '工艺路线编码',
  `plan_qty` INT NOT NULL COMMENT '计划数量',
  `completed_qty` INT NOT NULL DEFAULT 0 COMMENT '完工数量',
  `ng_qty` INT NOT NULL DEFAULT 0 COMMENT '不良数量',
  `status` VARCHAR(16) NOT NULL DEFAULT 'CREATED' COMMENT 'CREATED/RELEASED/RUNNING/PAUSED/COMPLETED',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_wo_no` (`wo_no`),
  KEY `idx_wo_status` (`status`, `line_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='生产工单表';

-- 5. 在制品追踪与状态机主表 (WIP Serial Number State Machine)
CREATE TABLE IF NOT EXISTS `mes_wip_sn` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `sn` VARCHAR(64) NOT NULL COMMENT '产品条码/RFID唯一序列号',
  `wo_no` VARCHAR(32) NOT NULL COMMENT '关联工单号',
  `route_code` VARCHAR(32) NOT NULL COMMENT '绑定工艺路线',
  `current_station` VARCHAR(32) DEFAULT NULL COMMENT '当前所处工位',
  `next_station` VARCHAR(32) DEFAULT NULL COMMENT '期望下一工位',
  `state` VARCHAR(16) NOT NULL DEFAULT 'INIT' COMMENT 'INIT/IN_PROCESS/NG_HOLD/DONE',
  `last_result` VARCHAR(16) DEFAULT 'PASS' COMMENT 'PASS/FAIL',
  `version` INT NOT NULL DEFAULT 0 COMMENT '并发控制乐观锁版本',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_sn` (`sn`),
  KEY `idx_wip_wo` (`wo_no`, `state`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='WIP在制品状态机表';

-- 6. 幂等过站日志表 (Idempotent Station Pass Log)
CREATE TABLE IF NOT EXISTS `mes_pass_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `request_id` VARCHAR(64) NOT NULL COMMENT '幂等请求ID(防扫码枪重复触发)',
  `sn` VARCHAR(64) NOT NULL COMMENT '产品SN',
  `wo_no` VARCHAR(32) NOT NULL COMMENT '工单号',
  `station_code` VARCHAR(32) NOT NULL COMMENT '过站工位',
  `from_state` VARCHAR(16) NOT NULL COMMENT '变更前状态',
  `to_state` VARCHAR(16) NOT NULL COMMENT '变更后状态',
  `result` VARCHAR(16) NOT NULL COMMENT 'PASS/FAIL',
  `defect_code` VARCHAR(32) DEFAULT NULL COMMENT '不良代码',
  `cycle_ms` INT NOT NULL DEFAULT 0 COMMENT '工序耗时(ms)',
  `operator_id` VARCHAR(32) DEFAULT 'AUTO-SCANNER' COMMENT '操作员或外设ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_request_id` (`request_id`),
  KEY `idx_pass_sn` (`sn`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='幂等过站追溯流水表';

-- 7. 边缘网关时序指标与断网续传缓存记录 (Edge Telemetry & Alarm)
CREATE TABLE IF NOT EXISTS `mes_telemetry_sample` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `station_code` VARCHAR(32) NOT NULL,
  `metric_name` VARCHAR(32) NOT NULL COMMENT 'TEMP/TORQUE/VIBRATION/CURRENT',
  `metric_value` DECIMAL(10,3) NOT NULL,
  `unit` VARCHAR(16) NOT NULL,
  `quality` VARCHAR(16) NOT NULL DEFAULT 'GOOD' COMMENT 'GOOD/UNCERTAIN/BAD',
  `source_mode` VARCHAR(16) NOT NULL DEFAULT 'REALTIME' COMMENT 'REALTIME/STORE_FWD',
  `sampled_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_station_metric_time` (`station_code`, `metric_name`, `sampled_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备时序采样表';

-- ============================================================================
-- 初始化演示数据 (Seed Data)
-- ============================================================================

INSERT IGNORE INTO `mes_line` (`line_code`, `line_name`, `workshop_code`, `status`, `takt_time_sec`, `oee_target`) VALUES
('LINE-SMT-01', '智能电子 SMT 1号线', 'WS-A1', 'RUNNING', 28, 88.50),
('LINE-ASM-02', '精密模组装配 2号线', 'WS-A1', 'RUNNING', 35, 85.00);

INSERT IGNORE INTO `mes_station` (`station_code`, `station_name`, `line_code`, `station_type`, `protocol_type`, `endpoint_url`, `pos_x`, `pos_y`, `status`, `current_temp`, `current_torque`, `cycle_count`) VALUES
('ST-LOAD-01', '自动上料机', 'LINE-SMT-01', 'LOADER', 'MODBUS_TCP', 'modbus://192.168.10.11:502', 80, 120, 'RUNNING', 26.40, 0.85, 1420),
('ST-SMT-02', '高速贴片机', 'LINE-SMT-01', 'SMT', 'OPC_UA', 'opc.tcp://192.168.10.12:4840', 260, 120, 'RUNNING', 41.20, 1.45, 1418),
('ST-AOI-03', '3D AOI光学检测', 'LINE-SMT-01', 'AOI', 'MQTT', 'mqtt://192.168.10.13:1883/aoi', 440, 120, 'RUNNING', 33.80, 0.50, 1415),
('ST-ICT-04', '在线ICT电测', 'LINE-SMT-01', 'ICT', 'OPC_UA', 'opc.tcp://192.168.10.14:4840', 620, 120, 'ALARM', 38.50, 2.15, 1410),
('ST-PACK-05', '激光打标包装', 'LINE-SMT-01', 'PACK', 'MQTT', 'mqtt://192.168.10.15:1883/pack', 800, 120, 'RUNNING', 27.10, 1.10, 1398),
('ST-ASM-01', '机械臂锁附', 'LINE-ASM-02', 'SMT', 'OPC_UA', 'opc.tcp://192.168.20.11:4840', 180, 310, 'RUNNING', 36.20, 3.60, 860),
('ST-AGING-02', '高温老化测试', 'LINE-ASM-02', 'AGING', 'MODBUS_TCP', 'modbus://192.168.20.12:502', 440, 310, 'IDLE', 58.90, 0.00, 855),
('ST-PACK-06', 'RFID装箱赋码', 'LINE-ASM-02', 'PACK', 'MQTT', 'mqtt://192.168.20.13:1883/rfid', 700, 310, 'RUNNING', 25.80, 0.95, 852);

INSERT IGNORE INTO `mes_process_route` (`route_code`, `route_name`, `product_code`, `version`, `is_active`, `station_sequence`, `graph_json`) VALUES
('RT-ECU-V1', '车载ECU主板标准工艺路线', 'PRD-ECU-2026', 'V1.0', 1, 'ST-LOAD-01,ST-SMT-02,ST-AOI-03,ST-ICT-04,ST-PACK-05',
 '{"cells":[{"id":"n1","shape":"rect","x":60,"y":120,"width":140,"height":56,"data":{"stationCode":"ST-LOAD-01","stationType":"LOADER"},"attrs":{"label":{"text":"ST-LOAD-01\\n自动上料机"}}},{"id":"n2","shape":"rect","x":250,"y":120,"width":140,"height":56,"data":{"stationCode":"ST-SMT-02","stationType":"SMT"},"attrs":{"label":{"text":"ST-SMT-02\\n高速贴片机"}}},{"id":"n3","shape":"rect","x":440,"y":120,"width":140,"height":56,"data":{"stationCode":"ST-AOI-03","stationType":"AOI"},"attrs":{"label":{"text":"ST-AOI-03\\n3D AOI光学检测"}}},{"id":"n4","shape":"rect","x":630,"y":120,"width":140,"height":56,"data":{"stationCode":"ST-ICT-04","stationType":"ICT"},"attrs":{"label":{"text":"ST-ICT-04\\n在线ICT电测"}}},{"id":"n5","shape":"rect","x":820,"y":120,"width":140,"height":56,"data":{"stationCode":"ST-PACK-05","stationType":"PACK"},"attrs":{"label":{"text":"ST-PACK-05\\n激光打标包装"}}},{"id":"e1","shape":"edge","source":"n1","target":"n2"},{"id":"e2","shape":"edge","source":"n2","target":"n3"},{"id":"e3","shape":"edge","source":"n3","target":"n4"},{"id":"e4","shape":"edge","source":"n4","target":"n5"}]}');

INSERT IGNORE INTO `mes_work_order` (`wo_no`, `product_code`, `product_name`, `line_code`, `route_code`, `plan_qty`, `completed_qty`, `ng_qty`, `status`, `version`) VALUES
('WO-20261126-001', 'PRD-ECU-2026', '车载域控制器主控板', 'LINE-SMT-01', 'RT-ECU-V1', 50, 12, 1, 'RUNNING', 1),
('WO-20261126-002', 'PRD-ECU-2026', '车载域控制器主控板(高配)', 'LINE-SMT-01', 'RT-ECU-V1', 100, 0, 0, 'RELEASED', 0);

INSERT IGNORE INTO `mes_wip_sn` (`sn`, `wo_no`, `route_code`, `current_station`, `next_station`, `state`, `last_result`, `version`) VALUES
('SN-ECU-2611-0001', 'WO-20261126-001', 'RT-ECU-V1', 'ST-PACK-05', NULL, 'DONE', 'PASS', 5),
('SN-ECU-2611-0002', 'WO-20261126-001', 'RT-ECU-V1', 'ST-AOI-03', 'ST-ICT-04', 'IN_PROCESS', 'PASS', 3),
('SN-ECU-2611-0003', 'WO-20261126-001', 'RT-ECU-V1', 'ST-SMT-02', 'ST-AOI-03', 'IN_PROCESS', 'PASS', 2),
('SN-ECU-2611-0004', 'WO-20261126-001', 'RT-ECU-V1', NULL, 'ST-LOAD-01', 'INIT', 'PASS', 0),
('SN-ECU-2611-0005', 'WO-20261126-001', 'RT-ECU-V1', 'ST-ICT-04', 'ST-ICT-04', 'NG_HOLD', 'FAIL', 4);

INSERT IGNORE INTO `mes_pass_log` (`request_id`, `sn`, `wo_no`, `station_code`, `from_state`, `to_state`, `result`, `defect_code`, `cycle_ms`, `operator_id`) VALUES
('REQ-SEED-001', 'SN-ECU-2611-0002', 'WO-20261126-001', 'ST-LOAD-01', 'INIT', 'IN_PROCESS', 'PASS', NULL, 420, 'SCANNER-01'),
('REQ-SEED-002', 'SN-ECU-2611-0002', 'WO-20261126-001', 'ST-SMT-02', 'IN_PROCESS', 'IN_PROCESS', 'PASS', NULL, 1850, 'PLC-SMT-02'),
('REQ-SEED-003', 'SN-ECU-2611-0002', 'WO-20261126-001', 'ST-AOI-03', 'IN_PROCESS', 'IN_PROCESS', 'PASS', NULL, 960, 'AOI-CAM-03'),
('REQ-SEED-004', 'SN-ECU-2611-0005', 'WO-20261126-001', 'ST-ICT-04', 'IN_PROCESS', 'NG_HOLD', 'FAIL', 'ERR-SHORT-CIRCUIT', 1120, 'ICT-TESTER-04');
