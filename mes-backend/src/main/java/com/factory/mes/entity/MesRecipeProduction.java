package com.factory.mes.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_recipe_production")
public class MesRecipeProduction {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "recipe_name", nullable = false, unique = true, length = 64)
    private String recipeName;

    @Column(name = "sleeve_type", nullable = false, length = 32)
    private String sleeveType;

    @Column(name = "process_check", nullable = false, length = 4)
    private String processCheck = "0";

    @Column(name = "check_message", length = 512)
    private String checkMessage;

    @Column(name = "del_flag", nullable = false, length = 4)
    private String delFlag = "0";

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getRecipeName() { return recipeName; }
    public void setRecipeName(String recipeName) { this.recipeName = recipeName; }
    public String getSleeveType() { return sleeveType; }
    public void setSleeveType(String sleeveType) { this.sleeveType = sleeveType; }
    public String getProcessCheck() { return processCheck; }
    public void setProcessCheck(String processCheck) { this.processCheck = processCheck; }
    public String getCheckMessage() { return checkMessage; }
    public void setCheckMessage(String checkMessage) { this.checkMessage = checkMessage; }
    public String getDelFlag() { return delFlag; }
    public void setDelFlag(String delFlag) { this.delFlag = delFlag; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
