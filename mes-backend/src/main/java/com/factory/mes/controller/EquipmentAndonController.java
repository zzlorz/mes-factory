package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.MesAlarmCode;
import com.factory.mes.entity.MesDowntimeAndon;
import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesToolingAsset;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.EquipmentHealthAndonService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/equipment")
public class EquipmentAndonController {

    private final EquipmentHealthAndonService equipmentService;
    private final MesStationRepository stationRepo;
    private final AuditService auditService;

    public EquipmentAndonController(
            EquipmentHealthAndonService equipmentService,
            MesStationRepository stationRepo,
            AuditService auditService) {
        this.equipmentService = equipmentService;
        this.stationRepo = stationRepo;
        this.auditService = auditService;
    }

    @GetMapping("/toolings")
    @RequirePermission("view:equipment")
    public ApiResponse<List<MesToolingAsset>> listToolings() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesToolingAsset> filtered = equipmentService.listToolings().stream()
                .filter(t -> principal == null || principal.canAccessLine(t.getLineCode()))
                .toList();
        return ApiResponse.ok(filtered);
    }

    @PostMapping("/toolings/{toolCode}/use")
    @RequirePermission({"action:equipment:maintain", "action:scada:sim"})
    public ApiResponse<MesToolingAsset> incrementUsage(
            @PathVariable String toolCode,
            @RequestParam(defaultValue = "200") int cycles) {
        MesToolingAsset target = equipmentService.requireTooling(toolCode);
        AuthUserContext.assertLineAccess(target.getLineCode());
        String operatorId = AuthUserContext.currentOperatorId(null);
        MesToolingAsset saved = equipmentService.incrementUsage(toolCode, cycles, operatorId);
        auditService.record("工装与Andon", "累计工装运行次数", toolCode,
                "增加=" + cycles + ", 当前=" + saved.getNowTimes() + "/" + saved.getMaxTimes() + ", 状态=" + saved.getHealthStatus());
        return ApiResponse.ok(saved);
    }

    @PostMapping("/toolings/{toolCode}/replace")
    @RequirePermission("action:equipment:maintain")
    public ApiResponse<MesToolingAsset> replaceTooling(
            @PathVariable String toolCode,
            @RequestBody Map<String, Object> body) {
        MesToolingAsset target = equipmentService.requireTooling(toolCode);
        AuthUserContext.assertLineAccess(target.getLineCode());
        String newSn = body.get("snNo") != null ? String.valueOf(body.get("snNo")) : "";
        Integer newMax = body.get("maxTimes") instanceof Number n ? n.intValue() : null;
        String operatorId = AuthUserContext.currentOperatorId(null);
        MesToolingAsset saved = equipmentService.replaceTooling(toolCode, newSn, newMax, operatorId);
        auditService.record("工装与Andon", "工装换新与寿命清零", toolCode,
                "新序列号=" + saved.getSnNo() + ", 额定寿命=" + saved.getMaxTimes());
        return ApiResponse.ok("工装换新成功，寿命已清零并恢复 HEALTHY", saved);
    }

    @GetMapping("/alarm-codes")
    @RequirePermission({"view:equipment", "view:twin"})
    public ApiResponse<List<MesAlarmCode>> listAlarmCodes() {
        return ApiResponse.ok(equipmentService.listAlarmCodes());
    }

    @GetMapping("/andon")
    @RequirePermission({"view:equipment", "view:twin"})
    public ApiResponse<List<MesDowntimeAndon>> listAndon() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesDowntimeAndon> filtered = equipmentService.listAndonRecords().stream()
                .filter(a -> principal == null || principal.canAccessLine(a.getLineCode()))
                .toList();
        return ApiResponse.ok(filtered);
    }

    @PostMapping("/andon/trigger")
    @RequirePermission("action:andon:handle")
    public ApiResponse<MesDowntimeAndon> triggerAndon(@RequestBody Map<String, Object> body) {
        String stationCode = String.valueOf(body.getOrDefault("stationCode", ""));
        MesStation station = stationRepo.findByStationCode(stationCode).orElse(null);
        String lineCode = body.get("lineCode") != null && !String.valueOf(body.get("lineCode")).isBlank()
                ? String.valueOf(body.get("lineCode"))
                : (station != null ? station.getLineCode() : "");
        if (!lineCode.isBlank()) {
            AuthUserContext.assertLineAccess(lineCode);
        }
        String alarmCode = body.get("alarmCode") != null ? String.valueOf(body.get("alarmCode")) : "ALM-202";
        String downType = body.get("downType") != null ? String.valueOf(body.get("downType")) : "EQUIPMENT";
        String downReason = body.get("downReason") != null ? String.valueOf(body.get("downReason")) : null;
        String operatorId = AuthUserContext.currentOperatorId(null);

        MesDowntimeAndon saved = equipmentService.triggerAndon(lineCode, stationCode, alarmCode, downType, downReason, operatorId);
        auditService.record("工装与Andon", "触发停机Andon呼救", stationCode,
                "告警码=" + saved.getAlarmCode() + ", 类型=" + saved.getDownType() + ", 产线=" + saved.getLineCode());
        return ApiResponse.ok("已触发 Andon 异常呼救并联动工位状态", saved);
    }

    @PostMapping("/andon/{id}/ack")
    @RequirePermission("action:andon:handle")
    public ApiResponse<MesDowntimeAndon> ackAndon(@PathVariable Long id) {
        MesDowntimeAndon target = equipmentService.requireAndon(id);
        AuthUserContext.assertLineAccess(target.getLineCode());
        String operatorId = AuthUserContext.currentOperatorId(null);
        MesDowntimeAndon saved = equipmentService.ackAndon(id, operatorId);
        auditService.record("工装与Andon", "响应签收Andon", target.getStationCode(), "Andon#" + id + ", 响应人=" + operatorId);
        return ApiResponse.ok("已签收响应", saved);
    }

    @PostMapping("/andon/{id}/resolve")
    @RequirePermission("action:andon:handle")
    public ApiResponse<MesDowntimeAndon> resolveAndon(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body) {
        MesDowntimeAndon target = equipmentService.requireAndon(id);
        AuthUserContext.assertLineAccess(target.getLineCode());
        String note = body != null && body.get("solutionNote") != null ? String.valueOf(body.get("solutionNote")) : null;
        String operatorId = AuthUserContext.currentOperatorId(null);
        MesDowntimeAndon saved = equipmentService.resolveAndon(id, note, operatorId);
        auditService.record("工装与Andon", "修复关闭Andon", target.getStationCode(),
                "Andon#" + id + ", 停机时长=" + saved.getDurationSec() + "s, 对策=" + saved.getSolutionNote());
        return ApiResponse.ok("停机故障已闭环恢复运行", saved);
    }
}
