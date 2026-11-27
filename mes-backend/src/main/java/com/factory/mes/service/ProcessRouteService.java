package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.dto.RouteSaveRequest;
import com.factory.mes.entity.MesProcessRoute;
import com.factory.mes.repository.MesProcessRouteRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class ProcessRouteService {

    private final MesProcessRouteRepository routeRepository;

    public ProcessRouteService(MesProcessRouteRepository routeRepository) {
        this.routeRepository = routeRepository;
    }

    public List<MesProcessRoute> listAll() {
        return routeRepository.findAll();
    }

    public MesProcessRoute getByCode(String routeCode) {
        return routeRepository.findByRouteCode(routeCode)
                .orElseThrow(() -> new MesBizException("ROUTE_NOT_FOUND", "工艺路线不存在: " + routeCode));
    }

    @Transactional(rollbackFor = Exception.class)
    public MesProcessRoute saveOrUpdate(RouteSaveRequest req) {
        String cleanSequence = Arrays.stream(req.stationSequence().split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining(","));

        if (cleanSequence.isEmpty()) {
            throw new MesBizException("EMPTY_SEQUENCE", "工艺路线至少需包含一个有效工位");
        }

        MesProcessRoute route = routeRepository.findByRouteCode(req.routeCode())
                .orElseGet(MesProcessRoute::new);
        route.setRouteCode(req.routeCode());
        route.setRouteName(req.routeName());
        route.setProductCode(req.productCode());
        route.setVersion(req.version() != null && !req.version().isBlank() ? req.version() : "V1.0");
        route.setIsActive(true);
        route.setGraphJson(req.graphJson());
        route.setStationSequence(cleanSequence);
        route.setUpdatedAt(LocalDateTime.now());
        return routeRepository.save(route);
    }
}
