package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.MesFeedingHopper;
import com.factory.mes.entity.MesFeedingLog;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.FeedingPokaYokeService;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/feeding")
public class FeedingController {

    private final FeedingPokaYokeService feedingService;
    private final AuditService auditService;

    public FeedingController(FeedingPokaYokeService feedingService, AuditService auditService) {
        this.feedingService = feedingService;
        this.auditService = auditService;
    }

    @GetMapping("/hoppers")
    @RequirePermission({"view:feeding", "view:execution", "view:twin"})
    public ApiResponse<List<MesFeedingHopper>> listHoppers() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesFeedingHopper> filtered = feedingService.listHoppers().stream()
                .filter(h -> principal == null || principal.canAccessLine(h.getLineCode()))
                .toList();
        return ApiResponse.ok(filtered);
    }

    @GetMapping("/logs")
    @RequirePermission({"view:feeding", "view:execution"})
    public ApiResponse<List<MesFeedingLog>> listLogs() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesFeedingLog> filtered = feedingService.listRecentLogs().stream()
                .filter(l -> principal == null || principal.canAccessLine(l.getLineCode()))
                .toList();
        return ApiResponse.ok(filtered);
    }

    @PostMapping("/verify-load")
    @RequirePermission("action:feeding:load")
    public ApiResponse<Map<String, Object>> verifyAndLoad(@RequestBody Map<String, Object> body) {
        String hopperCode = String.valueOf(body.getOrDefault("hopperCode", ""));
        MesFeedingHopper target = feedingService.requireHopper(hopperCode);
        AuthUserContext.assertLineAccess(target.getLineCode());

        String materialCode = body.get("materialCode") != null ? String.valueOf(body.get("materialCode")) : "";
        String batchNo = body.get("batchNo") != null ? String.valueOf(body.get("batchNo")) : null;
        String supplierCode = body.get("supplierCode") != null ? String.valueOf(body.get("supplierCode")) : null;
        String specNum = body.get("specNum") != null ? String.valueOf(body.get("specNum")) : null;
        LocalDate prodDate = null;
        if (body.get("productionDate") != null && !String.valueOf(body.get("productionDate")).isBlank()) {
            prodDate = LocalDate.parse(String.valueOf(body.get("productionDate")).trim());
        }
        int addQty = body.get("addQty") instanceof Number n ? n.intValue() : 200;
        String operatorId = AuthUserContext.currentOperatorId(null);

        Map<String, Object> res = feedingService.verifyAndLoad(
                hopperCode, materialCode, batchNo, supplierCode, specNum, prodDate, addQty, operatorId
        );
        String verifyResult = String.valueOf(res.get("verifyResult"));
        auditService.record("上料防错", "扫码校验补料(" + verifyResult + ")", hopperCode,
                "料号=" + materialCode + ", " + res.get("message"));
        return ApiResponse.ok(String.valueOf(res.get("message")), res);
    }

    @PostMapping("/hoppers/{hopperCode}/consume")
    @RequirePermission("action:feeding:load")
    public ApiResponse<MesFeedingHopper> consume(
            @PathVariable String hopperCode,
            @RequestParam(defaultValue = "5") int cycles) {
        MesFeedingHopper target = feedingService.requireHopper(hopperCode);
        AuthUserContext.assertLineAccess(target.getLineCode());
        String operatorId = AuthUserContext.currentOperatorId(null);
        MesFeedingHopper updated = feedingService.consume(hopperCode, cycles, operatorId);
        auditService.record("上料防错", "料仓消耗扣减", hopperCode,
                "节拍=" + cycles + ", 剩余=" + updated.getNowQty() + ", 状态=" + updated.getStatus());
        return ApiResponse.ok(updated);
    }

    @PostMapping("/hoppers/{hopperCode}/clear")
    @RequirePermission("action:feeding:load")
    public ApiResponse<MesFeedingHopper> clearHopper(@PathVariable String hopperCode) {
        MesFeedingHopper target = feedingService.requireHopper(hopperCode);
        AuthUserContext.assertLineAccess(target.getLineCode());
        String operatorId = AuthUserContext.currentOperatorId(null);
        MesFeedingHopper updated = feedingService.clearHopper(hopperCode, operatorId);
        auditService.record("上料防错", "料仓清料排空", hopperCode, "产线=" + updated.getLineCode());
        return ApiResponse.ok("清料排空完成", updated);
    }
}
