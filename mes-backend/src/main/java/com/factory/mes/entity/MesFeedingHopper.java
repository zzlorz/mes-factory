package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_feeding_hopper")
public class MesFeedingHopper {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "hopper_code", nullable = false, unique = true, length = 32)
    private String hopperCode;

    @Column(name = "hopper_name", nullable = false, length = 64)
    private String hopperName;

    @Column(name = "line_code", nullable = false, length = 32)
    private String lineCode;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "feeder_type", nullable = false, length = 24)
    private String feederType = "HOPPER";

    @Column(name = "material_code", nullable = false, length = 64)
    private String materialCode;

    @Column(name = "material_name", nullable = false, length = 64)
    private String materialName;

    @Column(name = "current_batch", length = 64)
    private String currentBatch;

    @Column(name = "supplier_code", length = 64)
    private String supplierCode;

    @Column(name = "use_qty", nullable = false)
    private Integer useQty = 1;

    @Column(name = "now_qty", nullable = false)
    private Integer nowQty = 0;

    @Column(name = "max_qty", nullable = false)
    private Integer maxQty = 1000;

    @Column(name = "remind_qty", nullable = false)
    private Integer remindQty = 300;

    @Column(name = "warning_qty", nullable = false)
    private Integer warningQty = 150;

    @Column(name = "shutdown_qty", nullable = false)
    private Integer shutdownQty = 50;

    @Column(nullable = false, length = 16)
    private String status = "NORMAL";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getHopperCode() { return hopperCode; }
    public void setHopperCode(String hopperCode) { this.hopperCode = hopperCode; }
    public String getHopperName() { return hopperName; }
    public void setHopperName(String hopperName) { this.hopperName = hopperName; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getFeederType() { return feederType; }
    public void setFeederType(String feederType) { this.feederType = feederType; }
    public String getMaterialCode() { return materialCode; }
    public void setMaterialCode(String materialCode) { this.materialCode = materialCode; }
    public String getMaterialName() { return materialName; }
    public void setMaterialName(String materialName) { this.materialName = materialName; }
    public String getCurrentBatch() { return currentBatch; }
    public void setCurrentBatch(String currentBatch) { this.currentBatch = currentBatch; }
    public String getSupplierCode() { return supplierCode; }
    public void setSupplierCode(String supplierCode) { this.supplierCode = supplierCode; }
    public Integer getUseQty() { return useQty; }
    public void setUseQty(Integer useQty) { this.useQty = useQty; }
    public Integer getNowQty() { return nowQty; }
    public void setNowQty(Integer nowQty) { this.nowQty = nowQty; }
    public Integer getMaxQty() { return maxQty; }
    public void setMaxQty(Integer maxQty) { this.maxQty = maxQty; }
    public Integer getRemindQty() { return remindQty; }
    public void setRemindQty(Integer remindQty) { this.remindQty = remindQty; }
    public Integer getWarningQty() { return warningQty; }
    public void setWarningQty(Integer warningQty) { this.warningQty = warningQty; }
    public Integer getShutdownQty() { return shutdownQty; }
    public void setShutdownQty(Integer shutdownQty) { this.shutdownQty = shutdownQty; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
