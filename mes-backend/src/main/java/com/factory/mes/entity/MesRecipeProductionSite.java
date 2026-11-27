package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_recipe_production_site")
public class MesRecipeProductionSite {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipe_production_id", nullable = false)
    private Long recipeProductionId;

    @Column(name = "site_id", nullable = false)
    private Long siteId;

    @Column(name = "site_num", nullable = false, length = 32)
    private String siteNum;

    @Column(name = "site_name", nullable = false, length = 64)
    private String siteName;

    @Column(name = "process_num", nullable = false)
    private Integer processNum;

    @Column(name = "next_process_num")
    private Integer nextProcessNum;

    @Column(name = "inspection_interval", nullable = false)
    private Integer inspectionInterval = 0;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getRecipeProductionId() { return recipeProductionId; }
    public void setRecipeProductionId(Long recipeProductionId) { this.recipeProductionId = recipeProductionId; }
    public Long getSiteId() { return siteId; }
    public void setSiteId(Long siteId) { this.siteId = siteId; }
    public String getSiteNum() { return siteNum; }
    public void setSiteNum(String siteNum) { this.siteNum = siteNum; }
    public String getSiteName() { return siteName; }
    public void setSiteName(String siteName) { this.siteName = siteName; }
    public Integer getProcessNum() { return processNum; }
    public void setProcessNum(Integer processNum) { this.processNum = processNum; }
    public Integer getNextProcessNum() { return nextProcessNum; }
    public void setNextProcessNum(Integer nextProcessNum) { this.nextProcessNum = nextProcessNum; }
    public Integer getInspectionInterval() { return inspectionInterval; }
    public void setInspectionInterval(Integer inspectionInterval) { this.inspectionInterval = inspectionInterval; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
