package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_station")
public class MesStation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "station_code", nullable = false, unique = true, length = 32)
    private String stationCode;

    @Column(name = "station_name", nullable = false, length = 64)
    private String stationName;

    @Column(name = "line_code", nullable = false, length = 32)
    private String lineCode;

    @Column(name = "station_type", nullable = false, length = 32)
    private String stationType;

    @Column(name = "protocol_type", nullable = false, length = 24)
    private String protocolType;

    @Column(name = "endpoint_url", nullable = false, length = 128)
    private String endpointUrl;

    @Column(name = "pos_x", nullable = false)
    private Integer posX;

    @Column(name = "pos_y", nullable = false)
    private Integer posY;

    @Column(nullable = false, length = 16)
    private String status;

    @Column(name = "current_temp", precision = 6, scale = 2)
    private BigDecimal currentTemp;

    @Column(name = "current_torque", precision = 6, scale = 2)
    private BigDecimal currentTorque;

    @Column(name = "cycle_count", nullable = false)
    private Long cycleCount;

    @Column(name = "process_num", nullable = false)
    private Integer processNum = 0;

    @Column(name = "next_process_num")
    private Integer nextProcessNum;

    @Column(name = "site_category", nullable = false, length = 4)
    private String siteCategory = "2";

    @Column(name = "default_use", nullable = false)
    private Boolean defaultUse = false;

    @Column(name = "inspection_interval", nullable = false)
    private Integer inspectionInterval = 0;

    @Column(name = "ok_qty", nullable = false)
    private Integer okQty = 0;

    @Column(name = "ng_qty", nullable = false)
    private Integer ngQty = 0;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getStationName() { return stationName; }
    public void setStationName(String stationName) { this.stationName = stationName; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getStationType() { return stationType; }
    public void setStationType(String stationType) { this.stationType = stationType; }
    public String getProtocolType() { return protocolType; }
    public void setProtocolType(String protocolType) { this.protocolType = protocolType; }
    public String getEndpointUrl() { return endpointUrl; }
    public void setEndpointUrl(String endpointUrl) { this.endpointUrl = endpointUrl; }
    public Integer getPosX() { return posX; }
    public void setPosX(Integer posX) { this.posX = posX; }
    public Integer getPosY() { return posY; }
    public void setPosY(Integer posY) { this.posY = posY; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public BigDecimal getCurrentTemp() { return currentTemp; }
    public void setCurrentTemp(BigDecimal currentTemp) { this.currentTemp = currentTemp; }
    public BigDecimal getCurrentTorque() { return currentTorque; }
    public void setCurrentTorque(BigDecimal currentTorque) { this.currentTorque = currentTorque; }
    public Long getCycleCount() { return cycleCount; }
    public void setCycleCount(Long cycleCount) { this.cycleCount = cycleCount; }
    public Integer getProcessNum() { return processNum; }
    public void setProcessNum(Integer processNum) { this.processNum = processNum; }
    public Integer getNextProcessNum() { return nextProcessNum; }
    public void setNextProcessNum(Integer nextProcessNum) { this.nextProcessNum = nextProcessNum; }
    public String getSiteCategory() { return siteCategory; }
    public void setSiteCategory(String siteCategory) { this.siteCategory = siteCategory; }
    public Boolean getDefaultUse() { return defaultUse; }
    public void setDefaultUse(Boolean defaultUse) { this.defaultUse = defaultUse; }
    public Integer getInspectionInterval() { return inspectionInterval; }
    public void setInspectionInterval(Integer inspectionInterval) { this.inspectionInterval = inspectionInterval; }
    public Integer getOkQty() { return okQty; }
    public void setOkQty(Integer okQty) { this.okQty = okQty; }
    public Integer getNgQty() { return ngQty; }
    public void setNgQty(Integer ngQty) { this.ngQty = ngQty; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
