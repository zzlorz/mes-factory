package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.dto.WorkOrderCreateRequest;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesLineRepository;
import com.factory.mes.repository.MesProcessRouteRepository;
import com.factory.mes.repository.MesWorkOrderRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class WorkOrderService {

    private final MesWorkOrderRepository workOrderRepository;
    private final MesLineRepository lineRepository;
    private final MesProcessRouteRepository routeRepository;

    public WorkOrderService(
            MesWorkOrderRepository workOrderRepository,
            MesLineRepository lineRepository,
            MesProcessRouteRepository routeRepository) {
        this.workOrderRepository = workOrderRepository;
        this.lineRepository = lineRepository;
        this.routeRepository = routeRepository;
    }

    public List<MesWorkOrder> listAll() {
        return workOrderRepository.findAllByOrderByIdDesc();
    }

    @Transactional(rollbackFor = Exception.class)
    public MesWorkOrder create(WorkOrderCreateRequest req) {
        if (workOrderRepository.findByWoNo(req.woNo()).isPresent()) {
            throw new MesBizException("WO_EXISTS", "工单号已存在: " + req.woNo());
        }
        lineRepository.findByLineCode(req.lineCode())
                .orElseThrow(() -> new MesBizException("LINE_NOT_FOUND", "产线不存在: " + req.lineCode()));
        routeRepository.findByRouteCode(req.routeCode())
                .orElseThrow(() -> new MesBizException("ROUTE_NOT_FOUND", "工艺路线不存在: " + req.routeCode()));

        MesWorkOrder wo = new MesWorkOrder();
        wo.setWoNo(req.woNo());
        wo.setProductCode(req.productCode());
        wo.setProductName(req.productName());
        wo.setLineCode(req.lineCode());
        wo.setRouteCode(req.routeCode());
        wo.setPlanQty(req.planQty());
        wo.setCompletedQty(0);
        wo.setNgQty(0);
        wo.setStatus("CREATED");
        wo.setRecipeProjectId(req.recipeProjectId());
        wo.setClearFlag("1".equals(req.clearFlag()) ? "1" : "0");
        wo.setSortOrder(req.sortOrder());
        wo.setUpdatedAt(LocalDateTime.now());
        return workOrderRepository.save(wo);
    }

    @Transactional(rollbackFor = Exception.class)
    public MesWorkOrder updateStatus(String woNo, String targetStatus) {
        MesWorkOrder wo = workOrderRepository.findByWoNo(woNo)
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "工单不存在: " + woNo));
        List<String> allowed = List.of("RELEASED", "RUNNING", "PAUSED", "COMPLETED");
        if (!allowed.contains(targetStatus)) {
            throw new MesBizException("INVALID_STATUS", "不支持的目标工单状态: " + targetStatus);
        }
        wo.setStatus(targetStatus);
        wo.setUpdatedAt(LocalDateTime.now());
        return workOrderRepository.save(wo);
    }
}
