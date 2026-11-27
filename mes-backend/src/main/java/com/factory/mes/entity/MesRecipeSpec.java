package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_recipe_spec")
public class MesRecipeSpec {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "spec_name", nullable = false, unique = true, length = 64)
    private String specName;

    @Column(name = "recipe_production_id", nullable = false)
    private Long recipeProductionId;

    @Column(name = "specification_num", nullable = false, length = 8)
    private String specificationNum;

    @Column(name = "mandrel_diameter", nullable = false, precision = 8, scale = 2)
    private BigDecimal mandrelDiameter;

    @Column(name = "design_milestone", nullable = false, length = 8)
    private String designMilestone = "1";

    @Column(nullable = false, length = 24)
    private String mode = "AUTO";

    @Column(name = "del_flag", nullable = false, length = 4)
    private String delFlag = "0";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSpecName() { return specName; }
    public void setSpecName(String specName) { this.specName = specName; }
    public Long getRecipeProductionId() { return recipeProductionId; }
    public void setRecipeProductionId(Long recipeProductionId) { this.recipeProductionId = recipeProductionId; }
    public String getSpecificationNum() { return specificationNum; }
    public void setSpecificationNum(String specificationNum) { this.specificationNum = specificationNum; }
    public BigDecimal getMandrelDiameter() { return mandrelDiameter; }
    public void setMandrelDiameter(BigDecimal mandrelDiameter) { this.mandrelDiameter = mandrelDiameter; }
    public String getDesignMilestone() { return designMilestone; }
    public void setDesignMilestone(String designMilestone) { this.designMilestone = designMilestone; }
    public String getMode() { return mode; }
    public void setMode(String mode) { this.mode = mode; }
    public String getDelFlag() { return delFlag; }
    public void setDelFlag(String delFlag) { this.delFlag = delFlag; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
