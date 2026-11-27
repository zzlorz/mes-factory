package com.factory.mes.security;

import com.factory.mes.entity.SysRole;
import com.factory.mes.entity.SysUser;
import com.factory.mes.entity.SysUserRole;
import com.factory.mes.repository.SysRoleRepository;
import com.factory.mes.repository.SysUserRepository;
import com.factory.mes.repository.SysUserRoleRepository;
import com.factory.mes.service.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class AuthInterceptor implements HandlerInterceptor {

    private static final Set<String> MACHINE_PERMISSIONS = Set.of(
            "view:twin", "view:telemetry", "view:execution", "view:wip", "view:feeding", "view:equipment",
            "action:scada:sim", "action:wip:pass", "action:gateway:control",
            "action:feeding:load", "action:equipment:maintain", "action:andon:handle"
    );

    private final JwtUtil jwtUtil;
    private final SysUserRepository userRepo;
    private final SysUserRoleRepository userRoleRepo;
    private final SysRoleRepository roleRepo;
    private final AuditService auditService;
    private final String deviceToken;

    public AuthInterceptor(
            JwtUtil jwtUtil,
            SysUserRepository userRepo,
            SysUserRoleRepository userRoleRepo,
            SysRoleRepository roleRepo,
            AuditService auditService,
            @Value("${mes.auth.device-token:MES-EDGE-DEV-KEY-2026}") String deviceToken) {
        this.jwtUtil = jwtUtil;
        this.userRepo = userRepo;
        this.userRoleRepo = userRoleRepo;
        this.roleRepo = roleRepo;
        this.auditService = auditService;
        this.deviceToken = deviceToken;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (path.startsWith("/api/auth/login")
                || path.startsWith("/api/auth/badge-login")
                || path.startsWith("/api/auth/demo-accounts")) {
            return true;
        }

        AuthPrincipal principal = authenticate(request, path);
        AuthUserContext.set(principal);

        if (handler instanceof HandlerMethod hm) {
            RequirePermission ann = hm.getMethodAnnotation(RequirePermission.class);
            if (ann == null) {
                ann = hm.getBeanType().getAnnotation(RequirePermission.class);
            }
            if (ann != null && !principal.hasAnyPermission(ann.value())) {
                String needed = String.join(" | ", ann.value());
                auditService.recordDenied(
                        principal,
                        resolveModule(path),
                        request.getMethod() + " " + path,
                        needed,
                        "权限拦截：当前角色 [" + principal.rolesCsv() + "] 缺少所需权限 [" + needed + "]",
                        extractIp(request)
                );
                throw new AuthException(
                        HttpStatus.FORBIDDEN,
                        "FORBIDDEN",
                        "权限不足：当前岗位 [" + principal.rolesCsv() + "] 无权执行此操作（需要 " + needed + "）"
                );
            }
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        AuthUserContext.clear();
    }

    private AuthPrincipal authenticate(HttpServletRequest request, String path) {
        // 1. 优先检查人机双轨中的设备级 M2M 鉴权通道 (SCADA / 边缘网关 / 扫码终端直连)
        String devKey = request.getHeader("X-Device-Token");
        if (devKey != null && !devKey.isBlank()) {
            boolean isMachinePath = path.startsWith("/api/scada-sim")
                    || path.startsWith("/api/telemetry")
                    || path.startsWith("/api/wip/pass")
                    || path.startsWith("/api/twin")
                    || path.startsWith("/api/feeding")
                    || path.startsWith("/api/equipment/toolings")
                    || path.startsWith("/api/equipment/andon/trigger");
            if (!isMachinePath) {
                throw new AuthException(HttpStatus.FORBIDDEN, "DEVICE_PATH_FORBIDDEN", "设备令牌仅限访问采集与过站通道，禁止操作管理接口");
            }
            if (!deviceToken.equals(devKey.trim())) {
                throw new AuthException(HttpStatus.UNAUTHORIZED, "INVALID_DEVICE_TOKEN", "设备通信密钥 X-Device-Token 无效");
            }
            String stationTag = request.getHeader("X-Device-Id");
            String deviceId = (stationTag != null && !stationTag.isBlank()) ? stationTag.trim() : "SCADA-EDGE";
            return new AuthPrincipal(
                    0L,
                    deviceId,
                    "边缘网关/上位机(" + deviceId + ")",
                    Set.of("DEVICE"),
                    MACHINE_PERMISSIONS,
                    "ALL",
                    "DEVICE_TOKEN"
            );
        }

        // 2. 人工 WEB 端 JWT 鉴权通道
        String authHeader = request.getHeader("Authorization");
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "请先使用工号或刷工牌登录系统");
        }
        String token = authHeader.substring(7).trim();
        Map<String, Object> claims = jwtUtil.parseAndValidate(token);
        if (claims == null) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "TOKEN_EXPIRED", "登录会话已过期或令牌无效，请重新登录");
        }

        String empNo = String.valueOf(claims.get("sub"));
        String channel = String.valueOf(claims.getOrDefault("ch", "USER_JWT"));
        SysUser user = userRepo.findByEmpNo(empNo)
                .orElseThrow(() -> new AuthException(HttpStatus.UNAUTHORIZED, "USER_NOT_FOUND", "用户不存在或已移除"));
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "USER_DISABLED", "账号已被停用，请联系管理员");
        }

        List<SysUserRole> links = userRoleRepo.findByUserId(user.getId());
        Set<Long> roleIds = links.stream().map(SysUserRole::getRoleId).collect(Collectors.toSet());
        List<SysRole> roles = roleIds.isEmpty() ? List.of() : roleRepo.findAllById(roleIds);

        Set<String> roleCodes = new HashSet<>();
        Set<String> perms = new HashSet<>();
        for (SysRole role : roles) {
            roleCodes.add(role.getRoleCode());
            if (role.getPermissions() != null) {
                Arrays.stream(role.getPermissions().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .forEach(perms::add);
            }
        }

        return new AuthPrincipal(
                user.getId(),
                user.getEmpNo(),
                user.getDisplayName(),
                roleCodes,
                perms,
                user.getLineScope(),
                channel
        );
    }

    private String resolveModule(String path) {
        if (path.startsWith("/api/recipe-pyramid")) return "三级配方与工艺链";
        if (path.startsWith("/api/routes")) return "工艺路线编排";
        if (path.startsWith("/api/work-orders")) return "工单排产";
        if (path.startsWith("/api/wip")) return "过站状态机";
        if (path.startsWith("/api/scada-sim")) return "上位机进出站";
        if (path.startsWith("/api/twin")) return "车间数字孪生";
        if (path.startsWith("/api/telemetry")) return "边缘网关遥测";
        if (path.startsWith("/api/feeding")) return "上料防错与振动盘";
        if (path.startsWith("/api/equipment")) return "工装寿命与Andon";
        if (path.startsWith("/api/quality")) return "质量分析与处置";
        if (path.startsWith("/api/iam")) return "用户与权限";
        return "MES";
    }

    public static String extractIp(HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) {
            return fwd.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
