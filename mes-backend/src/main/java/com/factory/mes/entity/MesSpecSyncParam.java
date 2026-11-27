package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "mes_spec_sync_param")
public class MesSpecSyncParam {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "specification_number", nullable = false, length = 8)
    private String specificationNumber;

    @Column(name = "project_reference", length = 8)
    private String projectReference;

    @Column(name = "process_number", nullable = false)
    private Integer processNumber;

    @Column(name = "parameter_name", nullable = false, length = 128)
    private String parameterName;

    @Column(name = "parameter_value_text", length = 128)
    private String parameterValueText;

    @Column(name = "parameter_value_decimal", precision = 12, scale = 4)
    private BigDecimal parameterValueDecimal;

    @Column(name = "parameter_value_number")
    private Integer parameterValueNumber;

    @Column(length = 24)
    private String unit;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getSpecificationNumber() { return specificationNumber; }
    public void setSpecificationNumber(String specificationNumber) { this.specificationNumber = specificationNumber; }
    public String getProjectReference() { return projectReference; }
    public void setProjectReference(String projectReference) { this.projectReference = projectReference; }
    public Integer getProcessNumber() { return processNumber; }
    public void setProcessNumber(Integer processNumber) { this.processNumber = processNumber; }
    public String getParameterName() { return parameterName; }
    public void setParameterName(String parameterName) { this.parameterName = parameterName; }
    public String getParameterValueText() { return parameterValueText; }
    public void setParameterValueText(String parameterValueText) { this.parameterValueText = parameterValueText; }
    public BigDecimal getParameterValueDecimal() { return parameterValueDecimal; }
    public void setParameterValueDecimal(BigDecimal parameterValueDecimal) { this.parameterValueDecimal = parameterValueDecimal; }
    public Integer getParameterValueNumber() { return parameterValueNumber; }
    public void setParameterValueNumber(Integer parameterValueNumber) { this.parameterValueNumber = parameterValueNumber; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
}
