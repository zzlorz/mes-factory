package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_work_order_his")
public class MesWorkOrderHis {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "worksheet_id", nullable = false)
    private Long worksheetId;

    @Column(name = "wo_no", nullable = false, length = 32)
    private String woNo;

    @Column(name = "plan_qty", nullable = false)
    private Integer planQty;

    @Column(name = "completed_qty", nullable = false)
    private Integer completedQty;

    @Column(name = "ng_qty", nullable = false)
    private Integer ngQty;

    @Column(name = "clear_flag", nullable = false, length = 4)
    private String clearFlag;

    @Column(name = "archived_at", insertable = false, updatable = false)
    private LocalDateTime archivedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getWorksheetId() { return worksheetId; }
    public void setWorksheetId(Long worksheetId) { this.worksheetId = worksheetId; }
    public String getWoNo() { return woNo; }
    public void setWoNo(String woNo) { this.woNo = woNo; }
    public Integer getPlanQty() { return planQty; }
    public void setPlanQty(Integer planQty) { this.planQty = planQty; }
    public Integer getCompletedQty() { return completedQty; }
    public void setCompletedQty(Integer completedQty) { this.completedQty = completedQty; }
    public Integer getNgQty() { return ngQty; }
    public void setNgQty(Integer ngQty) { this.ngQty = ngQty; }
    public String getClearFlag() { return clearFlag; }
    public void setClearFlag(String clearFlag) { this.clearFlag = clearFlag; }
    public LocalDateTime getArchivedAt() { return archivedAt; }
    public void setArchivedAt(LocalDateTime archivedAt) { this.archivedAt = archivedAt; }
}
