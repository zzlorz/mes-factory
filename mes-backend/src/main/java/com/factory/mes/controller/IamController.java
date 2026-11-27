package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.SysAuditLog;
import com.factory.mes.entity.SysRole;
import com.factory.mes.entity.SysUser;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/iam")
public class IamController {

    private final AuthService authService;
    private final AuditService auditService;
    private final String deviceToken;

    public IamController(
            AuthService authService,
            AuditService auditService,
            @Value("${mes.auth.device-token:MES-EDGE-DEV-KEY-2026}") String deviceToken) {
        this.authService = authService;
        this.auditService = auditService;
        this.deviceToken = deviceToken;
    }

    @GetMapping("/users")
    @RequirePermission("view:iam")
    public ApiResponse<List<Map<String, Object>>> listUsers() {
        return ApiResponse.ok(authService.listAllUsers());
    }

    public record SaveUserReq(
            Long id,
            String empNo,
            String displayName,
            String password,
            String badgeCode,
            String lineScope,
            List<String> roleCodes
    ) {}

    @PostMapping("/users")
    @RequirePermission("action:iam:manage")
    public ApiResponse<Map<String, Object>> saveUser(@RequestBody SaveUserReq req) {
        return ApiResponse.ok("人员与授权配置已保存",
                authService.saveUser(req.id(), req.empNo(), req.displayName(), req.password(),
                        req.badgeCode(), req.lineScope(), req.roleCodes()));
    }

    @PatchMapping("/users/{id}/status")
    @RequirePermission("action:iam:manage")
    public ApiResponse<SysUser> toggleUser(@PathVariable Long id, @RequestParam boolean enabled) {
        return ApiResponse.ok(enabled ? "账号已启用" : "账号已停用", authService.toggleUserStatus(id, enabled));
    }

    @GetMapping("/roles")
    @RequirePermission("view:iam")
    public ApiResponse<List<SysRole>> listRoles() {
        return ApiResponse.ok(authService.listAllRoles());
    }

    public record RolePermsReq(List<String> permissions) {}

    @PutMapping("/roles/{id}/permissions")
    @RequirePermission("action:iam:manage")
    public ApiResponse<SysRole> updateRolePermissions(@PathVariable Long id, @RequestBody RolePermsReq req) {
        return ApiResponse.ok("角色权限矩阵已更新", authService.updateRolePermissions(id, req.permissions()));
    }

    @GetMapping("/audit-logs")
    @RequirePermission("view:iam")
    public ApiResponse<List<SysAuditLog>> auditLogs() {
        return ApiResponse.ok(auditService.listRecentLogs());
    }

    @GetMapping("/machine-auth-info")
    @RequirePermission("view:iam")
    public ApiResponse<Map<String, Object>> machineAuthInfo() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("headerName", "X-Device-Token");
        info.put("deviceIdHeader", "X-Device-Id");
        info.put("sampleToken", deviceToken);
        info.put("allowedPaths", List.of(
                "/api/scada-sim/**", "/api/telemetry/**", "/api/wip/pass",
                "/api/twin/**", "/api/feeding/**", "/api/equipment/toolings/**", "/api/equipment/andon/trigger"
        ));
        info.put("description", "上位机 SCADA / LabVIEW / L2 边缘网关使用固定设备令牌鉴权，不受人员交接班 JWT 过期影响，保障 7x24 小时产线不断线。");
        return ApiResponse.ok(info);
    }
}
