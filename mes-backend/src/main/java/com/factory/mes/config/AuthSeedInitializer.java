package com.factory.mes.config;

import com.factory.mes.entity.SysRole;
import com.factory.mes.entity.SysUser;
import com.factory.mes.entity.SysUserRole;
import com.factory.mes.repository.SysRoleRepository;
import com.factory.mes.repository.SysUserRepository;
import com.factory.mes.repository.SysUserRoleRepository;
import com.factory.mes.security.PasswordUtil;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Component
public class AuthSeedInitializer implements CommandLineRunner {

    private final SysRoleRepository roleRepo;
    private final SysUserRepository userRepo;
    private final SysUserRoleRepository userRoleRepo;

    public AuthSeedInitializer(
            SysRoleRepository roleRepo,
            SysUserRepository userRepo,
            SysUserRoleRepository userRoleRepo) {
        this.roleRepo = roleRepo;
        this.userRepo = userRepo;
        this.userRoleRepo = userRoleRepo;
    }

    @Override
    @Transactional
    public void run(String... args) {
        ensureRole("ADMIN", "系统管理员", "拥有全厂区全功能配置、用户角色授权与安全审计查看权限",
                "view:twin,view:telemetry,view:pyramid,view:workorder,view:route,view:execution,view:wip,view:iam,view:feeding,view:equipment,view:quality,"
                        + "action:station:control,action:gateway:control,action:recipe:edit,action:route:edit,"
                        + "action:workorder:manage,action:line:clear,action:wip:pass,action:wip:rework,action:scada:sim,action:iam:manage,"
                        + "action:feeding:load,action:equipment:maintain,action:andon:handle");

        ensureRole("PE", "工艺工程师 (PE)", "负责 AntV X6 工艺路线编排、三级配方配置、5大工艺链校验与孪生遥测分析",
                "view:twin,view:telemetry,view:pyramid,view:route,view:execution,view:feeding,view:equipment,view:quality,"
                        + "action:station:control,action:recipe:edit,action:route:edit,action:equipment:maintain,action:andon:handle");

        ensureRole("PMC", "生产计划员 (PMC)", "负责工单排产优先级、清线控制标志设定、下达开工与 SCADA 全线配方下发",
                "view:twin,view:pyramid,view:workorder,view:route,view:wip,view:feeding,view:quality,"
                        + "action:workorder:manage,action:wip:pass");

        ensureRole("QE", "质量工程师 (QE)", "拥有 NG_HOLD 不良品返修放行、客户库降级容灾控制与 20位条码全流程追溯权限",
                "view:twin,view:telemetry,view:pyramid,view:execution,view:wip,view:iam,view:feeding,view:equipment,view:quality,"
                        + "action:recipe:edit,action:wip:rework,action:line:clear,action:andon:handle");

        ensureRole("OPERATOR", "产线操作员/班长", "仅限所属产线数据域内执行扫码过站、清线防混料确认与上位机仿真执行",
                "view:twin,view:execution,view:wip,view:feeding,view:equipment,"
                        + "action:wip:pass,action:line:clear,action:scada:sim,action:feeding:load,action:andon:handle");

        ensureUser("admin", "系统管理员", "123456", "RFID-ADMIN-0001", "ALL", "ADMIN");
        ensureUser("pe01", "张工 (PE工艺)", "123456", "RFID-PE-1001", "ALL", "PE");
        ensureUser("pmc01", "李调度 (PMC计划)", "123456", "RFID-PMC-2001", "ALL", "PMC");
        ensureUser("qe01", "王工 (QE质量)", "123456", "RFID-QE-3001", "ALL", "QE");
        ensureUser("op01", "陈师傅 (衬套线班长)", "123456", "RFID-OP-4001", "LINE-SLV-03", "OPERATOR");
        ensureUser("op02", "赵师傅 (SMT电子线)", "123456", "RFID-OP-4002", "LINE-SMT-01,LINE-ASM-02", "OPERATOR");
    }

    private void ensureRole(String code, String name, String desc, String permissions) {
        if (roleRepo.findByRoleCode(code).isEmpty()) {
            SysRole role = new SysRole();
            role.setRoleCode(code);
            role.setRoleName(name);
            role.setDescription(desc);
            role.setPermissions(permissions);
            roleRepo.save(role);
        }
    }

    private void ensureUser(
            String empNo,
            String displayName,
            String rawPassword,
            String badgeCode,
            String lineScope,
            String roleCode) {
        if (userRepo.findByEmpNo(empNo).isPresent()) {
            return;
        }
        SysUser user = new SysUser();
        user.setEmpNo(empNo);
        user.setDisplayName(displayName);
        user.setPasswordHash(PasswordUtil.hash(rawPassword));
        user.setBadgeCode(badgeCode);
        user.setLineScope(lineScope);
        user.setEnabled(true);
        SysUser saved = userRepo.save(user);

        SysRole role = roleRepo.findByRoleCode(roleCode).orElse(null);
        if (role != null) {
            List<SysUserRole> existing = userRoleRepo.findByUserId(saved.getId());
            if (existing.isEmpty()) {
                SysUserRole link = new SysUserRole();
                link.setUserId(saved.getId());
                link.setRoleId(role.getId());
                userRoleRepo.save(link);
            }
        }
    }
}
