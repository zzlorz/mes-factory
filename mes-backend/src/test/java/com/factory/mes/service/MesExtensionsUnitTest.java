package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.dto.StationPassRequest;
import com.factory.mes.entity.*;
import com.factory.mes.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MesExtensionsUnitTest {

    @Mock private MesFeedingHopperRepository hopperRepo;
    @Mock private MesFeedingLogRepository feedingLogRepo;
    @Mock private MesSpecSyncMaterialRepository syncMaterialRepo;
    @Mock private MesStationRepository stationRepo;
    @Mock private EquipmentHealthAndonService equipmentAndonService;

    @InjectMocks
    private FeedingPokaYokeService feedingService;

    @Test
    void verifyAndLoad_mismatchedMaterial_returnsNgWithoutMutatingHopperQty() {
        MesFeedingHopper hopper = new MesFeedingHopper();
        hopper.setHopperCode("FEED-060-NR");
        hopper.setLineCode("LINE-SLV-03");
        hopper.setStationCode("060-0");
        hopper.setMaterialCode("NR-RUBBER-60SH");
        hopper.setNowQty(500);
        hopper.setMaxQty(1000);

        when(hopperRepo.findByHopperCode("FEED-060-NR")).thenReturn(Optional.of(hopper));
        when(feedingLogRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> res = feedingService.verifyAndLoad(
                "FEED-060-NR", "WRONG-MAT-999", "LOT-ERR", "SUP-X", "2850", LocalDate.now(), 200, "op01"
        );

        assertEquals("NG", res.get("verifyResult"));
        assertEquals(500, hopper.getNowQty());
        verify(hopperRepo, never()).save(any());
        verify(feedingLogRepo, times(1)).save(any());
    }

    @Test
    void verifyAndLoad_expiredMaterial_triggersShelfLifeNg() {
        MesFeedingHopper hopper = new MesFeedingHopper();
        hopper.setHopperCode("FEED-060-NR");
        hopper.setLineCode("LINE-SLV-03");
        hopper.setStationCode("060-0");
        hopper.setMaterialCode("NR-RUBBER-60SH");
        hopper.setNowQty(400);
        hopper.setMaxQty(1000);

        MesSpecSyncMaterial specMat = new MesSpecSyncMaterial();
        specMat.setSpecificationNumber("2850");
        specMat.setSupplierMaterialNumber("NR-RUBBER-60SH");
        specMat.setShelfLifeInDays(30);

        when(hopperRepo.findByHopperCode("FEED-060-NR")).thenReturn(Optional.of(hopper));
        when(syncMaterialRepo.findBySpecificationNumberOrderByProcessNumberAscIdAsc("2850")).thenReturn(List.of(specMat));
        when(feedingLogRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> res = feedingService.verifyAndLoad(
                "FEED-060-NR", "NR-RUBBER-60SH", "LOT-OLD", "SUP-RUB", "2850",
                LocalDate.now().minusDays(45), 100, "op01"
        );

        assertEquals("NG", res.get("verifyResult"));
        assertTrue(String.valueOf(res.get("message")).contains("保质期"));
    }

    @Test
    void consume_belowShutdownThreshold_triggersStationAlarmAndAndon() {
        MesFeedingHopper hopper = new MesFeedingHopper();
        hopper.setHopperCode("FEED-080-CORD");
        hopper.setLineCode("LINE-SLV-03");
        hopper.setStationCode("080-0");
        hopper.setMaterialCode("CORD-PA66-1400D");
        hopper.setUseQty(20);
        hopper.setNowQty(80);
        hopper.setMaxQty(1000);
        hopper.setRemindQty(300);
        hopper.setWarningQty(150);
        hopper.setShutdownQty(50);
        hopper.setStatus("WARNING");

        MesStation st = new MesStation();
        st.setStationCode("080-0");
        st.setLineCode("LINE-SLV-03");
        st.setStatus("RUNNING");

        when(hopperRepo.findByHopperCode("FEED-080-CORD")).thenReturn(Optional.of(hopper));
        when(hopperRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(feedingLogRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stationRepo.findByStationCode("080-0")).thenReturn(Optional.of(st));

        MesFeedingHopper updated = feedingService.consume("FEED-080-CORD", 2, "op01");

        assertEquals(40, updated.getNowQty());
        assertEquals("SHUTDOWN", updated.getStatus());
        assertEquals("ALARM", st.getStatus());
        verify(equipmentAndonService, times(1))
                .triggerSystemAndonIfAbsent(eq("LINE-SLV-03"), eq("080-0"), eq("ALM-101"), eq("MATERIAL"), anyString(), eq("op01"));
    }

    @Test
    void toolingLifecycle_usageToExpiredAndReplaceResetsHealth() {
        MesToolingAssetRepository toolRepo = mock(MesToolingAssetRepository.class);
        MesAlarmCodeRepository alarmRepo = mock(MesAlarmCodeRepository.class);
        MesDowntimeAndonRepository andonRepo = mock(MesDowntimeAndonRepository.class);
        MesStationRepository stRepo = mock(MesStationRepository.class);

        EquipmentHealthAndonService eqService = new EquipmentHealthAndonService(toolRepo, alarmRepo, andonRepo, stRepo);

        MesToolingAsset asset = new MesToolingAsset();
        asset.setToolCode("DIE-68.5-A2");
        asset.setLineCode("LINE-SLV-03");
        asset.setStationCode("060-0");
        asset.setSnNo("SN-OLD");
        asset.setNowTimes(9900);
        asset.setMaxTimes(10000);
        asset.setWarnRatioPercent(85);
        asset.setInstallDate(LocalDate.now().minusDays(30));
        asset.setExpireDate(LocalDate.now().plusDays(20));
        asset.setHealthStatus("ADVENT");

        MesStation st = new MesStation();
        st.setStationCode("060-0");
        st.setLineCode("LINE-SLV-03");
        st.setStatus("RUNNING");

        when(toolRepo.findByToolCode("DIE-68.5-A2")).thenReturn(Optional.of(asset));
        when(toolRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(stRepo.findByStationCode("060-0")).thenReturn(Optional.of(st));
        when(andonRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        MesToolingAsset expired = eqService.incrementUsage("DIE-68.5-A2", 200, "pe01");
        assertEquals("EXPIRED", expired.getHealthStatus());
        verify(andonRepo, times(1)).save(any());

        MesDowntimeAndon openTooling = new MesDowntimeAndon();
        openTooling.setAlarmCode("ALM-305");
        openTooling.setStationCode("060-0");
        openTooling.setAndonStatus("OPEN");
        openTooling.setStartTime(LocalDateTime.now().minusMinutes(5));
        when(andonRepo.findByStationCodeAndAndonStatusNot("060-0", "RESOLVED"))
                .thenReturn(List.of(openTooling), List.of());

        MesToolingAsset replaced = eqService.replaceTooling("DIE-68.5-A2", "SN-NEW-01", 12000, "pe01");
        assertEquals("HEALTHY", replaced.getHealthStatus());
        assertEquals(0, replaced.getNowTimes());
        assertEquals("SN-NEW-01", replaced.getSnNo());
        assertEquals("RESOLVED", openTooling.getAndonStatus());
    }

    @Test
    void passStation_scrappedWip_throwsScrappedException() {
        MesWipSnRepository wipRepo = mock(MesWipSnRepository.class);
        MesWorkOrderRepository woRepo = mock(MesWorkOrderRepository.class);
        MesProcessRouteRepository routeRepo = mock(MesProcessRouteRepository.class);
        MesStationRepository stRepo = mock(MesStationRepository.class);
        MesPassLogRepository logRepo = mock(MesPassLogRepository.class);

        WipStateMachineService wipService = new WipStateMachineService(wipRepo, woRepo, routeRepo, stRepo, logRepo);

        MesWipSn scrapped = new MesWipSn();
        scrapped.setSn("SN-SCRAP-01");
        scrapped.setWoNo("WO-1");
        scrapped.setState("SCRAP");
        scrapped.setScrapFlag("1");

        MesWorkOrder wo = new MesWorkOrder();
        wo.setWoNo("WO-1");
        wo.setStatus("RUNNING");

        when(logRepo.findByRequestId("REQ-S1")).thenReturn(Optional.empty());
        when(wipRepo.findBySnForUpdate("SN-SCRAP-01")).thenReturn(Optional.of(scrapped));
        when(woRepo.findByWoNo("WO-1")).thenReturn(Optional.of(wo));

        MesBizException ex = assertThrows(MesBizException.class, () ->
                wipService.passStation(new StationPassRequest("REQ-S1", "SN-SCRAP-01", "080-0", "PASS", null, 400, "op01"))
        );
        assertEquals("WIP_SCRAPPED", ex.getCode());
    }
}
