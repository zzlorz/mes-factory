package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_pass_log")
public class MesPassLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "request_id", nullable = false, unique = true, length = 64)
    private String requestId;

    @Column(nullable = false, length = 64)
    private String sn;

    @Column(name = "wo_no", nullable = false, length = 32)
    private String woNo;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "from_state", nullable = false, length = 16)
    private String fromState;

    @Column(name = "to_state", nullable = false, length = 16)
    private String toState;

    @Column(nullable = false, length = 16)
    private String result;

    @Column(name = "defect_code", length = 32)
    private String defectCode;

    @Column(name = "cycle_ms", nullable = false)
    private Integer cycleMs = 0;

    @Column(name = "operator_id", length = 32)
    private String operatorId;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRequestId() { return requestId; }
    public void setRequestId(String requestId) { this.requestId = requestId; }
    public String getSn() { return sn; }
    public void setSn(String sn) { this.sn = sn; }
    public String getWoNo() { return woNo; }
    public void setWoNo(String woNo) { this.woNo = woNo; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getFromState() { return fromState; }
    public void setFromState(String fromState) { this.fromState = fromState; }
    public String getToState() { return toState; }
    public void setToState(String toState) { this.toState = toState; }
    public String getResult() { return result; }
    public void setResult(String result) { this.result = result; }
    public String getDefectCode() { return defectCode; }
    public void setDefectCode(String defectCode) { this.defectCode = defectCode; }
    public Integer getCycleMs() { return cycleMs; }
    public void setCycleMs(Integer cycleMs) { this.cycleMs = cycleMs; }
    public String getOperatorId() { return operatorId; }
    public void setOperatorId(String operatorId) { this.operatorId = operatorId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
