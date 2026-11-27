package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.MesReworkTicket;
import com.factory.mes.entity.MesWipSn;
import com.factory.mes.repository.MesWipSnRepository;
import com.factory.mes.repository.MesWorkOrderRepository;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.QualityAnalyticsService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/quality")
public class QualityAnalyticsController {

    private final QualityAnalyticsService qualityService;
    private final MesWipSnRepository wipRepo;
    private final MesWorkOrderRepository woRepo;
    private final AuditService auditService;

    public QualityAnalyticsController(
            QualityAnalyticsService qualityService,
            MesWipSnRepository wipRepo,
            MesWorkOrderRepository woRepo,
            AuditService auditService) {
        this.qualityService = qualityService;
        this.wipRepo = wipRepo;
        this.woRepo = woRepo;
        this.auditService = auditService;
    }

    @GetMapping("/analytics")
    @RequirePermission("view:quality")
    public ApiResponse<Map<String, Object>> analytics() {
        AuthPrincipal principal = AuthUserContext.get();
        return ApiResponse.ok(qualityService.getDashboard(principal));
    }

    @GetMapping("/tickets")
    @RequirePermission({"view:quality", "view:wip"})
    public ApiResponse<List<MesReworkTicket>> tickets() {
        AuthPrincipal principal = AuthUserContext.get();
        return ApiResponse.ok(qualityService.listTickets(principal));
    }

    @PostMapping("/wip/{sn}/rework-disposition")
    @RequirePermission("action:wip:rework")
    public ApiResponse<MesWipSn> reworkDisposition(
            @PathVariable String sn,
            @RequestBody(required = false) Map<String, Object> body) {
        wipRepo.findBySn(sn).flatMap(w -> woRepo.findByWoNo(w.getWoNo()))
                .ifPresent(wo -> AuthUserContext.assertLineAccess(wo.getLineCode()));
        String targetStation = body != null && body.get("targetStation") != null
                ? String.valueOf(body.get("targetStation")) : null;
        String remark = body != null && body.get("remark") != null
                ? String.valueOf(body.get("remark")) : null;
        String operatorId = AuthUserContext.currentOperatorId(null);

        MesWipSn saved = qualityService.reworkDisposition(sn, targetStation, remark, operatorId);
        auditService.record("质量分析与处置", "单站返修放行闭环", sn,
                "返修目标工位=" + saved.getNextStation() + ", 累计返修=" + saved.getReworkCount() + ", 核准人=" + operatorId);
        return ApiResponse.ok("返修工单已放行至工位: " + saved.getNextStation(), saved);
    }

    @PostMapping("/wip/{sn}/scrap")
    @RequirePermission("action:wip:rework")
    public ApiResponse<MesWipSn> scrap(
            @PathVariable String sn,
            @RequestBody(required = false) Map<String, Object> body) {
        wipRepo.findBySn(sn).flatMap(w -> woRepo.findByWoNo(w.getWoNo()))
                .ifPresent(wo -> AuthUserContext.assertLineAccess(wo.getLineCode()));
        String reason = body != null && body.get("reason") != null
                ? String.valueOf(body.get("reason")) : "质量判定不可返修直接报废";
        String operatorId = AuthUserContext.currentOperatorId(null);

        MesWipSn saved = qualityService.scrapWip(sn, reason, operatorId);
        auditService.record("质量分析与处置", "确认产品报废(SCRAP)", sn,
                "报废原因=" + saved.getScrapReason() + ", 核准人=" + operatorId);
        return ApiResponse.ok("产品已确认为 SCRAP 报废并永久锁定过站", saved);
    }
}
