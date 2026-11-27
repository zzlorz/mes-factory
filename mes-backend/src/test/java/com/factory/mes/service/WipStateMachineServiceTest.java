package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.dto.StationPassRequest;
import com.factory.mes.dto.StationPassResponse;
import com.factory.mes.entity.MesPassLog;
import com.factory.mes.entity.MesProcessRoute;
import com.factory.mes.entity.MesStation;
import com.factory.mes.entity.MesWipSn;
import com.factory.mes.entity.MesWorkOrder;
import com.factory.mes.repository.MesPassLogRepository;
import com.factory.mes.repository.MesProcessRouteRepository;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.repository.MesWipSnRepository;
import com.factory.mes.repository.MesWorkOrderRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WipStateMachineServiceTest {

    @Mock private MesWipSnRepository wipSnRepository;
    @Mock private MesWorkOrderRepository workOrderRepository;
    @Mock private MesProcessRouteRepository routeRepository;
    @Mock private MesStationRepository stationRepository;
    @Mock private MesPassLogRepository passLogRepository;

    @InjectMocks
    private WipStateMachineService service;

    @Test
    void passStation_idempotentHit_returnsCachedResultWithoutMutation() {
        MesPassLog existing = new MesPassLog();
        existing.setRequestId("REQ-100");
        existing.setSn("SN-001");
        existing.setWoNo("WO-001");
        existing.setStationCode("ST-LOAD-01");
        existing.setFromState("INIT");
        existing.setToState("IN_PROCESS");
        existing.setResult("PASS");

        MesWipSn wip = new MesWipSn();
        wip.setSn("SN-001");
        wip.setNextStation("ST-SMT-02");

        when(passLogRepository.findByRequestId("REQ-100")).thenReturn(Optional.of(existing));
        when(wipSnRepository.findBySn("SN-001")).thenReturn(Optional.of(wip));

        StationPassResponse res = service.passStation(
                new StationPassRequest("REQ-100", "SN-001", "ST-LOAD-01", "PASS", null, 300, "OP-1")
        );

        assertTrue(res.idempotentHit());
        assertEquals("ST-SMT-02", res.nextStation());
        verify(wipSnRepository, never()).save(any());
        verify(passLogRepository, never()).save(any());
    }

    @Test
    void passStation_wrongStation_throwsRouteSequenceError() {
        MesWipSn wip = new MesWipSn();
        wip.setSn("SN-002");
        wip.setWoNo("WO-001");
        wip.setRouteCode("RT-1");
        wip.setState("INIT");
        wip.setNextStation("ST-LOAD-01");

        MesWorkOrder wo = new MesWorkOrder();
        wo.setWoNo("WO-001");
        wo.setStatus("RUNNING");

        when(passLogRepository.findByRequestId("REQ-101")).thenReturn(Optional.empty());
        when(wipSnRepository.findBySnForUpdate("SN-002")).thenReturn(Optional.of(wip));
        when(workOrderRepository.findByWoNo("WO-001")).thenReturn(Optional.of(wo));

        MesBizException ex = assertThrows(MesBizException.class, () ->
                service.passStation(new StationPassRequest("REQ-101", "SN-002", "ST-AOI-03", "PASS", null, 300, "OP-1"))
        );

        assertEquals("ROUTE_SEQUENCE_ERROR", ex.getCode());
    }

    @Test
    void passStation_validPass_advancesStateMachine() {
        MesWipSn wip = new MesWipSn();
        wip.setSn("SN-003");
        wip.setWoNo("WO-001");
        wip.setRouteCode("RT-1");
        wip.setState("INIT");
        wip.setNextStation("ST-LOAD-01");

        MesWorkOrder wo = new MesWorkOrder();
        wo.setWoNo("WO-001");
        wo.setStatus("RELEASED");
        wo.setPlanQty(10);
        wo.setCompletedQty(0);
        wo.setNgQty(0);

        MesProcessRoute route = new MesProcessRoute();
        route.setRouteCode("RT-1");
        route.setStationSequence("ST-LOAD-01,ST-SMT-02");

        MesStation st = new MesStation();
        st.setStationCode("ST-LOAD-01");
        st.setCycleCount(5L);

        when(passLogRepository.findByRequestId("REQ-102")).thenReturn(Optional.empty());
        when(wipSnRepository.findBySnForUpdate("SN-003")).thenReturn(Optional.of(wip));
        when(workOrderRepository.findByWoNo("WO-001")).thenReturn(Optional.of(wo));
        when(routeRepository.findByRouteCode("RT-1")).thenReturn(Optional.of(route));
        when(stationRepository.findByStationCode("ST-LOAD-01")).thenReturn(Optional.of(st));

        StationPassResponse res = service.passStation(
                new StationPassRequest("REQ-102", "SN-003", "ST-LOAD-01", "PASS", null, 450, "OP-1")
        );

        assertFalse(res.idempotentHit());
        assertEquals("IN_PROCESS", res.toState());
        assertEquals("ST-SMT-02", res.nextStation());
        assertEquals("RUNNING", wo.getStatus());
        verify(passLogRepository).save(any(MesPassLog.class));
    }
}
