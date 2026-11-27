package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.MesTelemetrySample;
import com.factory.mes.repository.MesTelemetrySampleRepository;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.EdgeTelemetryService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/telemetry")
public class TelemetryController {

    private final EdgeTelemetryService telemetryService;
    private final MesTelemetrySampleRepository sampleRepository;
    private final AuditService auditService;

    public TelemetryController(
            EdgeTelemetryService telemetryService,
            MesTelemetrySampleRepository sampleRepository,
            AuditService auditService) {
        this.telemetryService = telemetryService;
        this.sampleRepository = sampleRepository;
        this.auditService = auditService;
    }

    @GetMapping("/gateway/status")
    @RequirePermission("view:telemetry")
    public ApiResponse<Map<String, Object>> gatewayStatus() {
        return ApiResponse.ok(telemetryService.getGatewayStatus());
    }

    @PostMapping("/gateway/offline")
    @RequirePermission("action:gateway:control")
    public ApiResponse<Map<String, Object>> toggleOffline(@RequestParam boolean offline) {
        Map<String, Object> res = telemetryService.setGatewayOffline(offline);
        auditService.record(
                "边缘网关遥测",
                offline ? "模拟网关断网离线" : "恢复在线并原子续传",
                "L2-GATEWAY",
                offline ? "进入本地 Store & Forward 环形缓冲模式" : "恢复入库，续传点数=" + res.get("flushedCount")
        );
        return ApiResponse.ok(
                offline ? "边缘网关已切换为断网模式，进入 Store-and-Forward 本地缓冲" : "边缘网关已恢复在线，断网缓存已续传落库",
                res
        );
    }

    @GetMapping("/waveform")
    @RequirePermission("view:telemetry")
    public ApiResponse<Map<String, Object>> waveform(
            @RequestParam(defaultValue = "ST-SMT-02") String stationCode,
            @RequestParam(defaultValue = "800") int rawPoints,
            @RequestParam(defaultValue = "80") int bucketPoints) {
        return ApiResponse.ok(telemetryService.getWaveformComparison(stationCode, rawPoints, bucketPoints));
    }

    @GetMapping("/samples")
    @RequirePermission("view:telemetry")
    public ApiResponse<List<MesTelemetrySample>> recentSamples(
            @RequestParam(defaultValue = "ST-SMT-02") String stationCode) {
        return ApiResponse.ok(sampleRepository.findTop100ByStationCodeOrderByIdDesc(stationCode));
    }
}
