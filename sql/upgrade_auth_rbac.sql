-- ============================================================================
-- MES 用户、RBAC 角色、产线数据域与关键操作审计日志扩展脚本 (MySQL 5.7+)
-- ============================================================================

USE `mes_factory`;

-- 1. 系统角色表 (RBAC Role & Permission Matrix)
CREATE TABLE IF NOT EXISTS `sys_role` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `role_code` VARCHAR(32) NOT NULL COMMENT '角色编码: ADMIN/PE/PMC/QE/OPERATOR',
  `role_name` VARCHAR(64) NOT NULL COMMENT '角色名称',
  `description` VARCHAR(255) DEFAULT NULL COMMENT '职责说明',
  `permissions` VARCHAR(1000) NOT NULL COMMENT '逗号分隔权限点列表 (view:* / action:*)',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MES系统角色权限表';

-- 2. 系统用户与车间工牌表 (User, RFID Badge & Line Scope)
CREATE TABLE IF NOT EXISTS `sys_user` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `emp_no` VARCHAR(32) NOT NULL COMMENT '工号/登录账号',
  `display_name` VARCHAR(64) NOT NULL COMMENT '姓名/称谓',
  `password_hash` VARCHAR(128) NOT NULL COMMENT 'PBKDF2加盐密码摘要(salt:hash)',
  `badge_code` VARCHAR(64) DEFAULT NULL COMMENT 'RFID工牌卡号(支持刷卡快速切班)',
  `line_scope` VARCHAR(128) NOT NULL DEFAULT 'ALL' COMMENT '产线数据域(ALL 或逗号分隔产线编码)',
  `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '是否启用 1=启用 0=停用',
  `last_login_at` DATETIME DEFAULT NULL COMMENT '最近登录时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_emp_no` (`emp_no`),
  UNIQUE KEY `uk_badge_code` (`badge_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MES系统用户与工牌表';

-- 3. 用户-角色关联表
CREATE TABLE IF NOT EXISTS `sys_user_role` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `user_id` BIGINT NOT NULL,
  `role_id` BIGINT NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_role` (`user_id`, `role_id`),
  KEY `idx_ur_user` (`user_id`),
  KEY `idx_ur_role` (`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户角色关联表';

-- 4. 关键业务与安全越权审计日志表
CREATE TABLE IF NOT EXISTS `sys_audit_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT,
  `operator_emp_no` VARCHAR(32) NOT NULL COMMENT '操作人工号或设备标识',
  `operator_name` VARCHAR(64) NOT NULL COMMENT '操作人姓名',
  `operator_roles` VARCHAR(128) NOT NULL COMMENT '操作人角色集合',
  `auth_channel` VARCHAR(32) NOT NULL DEFAULT 'USER_JWT' COMMENT 'USER_JWT/BADGE_SWIPE/DEVICE_TOKEN',
  `module_name` VARCHAR(64) NOT NULL COMMENT '所属模块',
  `action_name` VARCHAR(64) NOT NULL COMMENT '操作动作',
  `target_key` VARCHAR(128) DEFAULT NULL COMMENT '操作对象标识(工单号/SN/配方名等)',
  `detail` VARCHAR(512) DEFAULT NULL COMMENT '详细审计快照/拦截原因',
  `client_ip` VARCHAR(64) DEFAULT NULL COMMENT '来源IP',
  `result_status` VARCHAR(16) NOT NULL DEFAULT 'SUCCESS' COMMENT 'SUCCESS/DENIED/FAILED',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_audit_time` (`created_at`),
  KEY `idx_audit_op` (`operator_emp_no`),
  KEY `idx_audit_status` (`result_status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='MES关键操作与安全审计日志表';

-- 5. 预置 5 大工业角色
INSERT IGNORE INTO `sys_role` (`role_code`, `role_name`, `description`, `permissions`) VALUES
('ADMIN', '系统管理员', '拥有全厂区全功能配置、用户角色授权与安全审计查看权限',
 'view:twin,view:telemetry,view:pyramid,view:workorder,view:route,view:execution,view:wip,view:iam,action:station:control,action:gateway:control,action:recipe:edit,action:route:edit,action:workorder:manage,action:line:clear,action:wip:pass,action:wip:rework,action:scada:sim,action:iam:manage'),
('PE', '工艺工程师 (PE)', '负责 AntV X6 工艺路线编排、三级配方配置、5大工艺链校验与孪生遥测分析',
 'view:twin,view:telemetry,view:pyramid,view:route,view:execution,action:station:control,action:recipe:edit,action:route:edit'),
('PMC', '生产计划员 (PMC)', '负责工单排产优先级、清线控制标志设定、下达开工与 SCADA 全线配方下发',
 'view:twin,view:pyramid,view:workorder,view:route,view:wip,action:workorder:manage,action:wip:pass'),
('QE', '质量工程师 (QE)', '拥有 NG_HOLD 不良品返修放行、客户库降级容灾控制与 20位条码全流程追溯权限',
 'view:twin,view:telemetry,view:pyramid,view:execution,view:wip,view:iam,action:recipe:edit,action:wip:rework,action:line:clear'),
('OPERATOR', '产线操作员/班长', '仅限所属产线数据域内执行扫码过站、清线防混料确认与上位机仿真执行',
 'view:twin,view:execution,view:wip,action:wip:pass,action:line:clear,action:scada:sim');
