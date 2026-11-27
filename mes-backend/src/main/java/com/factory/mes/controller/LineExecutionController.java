package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.MesLine;
import com.factory.mes.entity.MesProcessExecHeader;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesWorkOrderRepository;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.LineExecutionService;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/scada-sim")
public class LineExecutionController {

    private final LineExecutionService service;
    private final MesWorkOrderRepository workOrderRepo;
    private final AuditService auditService;

    public LineExecutionController(
            LineExecutionService service,
            MesWorkOrderRepository workOrderRepo,
            AuditService auditService) {
        this.service = service;
        this.workOrderRepo = workOrderRepo;
        this.auditService = auditService;
    }

    @PostMapping("/work-orders/{woNo}/downrecipe")
    @RequirePermission("action:workorder:manage")
    public ApiResponse<Map<String, Object>> downrecipe(@PathVariable String woNo) {
        workOrderRepo.findByWoNo(woNo).ifPresent(wo -> AuthUserContext.assertLineAccess(wo.getLineCode()));
        Map<String, Object> res = service.downrecipeAndActivate(woNo);
        auditService.record("工单排产", "下发全线配方至SCADA", woNo, "数据来源=" + res.get("specSource"));
        return ApiResponse.ok("全线配方已下发至 SCADA 并激活工单", res);
    }

    public record ScheduleUpdateReq(Integer sortOrder, String clearFlag, Long recipeProjectId) {}

    @PutMapping("/work-orders/{woNo}/schedule")
    @RequirePermission("action:workorder:manage")
    public ApiResponse<MesWorkOrder> updateSchedule(
            @PathVariable String woNo,
            @RequestBody ScheduleUpdateReq req) {
        workOrderRepo.findByWoNo(woNo).ifPresent(wo -> AuthUserContext.assertLineAccess(wo.getLineCode()));
        MesWorkOrder saved = service.updateScheduleConfig(woNo, req.sortOrder(), req.clearFlag(), req.recipeProjectId());
        auditService.record("工单排产", "更新排产与清线标志", woNo,
                "sortOrder=" + req.sortOrder() + ", clearFlag=" + saved.getClearFlag());
        return ApiResponse.ok("排产与清线标志已更新", saved);
    }

    @PostMapping("/lines/{lineCode}/confirm-clear")
    @RequirePermission("action:line:clear")
    public ApiResponse<MesLine> confirmClear(@PathVariable String lineCode) {
        AuthUserContext.assertLineAccess(lineCode);
        MesLine line = service.confirmClearLine(lineCode);
        auditService.record("上位机进出站", "产线清线防混料确认", lineCode, "已确认清线并解除切单锁定");
        return ApiResponse.ok("产线清线已确认，允许后续工单切单", line);
    }

    public record SiteInReq(String lineCode, String siteNum, String trayId, String proKey) {}

    @PostMapping("/site-in")
    @RequirePermission("action:scada:sim")
    public ApiResponse<Map<String, Object>> siteIn(@RequestBody SiteInReq req) {
        AuthUserContext.assertLineAccess(req.lineCode());
        Map<String, Object> res = service.siteIn(req.lineCode(), req.siteNum(), req.trayId(), req.proKey());
        auditService.record("上位机进出站", "首站进站打码", String.valueOf(res.get("barcode")),
                "产线=" + req.lineCode() + ", 站点=" + req.siteNum() + ", 托盘=" + req.trayId());
        return ApiResponse.ok(String.valueOf(res.get("remark")), res);
    }

    public record SiteOutReq(
            String lineCode,
            String siteNum,
            String barcode,
            int result,
            String resultDetail,
            String trayId,
            Integer lastProcess,
            String lastStation,
            BigDecimal cycleTimeSec,
            BigDecimal processingTimeSec,
            List<Map<String, Object>> stationDatas) {}

    @PostMapping("/site-out")
    @RequirePermission("action:scada:sim")
    public ApiResponse<Map<String, Object>> siteOut(@RequestBody SiteOutReq req) {
        AuthUserContext.assertLineAccess(req.lineCode());
        Map<String, Object> res = service.siteOut(req.lineCode(), req.siteNum(), req.barcode(), req.result(),
                req.resultDetail(), req.trayId(), req.lastProcess(), req.lastStation(),
                req.cycleTimeSec(), req.processingTimeSec(), req.stationDatas());
        auditService.record("上位机进出站", "出站过程数据采集", req.barcode(),
                "站点=" + req.siteNum() + ", 分库=" + res.get("traceBucket") + ", result=" + req.result());
        return ApiResponse.ok("出站过程数据已按工序路由保存", res);
    }

    public record HeaterReq(String lineCode, String siteNum, String barcode) {}

    @PostMapping("/site-in-heater")
    @RequirePermission("action:scada:sim")
    public ApiResponse<Map<String, Object>> siteInHeater(@RequestBody HeaterReq req) {
        AuthUserContext.assertLineAccess(req.lineCode());
        Map<String, Object> res = service.siteInHeater(req.lineCode(), req.siteNum(), req.barcode());
        auditService.record("上位机进出站", "烘烤保温(FloorTime)校验", req.barcode(),
                "站点=" + req.siteNum() + ", 结果=" + res.get("message"));
        return ApiResponse.ok(res);
    }

    @GetMapping("/trace/{barcode}")
    @RequirePermission({"view:execution", "view:twin", "view:iam"})
    public ApiResponse<Map<String, Object>> trace(@PathVariable String barcode) {
        return ApiResponse.ok(service.traceByBarcode(barcode));
    }

    @GetMapping("/executions")
    @RequirePermission({"view:execution", "view:twin", "view:iam"})
    public ApiResponse<List<MesProcessExecHeader>> recentExecutions() {
        return ApiResponse.ok(service.listRecentExecutions());
    }
}
