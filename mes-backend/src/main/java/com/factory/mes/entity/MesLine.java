package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_line")
public class MesLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "line_code", nullable = false, unique = true, length = 32)
    private String lineCode;

    @Column(name = "line_name", nullable = false, length = 64)
    private String lineName;

    @Column(name = "workshop_code", nullable = false, length = 32)
    private String workshopCode;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "takt_time_sec", nullable = false)
    private Integer taktTimeSec;

    @Column(name = "oee_target", nullable = false, precision = 5, scale = 2)
    private BigDecimal oeeTarget;

    @Column(name = "line_num", nullable = false, length = 8)
    private String lineNum = "01";

    @Column(name = "customer_db_status", nullable = false, length = 4)
    private String customerDbStatus = "0";

    @Column(name = "local_db_fallback", nullable = false, length = 4)
    private String localDbFallback = "1";

    @Column(name = "clear_line_confirmed", nullable = false)
    private Boolean clearLineConfirmed = true;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getLineName() { return lineName; }
    public void setLineName(String lineName) { this.lineName = lineName; }
    public String getWorkshopCode() { return workshopCode; }
    public void setWorkshopCode(String workshopCode) { this.workshopCode = workshopCode; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Integer getTaktTimeSec() { return taktTimeSec; }
    public void setTaktTimeSec(Integer taktTimeSec) { this.taktTimeSec = taktTimeSec; }
    public BigDecimal getOeeTarget() { return oeeTarget; }
    public void setOeeTarget(BigDecimal oeeTarget) { this.oeeTarget = oeeTarget; }
    public String getLineNum() { return lineNum; }
    public void setLineNum(String lineNum) { this.lineNum = lineNum; }
    public String getCustomerDbStatus() { return customerDbStatus; }
    public void setCustomerDbStatus(String customerDbStatus) { this.customerDbStatus = customerDbStatus; }
    public String getLocalDbFallback() { return localDbFallback; }
    public void setLocalDbFallback(String localDbFallback) { this.localDbFallback = localDbFallback; }
    public Boolean getClearLineConfirmed() { return clearLineConfirmed; }
    public void setClearLineConfirmed(Boolean clearLineConfirmed) { this.clearLineConfirmed = clearLineConfirmed; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
