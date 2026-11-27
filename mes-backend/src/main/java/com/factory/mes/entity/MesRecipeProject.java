package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_recipe_project")
public class MesRecipeProject {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "project_name", nullable = false, unique = true, length = 64)
    private String projectName;

    @Column(name = "recipe_specification_id", nullable = false)
    private Long recipeSpecificationId;

    @Column(name = "project_reference", nullable = false, length = 8)
    private String projectReference;

    @Column(name = "sleeve_length", nullable = false, precision = 8, scale = 2)
    private BigDecimal sleeveLength = BigDecimal.valueOf(120.00);

    @Column(name = "is_siam", nullable = false)
    private Boolean isSiam = false;

    @Column(name = "del_flag", nullable = false, length = 4)
    private String delFlag = "0";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }
    public Long getRecipeSpecificationId() { return recipeSpecificationId; }
    public void setRecipeSpecificationId(Long recipeSpecificationId) { this.recipeSpecificationId = recipeSpecificationId; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public BigDecimal getSleeveLength() { return sleeveLength; }
    public void setSleeveLength(BigDecimal sleeveLength) { this.sleeveLength = sleeveLength; }
    public Boolean getIsSiam() { return isSiam; }
    public void setIsSiam(Boolean isSiam) { this.isSiam = isSiam; }
    public String getDelFlag() { return delFlag; }
    public void setDelFlag(String delFlag) { this.delFlag = delFlag; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
