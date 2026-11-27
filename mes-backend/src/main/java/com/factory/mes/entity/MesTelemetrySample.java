package com.factory.mes.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "mes_telemetry_sample")
public class MesTelemetrySample {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "station_code", nullable = false, length = 32)
    private String stationCode;

    @Column(name = "metric_name", nullable = false, length = 32)
    private String metricName;

    @Column(name = "metric_value", nullable = false, precision = 10, scale = 3)
    private BigDecimal metricValue;

    @Column(nullable = false, length = 16)
    private String unit;

    @Column(nullable = false, length = 16)
    private String quality = "GOOD";

    @Column(name = "source_mode", nullable = false, length = 16)
    private String sourceMode = "REALTIME";

    @Column(name = "sampled_at", nullable = false)
    private LocalDateTime sampledAt = LocalDateTime.now();

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getStationCode() { return stationCode; }
    public void setStationCode(String stationCode) { this.stationCode = stationCode; }
    public String getMetricName() { return metricName; }
    public void setMetricName(String metricName) { this.metricName = metricName; }
    public BigDecimal getMetricValue() { return metricValue; }
    public void setMetricValue(BigDecimal metricValue) { this.metricValue = metricValue; }
    public String getUnit() { return unit; }
    public void setUnit(String unit) { this.unit = unit; }
    public String getQuality() { return quality; }
    public void setQuality(String quality) { this.quality = quality; }
    public String getSourceMode() { return sourceMode; }
    public void setSourceMode(String sourceMode) { this.sourceMode = sourceMode; }
    public LocalDateTime getSampledAt() { return sampledAt; }
    public void setSampledAt(LocalDateTime sampledAt) { this.sampledAt = sampledAt; }
}
