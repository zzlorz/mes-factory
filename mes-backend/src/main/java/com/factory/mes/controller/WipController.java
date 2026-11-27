package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.dto.StationPassRequest;
import com.factory.mes.dto.StationPassResponse;
import com.factory.mes.entity.MesPassLog;
import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesWipSn;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.repository.MesWipSnRepository;
import com.factory.mes.repository.MesWorkOrderRepository;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.WipStateMachineService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/wip")
public class WipController {

    private final WipStateMachineService wipService;
    private final MesStationRepository stationRepo;
    private final MesWorkOrderRepository woRepo;
    private final MesWipSnRepository wipSnRepo;
    private final AuditService auditService;

    public WipController(
            WipStateMachineService wipService,
            MesStationRepository stationRepo,
            MesWorkOrderRepository woRepo,
            MesWipSnRepository wipSnRepo,
            AuditService auditService) {
        this.wipService = wipService;
        this.stationRepo = stationRepo;
        this.woRepo = woRepo;
        this.wipSnRepo = wipSnRepo;
        this.auditService = auditService;
    }

    @GetMapping
    @RequirePermission({"view:wip", "view:execution"})
    public ApiResponse<List<MesWipSn>> listRecent() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesWipSn> all = wipService.listRecentWip();
        if (principal == null || principal.canAccessLine("ALL") && "ALL".equalsIgnoreCase(principal.lineScope())) {
            return ApiResponse.ok(all);
        }
        Map<String, String> woLineMap = new HashMap<>();
        woRepo.findAll().forEach(w -> woLineMap.put(w.getWoNo(), w.getLineCode()));
        List<MesWipSn> filtered = all.stream()
                .filter(w -> principal.canAccessLine(woLineMap.get(w.getWoNo())))
                .toList();
        return ApiResponse.ok(filtered);
    }

    @PostMapping("/pass")
    @RequirePermission("action:wip:pass")
    public ApiResponse<StationPassResponse> passStation(@Valid @RequestBody StationPassRequest req) {
        MesStation station = stationRepo.findByStationCode(req.stationCode()).orElse(null);
        if (station != null) {
            AuthUserContext.assertLineAccess(station.getLineCode());
        }
        String resolvedOperator = AuthUserContext.currentOperatorId(req.operatorId());
        StationPassRequest effectiveReq = new StationPassRequest(
                req.requestId(), req.sn(), req.stationCode(), req.result(),
                req.defectCode(), req.cycleMs(), resolvedOperator
        );
        StationPassResponse resp = wipService.passStation(effectiveReq);
        if (!resp.idempotentHit()) {
            auditService.record("过站状态机", "扫码过站(" + resp.result() + ")", resp.sn(),
                    "工位=" + resp.stationCode() + ", 状态=" + resp.fromState() + " -> " + resp.toState());
        }
        return ApiResponse.ok(resp.message(), resp);
    }

    @PostMapping("/{sn}/rework-release")
    @RequirePermission("action:wip:rework")
    public ApiResponse<MesWipSn> reworkRelease(
            @PathVariable String sn,
            @RequestParam(required = false) String operatorId) {
        wipSnRepo.findBySn(sn).flatMap(w -> woRepo.findByWoNo(w.getWoNo()))
                .ifPresent(wo -> AuthUserContext.assertLineAccess(wo.getLineCode()));
        String resolvedOperator = AuthUserContext.currentOperatorId(operatorId);
        MesWipSn released = wipService.reworkRelease(sn, resolvedOperator);
        auditService.record("过站状态机", "NG_HOLD 不良品返修放行", sn,
                "高危质量放行授权人=" + resolvedOperator + ", 目标工位=" + released.getNextStation());
        return ApiResponse.ok("返修放行成功", released);
    }

    @PostMapping("/generate")
    @RequirePermission({"action:wip:pass", "action:workorder:manage"})
    public ApiResponse<List<MesWipSn>> generateSn(
            @RequestParam String woNo,
            @RequestParam(defaultValue = "5") int count) {
        woRepo.findByWoNo(woNo).ifPresent(wo -> AuthUserContext.assertLineAccess(wo.getLineCode()));
        List<MesWipSn> created = wipService.batchGenerateSn(woNo, count);
        auditService.record("过站状态机", "批量生成 WIP SN", woNo, "生成数量=" + created.size());
        return ApiResponse.ok("批量赋码成功", created);
    }

    @GetMapping("/{sn}/trace")
    @RequirePermission({"view:wip", "view:execution"})
    public ApiResponse<List<MesPassLog>> trace(@PathVariable String sn) {
        return ApiResponse.ok(wipService.getSnTrace(sn));
    }

    @GetMapping("/logs")
    @RequirePermission({"view:wip", "view:execution"})
    public ApiResponse<List<MesPassLog>> recentLogs() {
        return ApiResponse.ok(wipService.listRecentLogs());
    }
}
