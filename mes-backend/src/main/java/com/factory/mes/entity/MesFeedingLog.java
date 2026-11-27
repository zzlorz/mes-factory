package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_feeding_log")
public class MesFeedingLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "hopper_code", nullable = false, length = 32)
    private String hopperCode;

    @Column(name = "line_code", nullable = false, length = 32)
    private String lineCode;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "action_type", nullable = false, length = 24)
    private String actionType;

    @Column(name = "spec_num", length = 16)
    private String specNum;

    @Column(name = "material_code", nullable = false, length = 64)
    private String materialCode;

    @Column(name = "scan_batch", length = 64)
    private String scanBatch;

    @Column(name = "supplier_code", length = 64)
    private String supplierCode;

    @Column(name = "qty_delta", nullable = false)
    private Integer qtyDelta = 0;

    @Column(name = "qty_after", nullable = false)
    private Integer qtyAfter = 0;

    @Column(name = "verify_result", nullable = false, length = 8)
    private String verifyResult = "OK";

    @Column(name = "verify_message", length = 255)
    private String verifyMessage;

    @Column(name = "operator_id", length = 32)
    private String operatorId;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getHopperCode() { return hopperCode; }
    public void setHopperCode(String hopperCode) { this.hopperCode = hopperCode; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getActionType() { return actionType; }
    public void setActionType(String actionType) { this.actionType = actionType; }
    public String getSpecNum() { return specNum; }
    public void setSpecNum(String specNum) { this.specNum = specNum; }
    public String getMaterialCode() { return materialCode; }
    public void setMaterialCode(String materialCode) { this.materialCode = materialCode; }
    public String getScanBatch() { return scanBatch; }
    public void setScanBatch(String scanBatch) { this.scanBatch = scanBatch; }
    public String getSupplierCode() { return supplierCode; }
    public void setSupplierCode(String supplierCode) { this.supplierCode = supplierCode; }
    public Integer getQtyDelta() { return qtyDelta; }
    public void setQtyDelta(Integer qtyDelta) { this.qtyDelta = qtyDelta; }
    public Integer getQtyAfter() { return qtyAfter; }
    public void setQtyAfter(Integer qtyAfter) { this.qtyAfter = qtyAfter; }
    public String getVerifyResult() { return verifyResult; }
    public void setVerifyResult(String verifyResult) { this.verifyResult = verifyResult; }
    public String getVerifyMessage() { return verifyMessage; }
    public void setVerifyMessage(String verifyMessage) { this.verifyMessage = verifyMessage; }
    public String getOperatorId() { return operatorId; }
    public void setOperatorId(String operatorId) { this.operatorId = operatorId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
