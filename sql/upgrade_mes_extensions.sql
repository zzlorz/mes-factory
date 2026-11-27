-- ============================================================================
-- 智能制造 MES 扩展模块脚本 (MySQL 5.7+)
-- 1. 上料防错与振动盘供料监控 (mes_feeding_hopper, mes_feeding_log)
-- 2. 工装模具寿命健康与 Andon 停机闭环 (mes_tooling_asset, mes_alarm_code, mes_downtime_andon)
-- 3. 质量 FPY/OEE 深度分析与返工报废闭环 (mes_rework_ticket, mes_wip_sn 扩展)
-- ============================================================================

USE `mes_factory`;

-- 0. 幂等扩展 mes_wip_sn 报废与返工统计字段
DROP PROCEDURE IF EXISTS `sp_add_ext_col_if_missing`;
DELIMITER $$
CREATE PROCEDURE `sp_add_ext_col_if_missing`(
    IN tbl VARCHAR(64),
    IN col VARCHAR(64),
    IN col_def VARCHAR(255)
)
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = tbl AND COLUMN_NAME = col
    ) THEN
        SET @ddl = CONCAT('ALTER TABLE `', tbl, '` ADD COLUMN `', col, '` ', col_def);
        PREPARE stmt FROM @ddl;
        EXECUTE stmt;
        DEALLOCATE PREPARE stmt;
    END IF;
END$$
DELIMITER ;

CALL sp_add_ext_col_if_missing('mes_wip_sn', 'scrap_flag', "VARCHAR(4) NOT NULL DEFAULT '0' COMMENT '报废标记 0=正常 1=已报废'");
CALL sp_add_ext_col_if_missing('mes_wip_sn', 'scrap_reason', "VARCHAR(128) DEFAULT NULL COMMENT '报废原因'");
CALL sp_add_ext_col_if_missing('mes_wip_sn', 'rework_count', "INT NOT NULL DEFAULT 0 COMMENT '返修放行次数'");

DROP PROCEDURE IF EXISTS `sp_add_ext_col_if_missing`;

-- 1. 振动盘/供料槽实时状态表
CREATE TABLE IF NOT EXISTS `mes_feeding_hopper` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `hopper_code` VARCHAR(32) NOT NULL COMMENT '料仓编号',
  `hopper_name` VARCHAR(64) NOT NULL COMMENT '料仓名称',
  `line_code` VARCHAR(32) NOT NULL COMMENT '所属产线',
  `station_code` VARCHAR(32) NOT NULL COMMENT '关联工位',
  `feeder_type` VARCHAR(24) NOT NULL DEFAULT 'HOPPER' COMMENT 'HOPPER(振动盘)/SIDE_PLATE(侧板)/REEL(料带)',
  `material_code` VARCHAR(64) NOT NULL COMMENT '绑定合规料号',
  `material_name` VARCHAR(64) NOT NULL COMMENT '物料描述',
  `current_batch` VARCHAR(64) DEFAULT NULL COMMENT '当前在用批次号',
  `supplier_code` VARCHAR(64) DEFAULT NULL COMMENT '当前供应商代码',
  `use_qty` INT NOT NULL DEFAULT 1 COMMENT '单件耗用量',
  `now_qty` INT NOT NULL DEFAULT 0 COMMENT '当前剩余数量',
  `max_qty` INT NOT NULL DEFAULT 1000 COMMENT '最大满料容量',
  `remind_qty` INT NOT NULL DEFAULT 300 COMMENT '提醒阈值(黄灯)',
  `warning_qty` INT NOT NULL DEFAULT 150 COMMENT '报警阈值(橙灯)',
  `shutdown_qty` INT NOT NULL DEFAULT 50 COMMENT '停机阈值(红灯联锁)',
  `status` VARCHAR(16) NOT NULL DEFAULT 'NORMAL' COMMENT 'NORMAL/REMIND/WARNING/SHUTDOWN',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_hopper_code` (`hopper_code`),
  KEY `idx_hopper_line` (`line_code`, `station_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='振动盘与供料仓监控表';

-- 2. 上料防错比对与消耗日志表
CREATE TABLE IF NOT EXISTS `mes_feeding_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `hopper_code` VARCHAR(32) NOT NULL COMMENT '料仓编号',
  `line_code` VARCHAR(32) NOT NULL COMMENT '产线',
  `station_code` VARCHAR(32) NOT NULL COMMENT '工位',
  `action_type` VARCHAR(24) NOT NULL COMMENT 'LOAD/CONSUME/CLEAR/POKA_YOKE_NG',
  `spec_num` VARCHAR(16) DEFAULT NULL COMMENT '比对规格号',
  `material_code` VARCHAR(64) NOT NULL COMMENT '扫描料号',
  `scan_batch` VARCHAR(64) DEFAULT NULL COMMENT '扫描批次',
  `supplier_code` VARCHAR(64) DEFAULT NULL COMMENT '供应商代码',
  `qty_delta` INT NOT NULL DEFAULT 0 COMMENT '变化量',
  `qty_after` INT NOT NULL DEFAULT 0 COMMENT '操作后余量',
  `verify_result` VARCHAR(8) NOT NULL DEFAULT 'OK' COMMENT 'OK/NG',
  `verify_message` VARCHAR(255) DEFAULT NULL COMMENT '防错校验信息',
  `operator_id` VARCHAR(32) DEFAULT 'OPERATOR' COMMENT '操作人/设备',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_feed_log_hopper` (`hopper_code`, `created_at`),
  KEY `idx_feed_log_line` (`line_code`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='上料防错比对与供料日志表';

-- 3. 工装模具寿命与健康台账表
CREATE TABLE IF NOT EXISTS `mes_tooling_asset` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `tool_code` VARCHAR(32) NOT NULL COMMENT '工装编号',
  `tool_name` VARCHAR(64) NOT NULL COMMENT '工装名称',
  `tool_type` VARCHAR(32) NOT NULL COMMENT 'EXTRUSION_DIE/WINDING_HEAD/VULC_MOLD/NOZZLE/TORQUE_HEAD',
  `line_code` VARCHAR(32) NOT NULL COMMENT '产线',
  `station_code` VARCHAR(32) NOT NULL COMMENT '挂载工位',
  `sn_no` VARCHAR(64) NOT NULL COMMENT '当前在机工装序列号',
  `now_times` INT NOT NULL DEFAULT 0 COMMENT '当前已使用次数',
  `max_times` INT NOT NULL DEFAULT 10000 COMMENT '额定最高使用寿命次数',
  `warn_ratio_percent` INT NOT NULL DEFAULT 85 COMMENT '临期预警比例(%)',
  `install_date` DATE NOT NULL COMMENT '上线安装日期',
  `expire_date` DATE NOT NULL COMMENT '有效到期日期',
  `health_status` VARCHAR(16) NOT NULL DEFAULT 'HEALTHY' COMMENT 'HEALTHY/ADVENT/EXPIRED',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tool_code` (`tool_code`),
  KEY `idx_tool_line` (`line_code`, `station_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工装模具寿命健康台账表';

-- 4. 标准故障代码知识库表
CREATE TABLE IF NOT EXISTS `mes_alarm_code` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `line_code` VARCHAR(32) NOT NULL COMMENT '适用产线或ALL',
  `alarm_code` VARCHAR(32) NOT NULL COMMENT '标准告警码',
  `alarm_name` VARCHAR(64) NOT NULL COMMENT '故障名称',
  `severity` VARCHAR(16) NOT NULL DEFAULT 'WARN' COMMENT 'INFO/WARN/CRITICAL',
  `solution` VARCHAR(255) NOT NULL COMMENT '推荐处理方案',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_alarm_code` (`alarm_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='标准故障码与消警对策库';

-- 5. Andon 停机与报警处置记录表
CREATE TABLE IF NOT EXISTS `mes_downtime_andon` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `line_code` VARCHAR(32) NOT NULL COMMENT '产线',
  `station_code` VARCHAR(32) NOT NULL COMMENT '工位',
  `alarm_code` VARCHAR(32) NOT NULL COMMENT '关联告警码',
  `alarm_name` VARCHAR(64) NOT NULL COMMENT '故障描述',
  `down_type` VARCHAR(24) NOT NULL DEFAULT 'EQUIPMENT' COMMENT 'EQUIPMENT/MATERIAL/TOOLING/QUALITY',
  `down_reason` VARCHAR(255) DEFAULT NULL COMMENT '停机详细原因',
  `start_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '停机开始时间',
  `end_time` DATETIME DEFAULT NULL COMMENT '修复关闭时间',
  `duration_sec` INT NOT NULL DEFAULT 0 COMMENT '停机时长(秒)',
  `andon_status` VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN/ACK/RESOLVED',
  `solution_note` VARCHAR(255) DEFAULT NULL COMMENT '处置结果说明',
  `reported_by` VARCHAR(32) NOT NULL COMMENT '发起人/设备',
  `resolved_by` VARCHAR(32) DEFAULT NULL COMMENT '修复关闭人',
  PRIMARY KEY (`id`),
  KEY `idx_andon_line` (`line_code`, `andon_status`, `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='现场Andon停机与报警履历表';

-- 6. 单站不良返工与报废处置单表
CREATE TABLE IF NOT EXISTS `mes_rework_ticket` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `sn` VARCHAR(64) NOT NULL COMMENT '产品SN',
  `wo_no` VARCHAR(32) NOT NULL COMMENT '归属工单号',
  `line_code` VARCHAR(32) NOT NULL COMMENT '产线',
  `station_code` VARCHAR(32) NOT NULL COMMENT '触发工位',
  `defect_code` VARCHAR(32) NOT NULL COMMENT '不良代码',
  `defect_desc` VARCHAR(128) DEFAULT NULL COMMENT '不良描述',
  `disposition` VARCHAR(16) NOT NULL DEFAULT 'REWORK' COMMENT 'REWORK(返修)/SCRAP(报废)',
  `ticket_status` VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/RELEASED/SCRAPPED',
  `created_by` VARCHAR(32) NOT NULL COMMENT '创建人',
  `closed_by` VARCHAR(32) DEFAULT NULL COMMENT '处置闭环人',
  `remark` VARCHAR(255) DEFAULT NULL COMMENT '处置备注',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `closed_at` DATETIME DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_ticket_sn` (`sn`, `ticket_status`),
  KEY `idx_ticket_line` (`line_code`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='单站不良返工与报废处置表';

-- ============================================================================
-- 种子数据：覆盖 LINE-SLV-03 / LINE-SMT-01 / LINE-ASM-02 三条产线
-- ============================================================================

INSERT IGNORE INTO `mes_feeding_hopper` (`hopper_code`, `hopper_name`, `line_code`, `station_code`, `feeder_type`, `material_code`, `material_name`, `current_batch`, `supplier_code`, `use_qty`, `now_qty`, `max_qty`, `remind_qty`, `warning_qty`, `shutdown_qty`, `status`) VALUES
('FEED-060-NR', '060内层胶主料仓', 'LINE-SLV-03', '060-0', 'HOPPER', 'NR-RUBBER-60SH', '天然减震胶料(60Shore)', 'LOT-NR-2611A', 'SUP-RUB-01', 15, 780, 1200, 320, 160, 60, 'NORMAL'),
('FEED-080-CORD', '080帘线纱筒供料架', 'LINE-SLV-03', '080-0', 'SIDE_PLATE', 'CORD-PA66-1400D', '高强PA66帘线(1400D)', 'LOT-CD-2611B', 'SUP-CRD-02', 20, 260, 1000, 300, 150, 50, 'REMIND'),
('FEED-SMT-CAP', 'SMT02贴片电阻/电容飞达', 'LINE-SMT-01', 'ST-SMT-02', 'REEL', 'CAP-0402-100N', '车规贴片电容 0402 100nF', 'LOT-SM-2611C', 'SUP-ELC-05', 25, 130, 1500, 350, 180, 60, 'WARNING'),
('FEED-ASM-BOLT', 'ASM01高压壳体螺栓振动盘', 'LINE-ASM-02', 'ST-ASM-01', 'HOPPER', 'BOLT-M8-10.9', '高强度法兰锁附螺栓 M8', 'LOT-BL-2611D', 'SUP-FST-03', 10, 640, 1000, 280, 140, 50, 'NORMAL');

INSERT IGNORE INTO `mes_feeding_log` (`hopper_code`, `line_code`, `station_code`, `action_type`, `spec_num`, `material_code`, `scan_batch`, `supplier_code`, `qty_delta`, `qty_after`, `verify_result`, `verify_message`, `operator_id`) VALUES
('FEED-060-NR', 'LINE-SLV-03', '060-0', 'LOAD', '2850', 'NR-RUBBER-60SH', 'LOT-NR-2611A', 'SUP-RUB-01', 900, 900, 'OK', 'Spec 2850 配方料号核验通过，批次在有效期内', 'op01'),
('FEED-080-CORD', 'LINE-SLV-03', '080-0', 'CONSUME', '2850', 'CORD-PA66-1400D', 'LOT-CD-2611B', 'SUP-CRD-02', -40, 260, 'OK', '余量触发提醒水位(REMIND)，请准备备料', 'SCADA-SLV-03'),
('FEED-SMT-CAP', 'LINE-SMT-01', 'ST-SMT-02', 'POKA_YOKE_NG', NULL, 'RES-0603-10K', 'LOT-ERR-999', 'SUP-UNK', 0, 130, 'NG', '防错拦截：扫描料号 [RES-0603-10K] 与料仓绑定 [CAP-0402-100N] 不符', 'op02');

INSERT IGNORE INTO `mes_tooling_asset` (`tool_code`, `tool_name`, `tool_type`, `line_code`, `station_code`, `sn_no`, `now_times`, `max_times`, `warn_ratio_percent`, `install_date`, `expire_date`, `health_status`) VALUES
('DIE-68.5-A2', '68.5mm 内层胶挤出模头', 'EXTRUSION_DIE', 'LINE-SLV-03', '060-0', 'SN-DIE-26019', 8950, 10000, 85, DATE_SUB(CURDATE(), INTERVAL 45 DAY), DATE_ADD(CURDATE(), INTERVAL 15 DAY), 'ADVENT'),
('WIND-12T-HEAD', '12锭帘线伺服缠绕张力头', 'WINDING_HEAD', 'LINE-SLV-03', '080-0', 'SN-WND-26008', 4200, 15000, 85, DATE_SUB(CURDATE(), INTERVAL 30 DAY), DATE_ADD(CURDATE(), INTERVAL 120 DAY), 'HEALTHY'),
('MOLD-SLV-200', '200站脱模胀套工装', 'VULC_MOLD', 'LINE-SLV-03', '200-0', 'SN-MLD-25088', 12100, 12000, 85, DATE_SUB(CURDATE(), INTERVAL 190 DAY), DATE_SUB(CURDATE(), INTERVAL 2 DAY), 'EXPIRED'),
('NOZZLE-SMT-01', '高速贴片精密真空吸嘴', 'NOZZLE', 'LINE-SMT-01', 'ST-SMT-02', 'SN-NZL-26102', 6400, 20000, 85, DATE_SUB(CURDATE(), INTERVAL 20 DAY), DATE_ADD(CURDATE(), INTERVAL 160 DAY), 'HEALTHY'),
('TORQ-SPINDLE-01', '伺服锁附动态扭矩批头', 'TORQUE_HEAD', 'LINE-ASM-02', 'ST-ASM-01', 'SN-TRQ-26041', 17600, 20000, 85, DATE_SUB(CURDATE(), INTERVAL 70 DAY), DATE_ADD(CURDATE(), INTERVAL 25 DAY), 'ADVENT');

INSERT IGNORE INTO `mes_alarm_code` (`line_code`, `alarm_code`, `alarm_name`, `severity`, `solution`) VALUES
('LINE-SLV-03', 'ALM-101', '料仓缺料停机联锁', 'CRITICAL', '使用扫码枪核对Spec物料号及有效期后补料并确认复位'),
('LINE-SLV-03', 'ALM-202', '挤出机模头温度/压力超差', 'CRITICAL', '检查060-0温控SSR模块及挤出模头清洁度'),
('LINE-SLV-03', 'ALM-305', '工装模具达到寿命/超期阈值', 'WARN', '联系模具工程师更换备件并在系统执行工装换新复位'),
('LINE-SMT-01', 'ALM-408', '贴片机真空吸嘴负压异常', 'WARN', '清洁吸嘴气路过滤棉并检查真空发生器读数'),
('ALL', 'ALM-501', '视觉/AOI 连续不良触发防错锁机', 'CRITICAL', '通知QE复核首件及隔离当前批次在制品');

INSERT IGNORE INTO `mes_downtime_andon` (`line_code`, `station_code`, `alarm_code`, `alarm_name`, `down_type`, `down_reason`, `start_time`, `end_time`, `duration_sec`, `andon_status`, `solution_note`, `reported_by`, `resolved_by`) VALUES
('LINE-SLV-03', '060-0', 'ALM-202', '挤出机模头温度/压力超差', 'EQUIPMENT', '加热区#2温度波动 ±6°C 超出工艺公差', DATE_SUB(NOW(), INTERVAL 3 HOUR), DATE_SUB(NOW(), INTERVAL 165 MINUTE), 900, 'RESOLVED', '紧固热电偶接线并重新自整定PID参数', 'op01', 'pe01'),
('LINE-SMT-01', 'ST-AOI-03', 'ALM-408', '贴片机真空吸嘴负压异常', 'EQUIPMENT', '吸嘴吸附抛料率升高至 1.8%', DATE_SUB(NOW(), INTERVAL 90 MINUTE), DATE_SUB(NOW(), INTERVAL 78 MINUTE), 720, 'RESOLVED', '清洗吸嘴并更换真空滤芯', 'op02', 'pe01'),
('LINE-SLV-03', '200-0', 'ALM-305', '工装模具达到寿命/超期阈值', 'TOOLING', '脱模胀套达到额定 12000 次上限待更换', DATE_SUB(NOW(), INTERVAL 25 MINUTE), NULL, 0, 'OPEN', NULL, 'SYSTEM-TOOLING', NULL);

-- 为现有工单/产线补充可观察的不良/报废演练样本(不覆盖已有记录)
INSERT IGNORE INTO `mes_wip_sn` (`sn`, `wo_no`, `route_code`, `current_station`, `next_station`, `state`, `last_result`, `scrap_flag`, `rework_count`, `updated_at`) VALUES
('SN-20261126-01-NG01', 'WO-20261126-01', 'RT-ECU-V1', 'ST-ICT-04', 'ST-ICT-04', 'NG_HOLD', 'FAIL', '0', 0, DATE_SUB(NOW(), INTERVAL 40 MINUTE)),
('SN-VC-20261126-NG02', 'WO-VC-20261126-01', 'RT-ECU-V1', '080-0', '080-0', 'NG_HOLD', 'FAIL', '0', 1, DATE_SUB(NOW(), INTERVAL 20 MINUTE));

INSERT IGNORE INTO `mes_pass_log` (`request_id`, `sn`, `wo_no`, `station_code`, `from_state`, `to_state`, `result`, `defect_code`, `cycle_ms`, `operator_id`, `created_at`) VALUES
('SEED-PASS-01', 'SN-20261126-01-NG01', 'WO-20261126-01', 'ST-SMT-02', 'IN_PROCESS', 'IN_PROCESS', 'PASS', NULL, 610, 'op02', DATE_SUB(NOW(), INTERVAL 2 DAY)),
('SEED-PASS-02', 'SN-20261126-01-NG01', 'WO-20261126-01', 'ST-AOI-03', 'IN_PROCESS', 'IN_PROCESS', 'PASS', NULL, 540, 'op02', DATE_SUB(NOW(), INTERVAL 1 DAY)),
('SEED-FAIL-03', 'SN-20261126-01-NG01', 'WO-20261126-01', 'ST-ICT-04', 'IN_PROCESS', 'NG_HOLD', 'FAIL', 'ERR-SOLDER-BRIDGE', 720, 'op02', DATE_SUB(NOW(), INTERVAL 40 MINUTE)),
('SEED-FAIL-04', 'SN-VC-20261126-NG02', 'WO-VC-20261126-01', '080-0', 'IN_PROCESS', 'NG_HOLD', 'FAIL', 'ERR-CORD-TENSION', 830, 'op01', DATE_SUB(NOW(), INTERVAL 20 MINUTE));

INSERT IGNORE INTO `mes_rework_ticket` (`id`, `sn`, `wo_no`, `line_code`, `station_code`, `defect_code`, `defect_desc`, `disposition`, `ticket_status`, `created_by`, `remark`, `created_at`) VALUES
(1, 'SN-20261126-01-NG01', 'WO-20261126-01', 'LINE-SMT-01', 'ST-ICT-04', 'ERR-SOLDER-BRIDGE', 'ICT测试引脚桥连阻抗异常', 'REWORK', 'PENDING', 'op02', '等待QE核定返修工位', DATE_SUB(NOW(), INTERVAL 40 MINUTE)),
(2, 'SN-VC-20261126-NG02', 'WO-VC-20261126-01', 'LINE-SLV-03', '080-0', 'ERR-CORD-TENSION', '第一层帘线缠绕张力偏低超下限', 'REWORK', 'PENDING', 'op01', '已锁定工位隔离，等待QE评估返修或报废', DATE_SUB(NOW(), INTERVAL 20 MINUTE));

-- ============================================================================
-- 幂等扩展已有 5 大工业角色的 RBAC 权限点
-- ============================================================================
DROP PROCEDURE IF EXISTS `sp_grant_role_perm`;
DELIMITER $$
CREATE PROCEDURE `sp_grant_role_perm`(IN p_role VARCHAR(32), IN p_perm VARCHAR(64))
BEGIN
    UPDATE `sys_role`
    SET `permissions` = CASE
        WHEN `permissions` IS NULL OR TRIM(`permissions`) = '' THEN p_perm
        WHEN FIND_IN_SET(p_perm COLLATE utf8mb4_unicode_ci, `permissions` COLLATE utf8mb4_unicode_ci) > 0 THEN `permissions`
        ELSE CONCAT(`permissions`, ',', p_perm)
    END
    WHERE `role_code` COLLATE utf8mb4_unicode_ci = p_role COLLATE utf8mb4_unicode_ci;
END$$
DELIMITER ;

-- ADMIN
CALL sp_grant_role_perm('ADMIN', 'view:feeding');
CALL sp_grant_role_perm('ADMIN', 'view:equipment');
CALL sp_grant_role_perm('ADMIN', 'view:quality');
CALL sp_grant_role_perm('ADMIN', 'action:feeding:load');
CALL sp_grant_role_perm('ADMIN', 'action:equipment:maintain');
CALL sp_grant_role_perm('ADMIN', 'action:andon:handle');

-- PE
CALL sp_grant_role_perm('PE', 'view:feeding');
CALL sp_grant_role_perm('PE', 'view:equipment');
CALL sp_grant_role_perm('PE', 'view:quality');
CALL sp_grant_role_perm('PE', 'action:equipment:maintain');
CALL sp_grant_role_perm('PE', 'action:andon:handle');

-- PMC
CALL sp_grant_role_perm('PMC', 'view:feeding');
CALL sp_grant_role_perm('PMC', 'view:quality');

-- QE
CALL sp_grant_role_perm('QE', 'view:feeding');
CALL sp_grant_role_perm('QE', 'view:equipment');
CALL sp_grant_role_perm('QE', 'view:quality');
CALL sp_grant_role_perm('QE', 'action:andon:handle');

-- OPERATOR
CALL sp_grant_role_perm('OPERATOR', 'view:feeding');
CALL sp_grant_role_perm('OPERATOR', 'view:equipment');
CALL sp_grant_role_perm('OPERATOR', 'action:feeding:load');
CALL sp_grant_role_perm('OPERATOR', 'action:andon:handle');

DROP PROCEDURE IF EXISTS `sp_grant_role_perm`;
