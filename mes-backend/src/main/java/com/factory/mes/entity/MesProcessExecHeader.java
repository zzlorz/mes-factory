package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_process_exec_header")
public class MesProcessExecHeader {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "trace_bucket", nullable = false, length = 16)
    private String traceBucket;

    @Column(name = "barcode_sleeve", nullable = false, length = 32)
    private String barcodeSleeve;

    @Column(name = "spec_number", length = 8)
    private String specNumber;

    @Column(name = "project_reference", length = 8)
    private String projectReference;

    @Column(name = "design_milestone", length = 8)
    private String designMilestone;

    @Column(name = "station_machine", nullable = false, length = 32)
    private String stationMachine;

    @Column(name = "process_step", nullable = false, length = 64)
    private String processStep;

    @Column(name = "process_step_num", nullable = false)
    private Integer processStepNum;

    @Column(nullable = false)
    private Integer result = 0;

    @Column(name = "result_detail", length = 128)
    private String resultDetail = "OK";

    @Column(name = "cycle_time_sec", precision = 10, scale = 2)
    private BigDecimal cycleTimeSec = BigDecimal.ZERO;

    @Column(name = "processing_time_sec", precision = 10, scale = 2)
    private BigDecimal processingTimeSec = BigDecimal.ZERO;

    @Column(name = "tray_id", length = 32)
    private String trayId;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getTraceBucket() { return traceBucket; }
    public void setTraceBucket(String traceBucket) { this.traceBucket = traceBucket; }
    public String getBarcodeSleeve() { return barcodeSleeve; }
    public void setBarcodeSleeve(String barcodeSleeve) { this.barcodeSleeve = barcodeSleeve; }
    public String getSpecNumber() { return specNumber; }
    public void setSpecNumber(String specNumber) { this.specNumber = specNumber; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public String getDesignMilestone() { return designMilestone; }
    public void setDesignMilestone(String designMilestone) { this.designMilestone = designMilestone; }
    public String getStationMachine() { return stationMachine; }
    public void setStationMachine(String stationMachine) { this.stationMachine = stationMachine; }
    public String getProcessStep() { return processStep; }
    public void setProcessStep(String processStep) { this.processStep = processStep; }
    public Integer getProcessStepNum() { return processStepNum; }
    public void setProcessStepNum(Integer processStepNum) { this.processStepNum = processStepNum; }
    public Integer getResult() { return result; }
    public void setResult(Integer result) { this.result = result; }
    public String getResultDetail() { return resultDetail; }
    public void setResultDetail(String resultDetail) { this.resultDetail = resultDetail; }
    public BigDecimal getCycleTimeSec() { return cycleTimeSec; }
    public void setCycleTimeSec(BigDecimal cycleTimeSec) { this.cycleTimeSec = cycleTimeSec; }
    public BigDecimal getProcessingTimeSec() { return processingTimeSec; }
    public void setProcessingTimeSec(BigDecimal processingTimeSec) { this.processingTimeSec = processingTimeSec; }
    public String getTrayId() { return trayId; }
    public void setTrayId(String trayId) { this.trayId = trayId; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
