package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.AuthService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final AuditService auditService;

    public AuthController(AuthService authService, AuditService auditService) {
        this.authService = authService;
        this.auditService = auditService;
    }

    public record LoginReq(String empNo, String password) {}

    @PostMapping("/login")
    public ApiResponse<Map<String, Object>> login(@RequestBody LoginReq req) {
        return ApiResponse.ok("登录成功", authService.loginByPassword(req.empNo(), req.password()));
    }

    public record BadgeLoginReq(String badgeCode) {}

    @PostMapping("/badge-login")
    public ApiResponse<Map<String, Object>> badgeLogin(@RequestBody BadgeLoginReq req) {
        return ApiResponse.ok("工牌刷卡上岗成功", authService.loginByBadge(req.badgeCode()));
    }

    @GetMapping("/demo-accounts")
    public ApiResponse<List<Map<String, Object>>> demoAccounts() {
        return ApiResponse.ok(authService.listDemoAccounts());
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, Object>> me() {
        AuthPrincipal principal = AuthUserContext.get();
        return ApiResponse.ok(authService.profileFromPrincipal(principal));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout() {
        AuthPrincipal p = AuthUserContext.get();
        if (p != null) {
            auditService.recordAuth(
                    p.empNo(),
                    p.displayName(),
                    p.rolesCsv(),
                    p.authChannel(),
                    "退出登录",
                    "SUCCESS",
                    "用户主动退出或交接班下线"
            );
        }
        return ApiResponse.ok("已退出登录", null);
    }
}
