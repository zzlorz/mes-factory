package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_downtime_andon")
public class MesDowntimeAndon {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "line_code", nullable = false, length = 32)
    private String lineCode;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "alarm_code", nullable = false, length = 32)
    private String alarmCode;

    @Column(name = "alarm_name", nullable = false, length = 64)
    private String alarmName;

    @Column(name = "down_type", nullable = false, length = 24)
    private String downType = "EQUIPMENT";

    @Column(name = "down_reason", length = 255)
    private String downReason;

    @Column(name = "start_time", nullable = false)
    private LocalDateTime startTime;

    @Column(name = "end_time")
    private LocalDateTime endTime;

    @Column(name = "duration_sec", nullable = false)
    private Integer durationSec = 0;

    @Column(name = "andon_status", nullable = false, length = 16)
    private String andonStatus = "OPEN";

    @Column(name = "solution_note", length = 255)
    private String solutionNote;

    @Column(name = "reported_by", nullable = false, length = 32)
    private String reportedBy;

    @Column(name = "resolved_by", length = 32)
    private String resolvedBy;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getAlarmCode() { return alarmCode; }
    public void setAlarmCode(String alarmCode) { this.alarmCode = alarmCode; }
    public String getAlarmName() { return alarmName; }
    public void setAlarmName(String alarmName) { this.alarmName = alarmName; }
    public String getDownType() { return downType; }
    public void setDownType(String downType) { this.downType = downType; }
    public String getDownReason() { return downReason; }
    public void setDownReason(String downReason) { this.downReason = downReason; }
    public LocalDateTime getStartTime() { return startTime; }
    public void setStartTime(LocalDateTime startTime) { this.startTime = startTime; }
    public LocalDateTime getEndTime() { return endTime; }
    public void setEndTime(LocalDateTime endTime) { this.endTime = endTime; }
    public Integer getDurationSec() { return durationSec; }
    public void setDurationSec(Integer durationSec) { this.durationSec = durationSec; }
    public String getAndonStatus() { return andonStatus; }
    public void setAndonStatus(String andonStatus) { this.andonStatus = andonStatus; }
    public String getSolutionNote() { return solutionNote; }
    public void setSolutionNote(String solutionNote) { this.solutionNote = solutionNote; }
    public String getReportedBy() { return reportedBy; }
    public void setReportedBy(String reportedBy) { this.reportedBy = reportedBy; }
    public String getResolvedBy() { return resolvedBy; }
    public void setResolvedBy(String resolvedBy) { this.resolvedBy = resolvedBy; }
}
