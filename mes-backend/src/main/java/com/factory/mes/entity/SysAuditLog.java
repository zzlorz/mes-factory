package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "sys_audit_log")
public class SysAuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "operator_emp_no", nullable = false, length = 32)
    private String operatorEmpNo;

    @Column(name = "operator_name", nullable = false, length = 64)
    private String operatorName;

    @Column(name = "operator_roles", nullable = false, length = 128)
    private String operatorRoles;

    @Column(name = "auth_channel", nullable = false, length = 32)
    private String authChannel = "USER_JWT";

    @Column(name = "module_name", nullable = false, length = 64)
    private String moduleName;

    @Column(name = "action_name", nullable = false, length = 64)
    private String actionName;

    @Column(name = "target_key", length = 128)
    private String targetKey;

    @Column(length = 512)
    private String detail;

    @Column(name = "client_ip", length = 64)
    private String clientIp;

    @Column(name = "result_status", nullable = false, length = 16)
    private String resultStatus = "SUCCESS";

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getOperatorEmpNo() { return operatorEmpNo; }
    public void setOperatorEmpNo(String operatorEmpNo) { this.operatorEmpNo = operatorEmpNo; }
    public String getOperatorName() { return operatorName; }
    public void setOperatorName(String operatorName) { this.operatorName = operatorName; }
    public String getOperatorRoles() { return operatorRoles; }
    public void setOperatorRoles(String operatorRoles) { this.operatorRoles = operatorRoles; }
    public String getAuthChannel() { return authChannel; }
    public void setAuthChannel(String authChannel) { this.authChannel = authChannel; }
    public String getModuleName() { return moduleName; }
    public void setModuleName(String moduleName) { this.moduleName = moduleName; }
    public String getActionName() { return actionName; }
    public void setActionName(String actionName) { this.actionName = actionName; }
    public String getTargetKey() { return targetKey; }
    public void setTargetKey(String targetKey) { this.targetKey = targetKey; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public String getClientIp() { return clientIp; }
    public void setClientIp(String clientIp) { this.clientIp = clientIp; }
    public String getResultStatus() { return resultStatus; }
    public void setResultStatus(String resultStatus) { this.resultStatus = resultStatus; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
