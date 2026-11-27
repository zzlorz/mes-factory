package com.factory.mes.service;

import com.factory.mes.entity.SysAuditLog;
import com.factory.mes.repository.SysAuditLogRepository;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;

@Service
public class AuditService {

    private final SysAuditLogRepository auditRepo;

    public AuditService(SysAuditLogRepository auditRepo) {
        this.auditRepo = auditRepo;
    }

    public void record(String moduleName, String actionName, String targetKey, String detail) {
        AuthPrincipal p = AuthUserContext.get();
        String empNo = p != null ? p.empNo() : "SYSTEM";
        String name = p != null ? p.displayName() : "系统任务";
        String roles = p != null ? p.rolesCsv() : "SYSTEM";
        String channel = p != null ? p.authChannel() : "INTERNAL";
        saveLog(empNo, name, roles, channel, moduleName, actionName, targetKey, detail, currentIp(), "SUCCESS");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordDenied(
            AuthPrincipal p,
            String moduleName,
            String actionName,
            String targetKey,
            String detail,
            String clientIp) {
        String empNo = p != null ? p.empNo() : "ANONYMOUS";
        String name = p != null ? p.displayName() : "未认证访客";
        String roles = p != null ? p.rolesCsv() : "NONE";
        String channel = p != null ? p.authChannel() : "USER_JWT";
        saveLog(empNo, name, roles, channel, moduleName, actionName, targetKey, detail,
                clientIp != null ? clientIp : currentIp(), "DENIED");
    }

    public void recordAuth(
            String empNo,
            String displayName,
            String roles,
            String channel,
            String actionName,
            String resultStatus,
            String detail) {
        saveLog(empNo, displayName, roles, channel, "认证与切班", actionName, empNo, detail, currentIp(), resultStatus);
    }

    public List<SysAuditLog> listRecentLogs() {
        return auditRepo.findTop100ByOrderByIdDesc();
    }

    private void saveLog(
            String empNo,
            String name,
            String roles,
            String channel,
            String moduleName,
            String actionName,
            String targetKey,
            String detail,
            String ip,
            String status) {
        SysAuditLog log = new SysAuditLog();
        log.setOperatorEmpNo(trim(empNo, 32));
        log.setOperatorName(trim(name, 64));
        log.setOperatorRoles(trim(roles, 128));
        log.setAuthChannel(trim(channel, 32));
        log.setModuleName(trim(moduleName, 64));
        log.setActionName(trim(actionName, 64));
        log.setTargetKey(trim(targetKey, 128));
        log.setDetail(trim(detail, 500));
        log.setClientIp(trim(ip, 64));
        log.setResultStatus(trim(status, 16));
        auditRepo.save(log);
    }

    private String currentIp() {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs instanceof ServletRequestAttributes sra) {
            HttpServletRequest req = sra.getRequest();
            String fwd = req.getHeader("X-Forwarded-For");
            if (fwd != null && !fwd.isBlank()) {
                return fwd.split(",")[0].trim();
            }
            return req.getRemoteAddr();
        }
        return "LOCAL";
    }

    private String trim(String val, int max) {
        if (val == null) return null;
        return val.length() <= max ? val : val.substring(0, max - 3) + "...";
    }
}
