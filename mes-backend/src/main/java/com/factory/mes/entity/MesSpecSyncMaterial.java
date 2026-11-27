package com.factory.mes.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "mes_spec_sync_material")
public class MesSpecSyncMaterial {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "specification_number", nullable = false, length = 8)
    private String specificationNumber;

    @Column(name = "project_reference", length = 8)
    private String projectReference;

    @Column(name = "process_number", nullable = false)
    private Integer processNumber;

    @Column(name = "supplier_material_number", length = 64)
    private String supplierMaterialNumber;

    @Column(name = "internal_material_number", length = 64)
    private String internalMaterialNumber;

    @Column(name = "shelf_life_in_days", nullable = false)
    private Integer shelfLifeInDays = 30;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSpecificationNumber() { return specificationNumber; }
    public void setSpecificationNumber(String specificationNumber) { this.specificationNumber = specificationNumber; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public Integer getProcessNumber() { return processNumber; }
    public void setProcessNumber(Integer processNumber) { this.processNumber = processNumber; }
    public String getSupplierMaterialNumber() { return supplierMaterialNumber; }
    public void setSupplierMaterialNumber(String supplierMaterialNumber) { this.supplierMaterialNumber = supplierMaterialNumber; }
    public String getInternalMaterialNumber() { return internalMaterialNumber; }
    public void setInternalMaterialNumber(String internalMaterialNumber) { this.internalMaterialNumber = internalMaterialNumber; }
    public Integer getShelfLifeInDays() { return shelfLifeInDays; }
    public void setShelfLifeInDays(Integer shelfLifeInDays) { this.shelfLifeInDays = shelfLifeInDays; }
}
