package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_work_order")
public class MesWorkOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "wo_no", nullable = false, unique = true, length = 32)
    private String woNo;

    @Column(name = "product_code", nullable = false, length = 32)
    private String productCode;

    @Column(name = "product_name", nullable = false, length = 64)
    private String productName;

    @Column(name = "line_code", nullable = false, length = 32)
    private String lineCode;

    @Column(name = "route_code", nullable = false, length = 32)
    private String routeCode;

    @Column(name = "plan_qty", nullable = false)
    private Integer planQty;

    @Column(name = "completed_qty", nullable = false)
    private Integer completedQty = 0;

    @Column(name = "ng_qty", nullable = false)
    private Integer ngQty = 0;

    @Column(nullable = false, length = 16)
    private String status = "CREATED";

    @Column(name = "recipe_project_id")
    private Long recipeProjectId;

    @Column(name = "clear_flag", nullable = false, length = 4)
    private String clearFlag = "0";

    @Column(name = "sort_order")
    private Integer sortOrder;

    @Column(name = "first_date")
    private LocalDateTime firstDate;

    @Column(name = "finish_date")
    private LocalDateTime finishDate;

    @Version
    @Column(nullable = false)
    private Integer version = 0;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getWoNo() { return woNo; }
    public void setWoNo(String woNo) { this.woNo = woNo; }
    public String getProductCode() { return productCode; }
    public void setProductCode(String productCode) { this.productCode = productCode; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public String getLineCode() { return lineCode; }
    public void setLineCode(String lineCode) { this.lineCode = lineCode; }
    public String getRouteCode() { return routeCode; }
    public void setRouteCode(String routeCode) { this.routeCode = routeCode; }
    public Integer getPlanQty() { return planQty; }
    public void setPlanQty(Integer planQty) { this.planQty = planQty; }
    public Integer getCompletedQty() { return completedQty; }
    public void setCompletedQty(Integer completedQty) { this.completedQty = completedQty; }
    public Integer getNgQty() { return ngQty; }
    public void setNgQty(Integer ngQty) { this.ngQty = ngQty; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getRecipeProjectId() { return recipeProjectId; }
    public void setRecipeProjectId(Long recipeProjectId) { this.recipeProjectId = recipeProjectId; }
    public String getClearFlag() { return clearFlag; }
    public void setClearFlag(String clearFlag) { this.clearFlag = clearFlag; }
    public Integer getSortOrder() { return sortOrder; }
    public void setSortOrder(Integer sortOrder) { this.sortOrder = sortOrder; }
    public LocalDateTime getFirstDate() { return firstDate; }
    public void setFirstDate(LocalDateTime firstDate) { this.firstDate = firstDate; }
    public LocalDateTime getFinishDate() { return finishDate; }
    public void setFinishDate(LocalDateTime finishDate) { this.finishDate = finishDate; }
    public Integer getVersion() { return version; }
    public void setVersion(Integer version) { this.version = version; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
