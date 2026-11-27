package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.MesLine;
import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesWipSn;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesLineRepository;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.repository.MesWipSnRepository;
import com.factory.mes.repository.MesWorkOrderRepository;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/twin")
public class TwinController {

    private final MesLineRepository lineRepository;
    private final MesStationRepository stationRepository;
    private final MesWorkOrderRepository workOrderRepository;
    private final MesWipSnRepository wipSnRepository;
    private final AuditService auditService;

    public TwinController(
            MesLineRepository lineRepository,
            MesStationRepository stationRepository,
            MesWorkOrderRepository workOrderRepository,
            MesWipSnRepository wipSnRepository,
            AuditService auditService) {
        this.lineRepository = lineRepository;
        this.stationRepository = stationRepository;
        this.workOrderRepository = workOrderRepository;
        this.wipSnRepository = wipSnRepository;
        this.auditService = auditService;
    }

    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesLine> lines = lineRepository.findAll().stream()
                .filter(l -> principal == null || principal.canAccessLine(l.getLineCode()))
                .toList();
        List<MesStation> stations = stationRepository.findAllByOrderByLineCodeAscPosXAsc().stream()
                .filter(s -> principal == null || principal.canAccessLine(s.getLineCode()))
                .toList();
        List<MesWorkOrder> workOrders = workOrderRepository.findAllByOrderByIdDesc().stream()
                .filter(w -> principal == null || principal.canAccessLine(w.getLineCode()))
                .toList();
        List<MesWipSn> wips = wipSnRepository.findTop50ByOrderByUpdatedAtDesc();

        long runningStations = stations.stream().filter(s -> "RUNNING".equals(s.getStatus())).count();
        long alarmStations = stations.stream().filter(s -> "ALARM".equals(s.getStatus())).count();
        int totalCompleted = workOrders.stream().mapToInt(MesWorkOrder::getCompletedQty).sum();
        int totalNg = workOrders.stream().mapToInt(MesWorkOrder::getNgQty).sum();
        double yieldRate = (totalCompleted + totalNg) == 0 ? 100.0
                : Math.round((totalCompleted * 10000.0) / (totalCompleted + totalNg)) / 100.0;
        double oee = stations.isEmpty() ? 0.0
                : Math.round(((double) runningStations / stations.size()) * 0.92 * (yieldRate / 100.0) * 1000.0) / 10.0;

        Map<String, Object> kpis = new LinkedHashMap<>();
        kpis.put("oeePercent", oee);
        kpis.put("yieldPercent", yieldRate);
        kpis.put("runningStations", runningStations);
        kpis.put("alarmStations", alarmStations);
        kpis.put("totalStations", stations.size());
        kpis.put("totalOutput", totalCompleted);
        kpis.put("totalNg", totalNg);
        kpis.put("activeWipCount", wips.stream().filter(w -> !"DONE".equals(w.getState())).count());

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("kpis", kpis);
        data.put("lines", lines);
        data.put("stations", stations);
        return ApiResponse.ok(data);
    }

    @PostMapping("/stations/{stationCode}/status")
    @RequirePermission("action:station:control")
    public ApiResponse<MesStation> updateStationStatus(
            @PathVariable String stationCode,
            @RequestParam String status) {
        List<String> allowed = List.of("RUNNING", "IDLE", "ALARM", "OFFLINE");
        String upper = status.toUpperCase();
        if (!allowed.contains(upper)) {
            throw new MesBizException("INVALID_STATUS", "不支持的工位状态: " + status);
        }
        MesStation station = stationRepository.findByStationCode(stationCode)
                .orElseThrow(() -> new MesBizException("STATION_NOT_FOUND", "工位不存在: " + stationCode));
        AuthUserContext.assertLineAccess(station.getLineCode());
        String prev = station.getStatus();
        station.setStatus(upper);
        station.setUpdatedAt(LocalDateTime.now());
        MesStation saved = stationRepository.save(station);
        auditService.record("车间数字孪生", "切换工位状态", stationCode, "产线=" + station.getLineCode() + ", " + prev + " -> " + upper);
        return ApiResponse.ok(saved);
    }
}
