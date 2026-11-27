package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_wip_sn")
public class MesWipSn {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 64)
    private String sn;

    @Column(name = "wo_no", nullable = false, length = 32)
    private String woNo;

    @Column(name = "route_code", nullable = false, length = 32)
    private String routeCode;

    @Column(name = "current_station", length = 32)
    private String currentStation;

    @Column(name = "next_station", length = 32)
    private String nextStation;

    @Column(nullable = false, length = 16)
    private String state = "INIT";

    @Column(name = "last_result", length = 16)
    private String lastResult = "PASS";

    @Column(name = "tray_id", length = 32)
    private String trayId;

    @Column(name = "finish_flag", nullable = false, length = 4)
    private String finishFlag = "0";

    @Column(name = "ok_flag", nullable = false, length = 4)
    private String okFlag = "0";

    @Column(name = "scrap_flag", nullable = false, length = 4)
    private String scrapFlag = "0";

    @Column(name = "scrap_reason", length = 128)
    private String scrapReason;

    @Column(name = "rework_count", nullable = false)
    private Integer reworkCount = 0;

    @Version
    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSn() { return sn; }
    public void setSn(String sn) { this.sn = sn; }
    public String getWoNo() { return woNo; }
    public void setWoNo(String woNo) { this.woNo = woNo; }
    public String getRouteCode() { return routeCode; }
    public void setRouteCode(String routeCode) { this.routeCode = routeCode; }
    public String getCurrentStation() { return currentStation; }
    public void setCurrentStation(String currentStation) { this.currentStation = currentStation; }
    public String getNextStation() { return nextStation; }
    public void setNextStation(String nextStation) { this.nextStation = nextStation; }
    public String getState() { return state; }
    public void setState(String state) { this.state = state; }
    public String getLastResult() { return lastResult; }
    public void setLastResult(String lastResult) { this.lastResult = lastResult; }
    public String getTrayId() { return trayId; }
    public void setTrayId(String trayId) { this.trayId = trayId; }
    public String getFinishFlag() { return finishFlag; }
    public void setFinishFlag(String finishFlag) { this.finishFlag = finishFlag; }
    public String getOkFlag() { return okFlag; }
    public void setOkFlag(String okFlag) { this.okFlag = okFlag; }
    public String getScrapFlag() { return scrapFlag; }
    public void setScrapFlag(String scrapFlag) { this.scrapFlag = scrapFlag; }
    public String getScrapReason() { return scrapReason; }
    public void setScrapReason(String scrapReason) { this.scrapReason = scrapReason; }
    public Integer getReworkCount() { return reworkCount; }
    public void setReworkCount(Integer reworkCount) { this.reworkCount = reworkCount; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
