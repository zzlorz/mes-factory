package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_tooling_asset")
public class MesToolingAsset {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "tool_code", nullable = false, unique = true, length = 32)
    private String toolCode;

    @Column(name = "tool_name", nullable = false, length = 64)
    private String toolName;

    @Column(name = "tool_type", nullable = false, length = 32)
    private String toolType;

    @Column(name = "line_code", nullable = false, length = 32)
    private String lineCode;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "sn_no", nullable = false, length = 64)
    private String snNo;

    @Column(name = "now_times", nullable = false)
    private Integer nowTimes = 0;

    @Column(name = "max_times", nullable = false)
    private Integer maxTimes = 10000;

    @Column(name = "warn_ratio_percent", nullable = false)
    private Integer warnRatioPercent = 85;

    @Column(name = "install_date", nullable = false)
    private LocalDate installDate;

    @Column(name = "expire_date", nullable = false)
    private LocalDate expireDate;

    @Column(name = "health_status", nullable = false, length = 16)
    private String healthStatus = "HEALTHY";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getToolCode() { return toolCode; }
    public void setToolCode(String toolCode) { this.toolCode = toolCode; }
    public String getToolName() { return toolName; }
    public void setToolName(String toolName) { this.toolName = toolName; }
    public String getToolType() { return toolType; }
    public void setToolType(String toolType) { this.toolType = toolType; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getSnNo() { return snNo; }
    public void setSnNo(String snNo) { this.snNo = snNo; }
    public Integer getNowTimes() { return nowTimes; }
    public void setNowTimes(Integer nowTimes) { this.nowTimes = nowTimes; }
    public Integer getMaxTimes() { return maxTimes; }
    public void setMaxTimes(Integer maxTimes) { this.maxTimes = maxTimes; }
    public Integer getWarnRatioPercent() { return warnRatioPercent; }
    public void setWarnRatioPercent(Integer warnRatioPercent) { this.warnRatioPercent = warnRatioPercent; }
    public LocalDate getInstallDate() { return installDate; }
    public void setInstallDate(LocalDate installDate) { this.installDate = installDate; }
    public LocalDate getExpireDate() { return expireDate; }
    public void setExpireDate(LocalDate expireDate) { this.expireDate = expireDate; }
    public String getHealthStatus() { return healthStatus; }
    public void setHealthStatus(String healthStatus) { this.healthStatus = healthStatus; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
