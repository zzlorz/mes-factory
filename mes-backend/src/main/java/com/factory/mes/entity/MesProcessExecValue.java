package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;

@Entity
@Table(name = "mes_process_exec_value")
public class MesProcessExecValue {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "header_id", nullable = false)
    private Long headerId;

    @Column(name = "parameter_name", nullable = false, length = 128)
    private String parameterName;

    @Column(name = "parameter_type", nullable = false, length = 16)
    private String parameterType;

    @Column(name = "parameter_unit", length = 24)
    private String parameterUnit;

    @Column(name = "parameter_value_text", length = 128)
    private String parameterValueText;

    @Column(name = "parameter_value_decimal", precision = 12, scale = 4)
    private BigDecimal parameterValueDecimal;

    @Column(name = "parameter_value_number")
    private Integer parameterValueNumber;

    @Column(name = "parameter_value_boolean")
    private Boolean parameterValueBoolean;

    @Column(name = "value_result", length = 8)
    private String valueResult = "1";

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getHeaderId() { return headerId; }
    public void setHeaderId(Long headerId) { this.headerId = headerId; }
    public String getParameterName() { return parameterName; }
    public void setParameterName(String parameterName) { this.parameterName = parameterName; }
    public String getParameterType() { return parameterType; }
    public void setParameterType(String parameterType) { this.parameterType = parameterType; }
    public String getParameterUnit() { return parameterUnit; }
    public void setParameterUnit(String parameterUnit) { this.parameterUnit = parameterUnit; }
    public String getParameterValueText() { return parameterValueText; }
    public void setParameterValueText(String parameterValueText) { this.parameterValueText = parameterValueText; }
    public BigDecimal getParameterValueDecimal() { return parameterValueDecimal; }
    public void setParameterValueDecimal(BigDecimal parameterValueDecimal) { this.parameterValueDecimal = parameterValueDecimal; }
    public Integer getParameterValueNumber() { return parameterValueNumber; }
    public void setParameterValueNumber(Integer parameterValueNumber) { this.parameterValueNumber = parameterValueNumber; }
    public Boolean getParameterValueBoolean() { return parameterValueBoolean; }
    public void setParameterValueBoolean(Boolean parameterValueBoolean) { this.parameterValueBoolean = parameterValueBoolean; }
    public String getValueResult() { return valueResult; }
    public void setValueResult(String valueResult) { this.valueResult = valueResult; }
}
