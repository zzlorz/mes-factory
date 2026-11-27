-- ============================================================================
-- 智能制造 MES 三级配方与工艺追溯扩展脚本 (MySQL 5.7+)
-- 涵盖：工厂/产线/站点工艺属性、三级配方体系、客户SPEC本地降级缓存、
--       工单清线防混料/历史归档、分工序路由追溯明细
-- ============================================================================

USE `mes_factory`;

-- 1. 扩展产线表：增加产线编号(用于20位条码第15-16位)、客户库状态、本地降级开关、清线确认状态
DROP PROCEDURE IF EXISTS `sp_add_col_if_missing`;
DELIMITER $$
CREATE PROCEDURE `sp_add_col_if_missing`(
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

CALL sp_add_col_if_missing('mes_line', 'line_num', "VARCHAR(8) NOT NULL DEFAULT '01' COMMENT '2位产线编号(用于条码)'");
CALL sp_add_col_if_missing('mes_line', 'customer_db_status', "VARCHAR(4) NOT NULL DEFAULT '0' COMMENT '0=客户库正常 1=断联'");
CALL sp_add_col_if_missing('mes_line', 'local_db_fallback', "VARCHAR(4) NOT NULL DEFAULT '1' COMMENT '1=允许降级本地同步表'");
CALL sp_add_col_if_missing('mes_line', 'clear_line_confirmed', "TINYINT(1) NOT NULL DEFAULT 1 COMMENT '清线是否已人工确认'");

CALL sp_add_col_if_missing('mes_station', 'process_num', "INT NOT NULL DEFAULT 0 COMMENT '工序号 e.g. 11/12/13/18/30/35'");
CALL sp_add_col_if_missing('mes_station', 'next_process_num', "INT DEFAULT NULL COMMENT '默认下一工序号'");
CALL sp_add_col_if_missing('mes_station', 'site_category', "VARCHAR(4) NOT NULL DEFAULT '2' COMMENT '1=首站 2=过程站 3=末站脱模 9=NOK/监测'");
CALL sp_add_col_if_missing('mes_station', 'default_use', "TINYINT(1) NOT NULL DEFAULT 0 COMMENT '创建工艺路线时是否默认必选'");
CALL sp_add_col_if_missing('mes_station', 'inspection_interval', "INT NOT NULL DEFAULT 0 COMMENT '默认抽检/清洗间隔'");
CALL sp_add_col_if_missing('mes_station', 'ok_qty', "INT NOT NULL DEFAULT 0 COMMENT '站点OK计数'");
CALL sp_add_col_if_missing('mes_station', 'ng_qty', "INT NOT NULL DEFAULT 0 COMMENT '站点NG计数'");

CALL sp_add_col_if_missing('mes_work_order', 'recipe_project_id', "BIGINT DEFAULT NULL COMMENT '关联项目配方ID'");
CALL sp_add_col_if_missing('mes_work_order', 'clear_flag', "VARCHAR(4) NOT NULL DEFAULT '0' COMMENT '0=无需清线可自动切单 1=完工后必须清线'");
CALL sp_add_col_if_missing('mes_work_order', 'sort_order', "INT DEFAULT NULL COMMENT '待生产排产顺序'");
CALL sp_add_col_if_missing('mes_work_order', 'first_date', "DATETIME DEFAULT NULL COMMENT '首次激活时间'");
CALL sp_add_col_if_missing('mes_work_order', 'finish_date', "DATETIME DEFAULT NULL COMMENT '完工时间'");

CALL sp_add_col_if_missing('mes_wip_sn', 'tray_id', "VARCHAR(32) DEFAULT NULL COMMENT '托盘号'");
CALL sp_add_col_if_missing('mes_wip_sn', 'finish_flag', "VARCHAR(4) NOT NULL DEFAULT '0' COMMENT '0=未下线 1=已下线'");
CALL sp_add_col_if_missing('mes_wip_sn', 'ok_flag', "VARCHAR(4) NOT NULL DEFAULT '0' COMMENT '0=OK 1=NG'");

DROP PROCEDURE IF EXISTS `sp_add_col_if_missing`;

-- 2. 第1层：生产配方 / 工艺路线 (Production Recipe)
CREATE TABLE IF NOT EXISTS `mes_recipe_production` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `recipe_name` VARCHAR(64) NOT NULL COMMENT '生产配方名称',
  `sleeve_type` VARCHAR(32) NOT NULL COMMENT '袖型 e.g. STD / ZAX / AIR',
  `process_check` VARCHAR(4) NOT NULL DEFAULT '0' COMMENT '工艺链校验状态: 0=未校验/NG, 1=OK',
  `check_message` VARCHAR(512) DEFAULT NULL COMMENT '最近一次工艺链校验详情',
  `del_flag` VARCHAR(4) NOT NULL DEFAULT '0',
  `create_user` VARCHAR(32) DEFAULT 'admin',
  `update_user` VARCHAR(32) DEFAULT 'admin',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_recipe_prod_name` (`recipe_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='第1层-生产配方(工艺路线)';

CREATE TABLE IF NOT EXISTS `mes_recipe_production_site` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `recipe_production_id` BIGINT NOT NULL,
  `site_id` BIGINT NOT NULL,
  `site_num` VARCHAR(32) NOT NULL COMMENT '站点编号 e.g. 030-0 / 060-0 / 180-0',
  `site_name` VARCHAR(64) NOT NULL,
  `process_num` INT NOT NULL COMMENT '本站工序号',
  `next_process_num` INT DEFAULT NULL COMMENT '下一站工序号',
  `inspection_interval` INT NOT NULL DEFAULT 0 COMMENT '抽检间隔(140-0/145-0为清洗间隔)',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_rps_prod` (`recipe_production_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='生产配方站点工艺链明细';

-- 3. 第2层：规格配方 (Spec Recipe)
CREATE TABLE IF NOT EXISTS `mes_recipe_spec` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `spec_name` VARCHAR(64) NOT NULL COMMENT '规格配方名称',
  `recipe_production_id` BIGINT NOT NULL COMMENT '关联Production Recipe',
  `specification_num` VARCHAR(8) NOT NULL COMMENT '4位规格号(自动补零)',
  `mandrel_diameter` DECIMAL(8,2) NOT NULL COMMENT '芯轴直径(mm)',
  `design_milestone` VARCHAR(8) NOT NULL DEFAULT '1' COMMENT '1位设计里程碑',
  `mode` VARCHAR(24) NOT NULL DEFAULT 'AUTO' COMMENT '模式',
  `del_flag` VARCHAR(4) NOT NULL DEFAULT '0',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_spec_name` (`spec_name`),
  KEY `idx_spec_prod` (`recipe_production_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='第2层-规格配方';

-- 4. 第3层：项目配方 (Project Recipe)
CREATE TABLE IF NOT EXISTS `mes_recipe_project` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `project_name` VARCHAR(64) NOT NULL COMMENT '项目配方名称',
  `recipe_specification_id` BIGINT NOT NULL COMMENT '关联Spec Recipe',
  `project_reference` VARCHAR(8) NOT NULL COMMENT '2位项目参考号(自动补零)',
  `sleeve_length` DECIMAL(8,2) NOT NULL DEFAULT 120.00 COMMENT '袖长(mm)',
  `is_siam` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否双胞胎孪生件(IsSiam)',
  `del_flag` VARCHAR(4) NOT NULL DEFAULT '0',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_name` (`project_name`),
  KEY `idx_proj_spec` (`recipe_specification_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='第3层-项目配方';

-- 5. 客户 SPEC 参数与物料同步缓存表 (支持在线模拟与断网本地降级)
CREATE TABLE IF NOT EXISTS `mes_spec_sync_param` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `specification_number` VARCHAR(8) NOT NULL,
  `project_reference` VARCHAR(8) DEFAULT NULL,
  `process_number` INT NOT NULL,
  `parameter_name` VARCHAR(128) NOT NULL,
  `parameter_value_text` VARCHAR(128) DEFAULT NULL,
  `parameter_value_decimal` DECIMAL(12,4) DEFAULT NULL,
  `parameter_value_number` INT DEFAULT NULL,
  `unit` VARCHAR(24) DEFAULT '',
  PRIMARY KEY (`id`),
  KEY `idx_sync_param_spec` (`specification_number`, `process_number`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户SPEC工艺参数本地同步表';

CREATE TABLE IF NOT EXISTS `mes_spec_sync_material` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `specification_number` VARCHAR(8) NOT NULL,
  `project_reference` VARCHAR(8) DEFAULT NULL,
  `process_number` INT NOT NULL,
  `supplier_material_number` VARCHAR(64) DEFAULT NULL COMMENT '外购胶料编号(挤出用)',
  `internal_material_number` VARCHAR(64) DEFAULT NULL COMMENT '内部物料编号(帘线用)',
  `shelf_life_in_days` INT NOT NULL DEFAULT 30 COMMENT '物料有效期(天)',
  PRIMARY KEY (`id`),
  KEY `idx_sync_mat_spec` (`specification_number`, `process_number`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='客户SPEC物料配方本地同步表';

-- 6. 工单历史归档表 (WorksheetHis)
CREATE TABLE IF NOT EXISTS `mes_work_order_his` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `worksheet_id` BIGINT NOT NULL,
  `wo_no` VARCHAR(32) NOT NULL,
  `plan_qty` INT NOT NULL,
  `completed_qty` INT NOT NULL,
  `ng_qty` INT NOT NULL,
  `clear_flag` VARCHAR(4) NOT NULL,
  `archived_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_wo_his_id` (`worksheet_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='工单重复激活归档历史表';

-- 7. 分工序路由追溯主表与参数明细表 (模拟 EXT/COR/VUL/CON/EOL/SI/NOK 分库路由)
CREATE TABLE IF NOT EXISTS `mes_process_exec_header` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `trace_bucket` VARCHAR(16) NOT NULL COMMENT '路由目标库: EXT/COR/VUL/CON/EOL/SI/NOK/MISC',
  `barcode_sleeve` VARCHAR(32) NOT NULL COMMENT '20/22位唯一条码',
  `spec_number` VARCHAR(8) DEFAULT NULL,
  `project_reference` VARCHAR(8) DEFAULT NULL,
  `design_milestone` VARCHAR(8) DEFAULT NULL,
  `station_machine` VARCHAR(32) NOT NULL COMMENT '站点编号 e.g. 030-0',
  `process_step` VARCHAR(64) NOT NULL,
  `process_step_num` INT NOT NULL,
  `result` INT NOT NULL DEFAULT 0 COMMENT '0=OK, 1=NG',
  `result_detail` VARCHAR(128) DEFAULT 'OK',
  `cycle_time_sec` DECIMAL(10,2) DEFAULT 0.00,
  `processing_time_sec` DECIMAL(10,2) DEFAULT 0.00,
  `tray_id` VARCHAR(32) DEFAULT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_exec_barcode` (`barcode_sleeve`, `process_step_num`),
  KEY `idx_exec_bucket` (`trace_bucket`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分工序执行追溯头表';

CREATE TABLE IF NOT EXISTS `mes_process_exec_value` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `header_id` BIGINT NOT NULL,
  `parameter_name` VARCHAR(128) NOT NULL,
  `parameter_type` VARCHAR(16) NOT NULL COMMENT 'Int/Real/String/Boolean',
  `parameter_unit` VARCHAR(24) DEFAULT '',
  `parameter_value_text` VARCHAR(128) DEFAULT NULL,
  `parameter_value_decimal` DECIMAL(12,4) DEFAULT NULL,
  `parameter_value_number` INT DEFAULT NULL,
  `parameter_value_boolean` TINYINT(1) DEFAULT NULL,
  `value_result` VARCHAR(8) DEFAULT '1',
  PRIMARY KEY (`id`),
  KEY `idx_exec_val_hdr` (`header_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='分工序执行追溯传感器参数表';

-- ============================================================================
-- 补充/更新 Sleeve 衬套产线仿真种子数据
-- ============================================================================

UPDATE `mes_line` SET `line_num` = '01' WHERE `line_code` = 'LINE-SMT-01';
UPDATE `mes_line` SET `line_num` = '02' WHERE `line_code` = 'LINE-ASM-02';

INSERT IGNORE INTO `mes_line` (`line_code`, `line_name`, `workshop_code`, `status`, `takt_time_sec`, `oee_target`, `line_num`) VALUES
('LINE-SLV-03', '空气衬套 Sleeve 3号线', 'WS-A1', 'RUNNING', 25, 88.00, '03');

-- 为 LINE-SLV-03 写入典型衬套工艺工位 (010-0 NOK, 030-0 首站进站打码, 060-0/080-0 挤出帘线, 140-0 清洗抽检, 180-0 锥形加热, 050-0 SI监测, 200-0 脱模末站)
INSERT IGNORE INTO `mes_station` (`station_code`, `station_name`, `line_code`, `station_type`, `protocol_type`, `endpoint_url`, `pos_x`, `pos_y`, `status`, `current_temp`, `current_torque`, `cycle_count`, `process_num`, `next_process_num`, `site_category`, `default_use`, `inspection_interval`) VALUES
('010-0', 'NOK不良分拣站', 'LINE-SLV-03', 'NOK', 'OPC_UA', 'opc.tcp://192.168.30.10:4840', 50, 110, 'RUNNING', 24.50, 0.00, 320, 0, NULL, '9', 1, 0),
('030-0', '首站激光打码', 'LINE-SLV-03', 'LOADER', 'OPC_UA', 'opc.tcp://192.168.30.30:4840', 250, 110, 'RUNNING', 28.00, 0.90, 510, 11, 12, '1', 1, 1),
('060-0', '内层胶挤出机', 'LINE-SLV-03', 'EXT', 'OPC_UA', 'opc.tcp://192.168.30.60:4840', 450, 110, 'RUNNING', 92.40, 2.30, 508, 12, 13, '2', 0, 5),
('080-0', '第一层帘线缠绕', 'LINE-SLV-03', 'COR', 'MODBUS_TCP', 'modbus://192.168.30.80:502', 650, 110, 'RUNNING', 44.10, 1.85, 505, 13, 18, '2', 0, 5),
('140-0', '在线清洗抽检站', 'LINE-SLV-03', 'CLEAN', 'MQTT', 'mqtt://192.168.30.140:1883', 850, 110, 'RUNNING', 55.20, 0.60, 502, 18, 30, '2', 0, 20),
('160-0', 'EOL成品力学测试', 'LINE-SLV-03', 'EOL', 'OPC_UA', 'opc.tcp://192.168.30.160:4840', 850, 290, 'RUNNING', 31.00, 3.40, 500, 30, 35, '2', 0, 1),
('180-0', '锥形加热站(Heater)', 'LINE-SLV-03', 'CON', 'OPC_UA', 'opc.tcp://192.168.30.180:4840', 650, 290, 'RUNNING', 115.60, 1.15, 498, 35, 90, '2', 0, 1),
('050-0', 'SI在线监测站', 'LINE-SLV-03', 'SI', 'MQTT', 'mqtt://192.168.30.50:1883', 450, 290, 'RUNNING', 26.80, 0.40, 190, 0, NULL, '9', 0, 1),
('200-0', '全自动脱模下线', 'LINE-SLV-03', 'PACK', 'OPC_UA', 'opc.tcp://192.168.30.200:4840', 250, 290, 'RUNNING', 34.00, 1.70, 496, 90, NULL, '3', 1, 1);

-- 初始化三级配方示范数据 (ZAX 袖型且 060-0/080-0 成对)
INSERT IGNORE INTO `mes_recipe_production` (`id`, `recipe_name`, `sleeve_type`, `process_check`, `check_message`) VALUES
(1, 'RP-ZAX-SLEEVE-STD', 'ZAX', '1', '工艺链校验通过 (OK)');

INSERT IGNORE INTO `mes_recipe_production_site` (`recipe_production_id`, `site_id`, `site_num`, `site_name`, `process_num`, `next_process_num`, `inspection_interval`)
SELECT 1, `id`, `station_code`, `station_name`, `process_num`, `next_process_num`, `inspection_interval`
FROM `mes_station` WHERE `line_code` = 'LINE-SLV-03' AND `station_code` IN ('010-0','030-0','060-0','080-0','140-0','160-0','180-0','200-0')
  AND NOT EXISTS (SELECT 1 FROM `mes_recipe_production_site` WHERE `recipe_production_id` = 1);

INSERT IGNORE INTO `mes_recipe_spec` (`id`, `spec_name`, `recipe_production_id`, `specification_num`, `mandrel_diameter`, `design_milestone`, `mode`) VALUES
(1, 'SPEC-2850-D68', 1, '2850', 68.50, '1', 'AUTO');

INSERT IGNORE INTO `mes_recipe_project` (`id`, `project_name`, `recipe_specification_id`, `project_reference`, `sleeve_length`, `is_siam`) VALUES
(1, 'PROJ-VW-MEB-01', 1, '01', 142.50, 1);

-- 同步客户 SPEC 工艺参数与物料 (用于下发配方与 Heater FloorTime 校验)
INSERT IGNORE INTO `mes_spec_sync_param` (`specification_number`, `project_reference`, `process_number`, `parameter_name`, `parameter_value_text`, `parameter_value_decimal`, `parameter_value_number`, `unit`) VALUES
('2850', '01', 12, 'Extrusion_Inner_Layer_tooling_setup', 'DIE-68.5-A2', NULL, NULL, ''),
('2850', '01', 12, 'targetTickness', NULL, 2.3500, NULL, 'mm'),
('2850', '01', 13, '1st_Cord_Layer_tooling_setup', 'WIND-12T-HEAD', NULL, NULL, ''),
('2850', '01', 13, 'EC 15 Cord distance first layer (axial) – Target', NULL, 1.4500, NULL, 'mm'),
('2850', '01', 18, 'FloorTimeAfterVulcanization', NULL, NULL, 14, 'days');

INSERT IGNORE INTO `mes_spec_sync_material` (`specification_number`, `project_reference`, `process_number`, `supplier_material_number`, `internal_material_number`, `shelf_life_in_days`) VALUES
('2850', '01', 12, 'NR-RUBBER-60SH', NULL, 45),
('2850', '01', 13, NULL, 'CORD-PA66-1400D', 90);

-- 插入一张挂接 Project Recipe 的衬套生产工单
INSERT IGNORE INTO `mes_work_order` (`wo_no`, `product_code`, `product_name`, `line_code`, `route_code`, `plan_qty`, `completed_qty`, `ng_qty`, `status`, `recipe_project_id`, `clear_flag`, `sort_order`) VALUES
('WO-VC-20261126-01', '2850-01', 'ZAX 空气悬架减震袖套', 'LINE-SLV-03', 'RT-ECU-V1', 30, 0, 0, 'CREATED', 1, '1', 1);

-- 初始化一条测试站(30)过站记录与双胞胎映射，方便体验 Heater 校验与追溯
INSERT IGNORE INTO `mes_process_exec_header` (`id`, `trace_bucket`, `barcode_sleeve`, `spec_number`, `project_reference`, `design_milestone`, `station_machine`, `process_step`, `process_step_num`, `result`, `result_detail`, `cycle_time_sec`, `processing_time_sec`, `tray_id`) VALUES
(1, 'EOL', '13285001261126030001', '2850', '01', '1', '160-0', 'EOL成品力学测试', 30, 0, 'OK', 12.40, 9.80, 'TRAY-01');

INSERT IGNORE INTO `mes_process_exec_value` (`header_id`, `parameter_name`, `parameter_type`, `parameter_unit`, `parameter_value_decimal`, `value_result`) VALUES
(1, 'RadialStiffness', 'Real', 'N/mm', 418.5000, '1'),
(1, 'BurstPressure', 'Real', 'bar', 24.8000, '1');
