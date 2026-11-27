package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.dto.RouteSaveRequest;
import com.factory.mes.entity.MesProcessRoute;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.ProcessRouteService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/routes")
public class RouteController {

    private final ProcessRouteService routeService;
    private final AuditService auditService;

    public RouteController(ProcessRouteService routeService, AuditService auditService) {
        this.routeService = routeService;
        this.auditService = auditService;
    }

    @GetMapping
    @RequirePermission({"view:route", "view:workorder"})
    public ApiResponse<List<MesProcessRoute>> list() {
        return ApiResponse.ok(routeService.listAll());
    }

    @GetMapping("/{routeCode}")
    @RequirePermission({"view:route", "view:workorder"})
    public ApiResponse<MesProcessRoute> get(@PathVariable String routeCode) {
        return ApiResponse.ok(routeService.getByCode(routeCode));
    }

    @PostMapping
    @RequirePermission("action:route:edit")
    public ApiResponse<MesProcessRoute> save(@Valid @RequestBody RouteSaveRequest req) {
        MesProcessRoute saved = routeService.saveOrUpdate(req);
        auditService.record("工艺路线编排", "编译DAG并保存路线", req.routeCode(),
                "名称=" + req.routeName() + ", 工序序列=" + req.stationSequence());
        return ApiResponse.ok("工艺路线拓扑保存成功", saved);
    }
}
