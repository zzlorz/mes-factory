package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.common.MesBizException;
import com.factory.mes.dto.WorkOrderCreateRequest;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesWorkOrderRepository;
import com.factory.mes.security.AuthPrincipal;
import com.factory.mes.security.AuthUserContext;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.WorkOrderService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/work-orders")
public class WorkOrderController {

    private final WorkOrderService workOrderService;
    private final MesWorkOrderRepository workOrderRepo;
    private final AuditService auditService;

    public WorkOrderController(
            WorkOrderService workOrderService,
            MesWorkOrderRepository workOrderRepo,
            AuditService auditService) {
        this.workOrderService = workOrderService;
        this.workOrderRepo = workOrderRepo;
        this.auditService = auditService;
    }

    @GetMapping
    @RequirePermission({"view:workorder", "view:execution", "view:wip", "view:twin"})
    public ApiResponse<List<MesWorkOrder>> list() {
        AuthPrincipal principal = AuthUserContext.get();
        List<MesWorkOrder> list = workOrderService.listAll().stream()
                .filter(w -> principal == null || principal.canAccessLine(w.getLineCode()))
                .toList();
        return ApiResponse.ok(list);
    }

    @PostMapping
    @RequirePermission("action:workorder:manage")
    public ApiResponse<MesWorkOrder> create(@Valid @RequestBody WorkOrderCreateRequest req) {
        AuthUserContext.assertLineAccess(req.lineCode());
        MesWorkOrder created = workOrderService.create(req);
        auditService.record("工单排产", "创建工单", created.getWoNo(),
                "产线=" + created.getLineCode() + ", 计划量=" + created.getPlanQty() + ", clearFlag=" + created.getClearFlag());
        return ApiResponse.ok("工单创建成功", created);
    }

    @PostMapping("/{woNo}/status")
    @RequirePermission("action:workorder:manage")
    public ApiResponse<MesWorkOrder> updateStatus(@PathVariable String woNo, @RequestParam String status) {
        MesWorkOrder existing = workOrderRepo.findByWoNo(woNo)
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "工单不存在: " + woNo));
        AuthUserContext.assertLineAccess(existing.getLineCode());
        MesWorkOrder updated = workOrderService.updateStatus(woNo, status.toUpperCase());
        auditService.record("工单排产", "变更工单状态", woNo, "产线=" + existing.getLineCode() + ", 目标状态=" + updated.getStatus());
        return ApiResponse.ok("工单状态已更新", updated);
    }
}
