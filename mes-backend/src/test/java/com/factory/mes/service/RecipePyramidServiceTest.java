package com.factory.mes.service;

import com.factory.mes.entity.MesRecipeProduction;
import com.factory.mes.entity.MesRecipeProductionSite;
import com.factory.mes.repository.*;
import com.factory.mes.util.BarcodeUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RecipePyramidServiceTest {

    @Mock private MesRecipeProductionRepository prodRepo;
    @Mock private MesRecipeProductionSiteRepository prodSiteRepo;
    @Mock private MesRecipeSpecRepository specRepo;
    @Mock private MesRecipeProjectRepository projectRepo;
    @Mock private MesStationRepository stationRepo;
    @Mock private MesLineRepository lineRepo;
    @Mock private MesSpecSyncParamRepository syncParamRepo;
    @Mock private MesSpecSyncMaterialRepository syncMaterialRepo;
    @Mock private MesWorkOrderRepository workOrderRepo;

    @InjectMocks
    private RecipePyramidService service;

    @Test
    void barcodeUtil_buildAndParse20Digits_roundTrips() {
        String code = BarcodeUtil.buildBarcode("1", "3", "285", "1", LocalDate.of(2026, 11, 26), "3", 7);
        assertEquals("13028501261126030007", code);

        BarcodeUtil.BarcodeSegments seg = BarcodeUtil.parse(code);
        assertEquals("1", seg.designMilestone());
        assertEquals("3", seg.productionLocation());
        assertEquals("0285", seg.specNo());
        assertEquals("01", seg.projectReference());
        assertEquals("261126", seg.productionDate());
        assertEquals("03", seg.lineMachineNumber());
        assertEquals("0007", seg.consecutiveNumber());
    }

    @Test
    void processChainCheck_zaxMissingPair_failsWithPairError() {
        MesRecipeProduction rp = new MesRecipeProduction();
        rp.setId(1L);
        rp.setRecipeName("ZAX-TEST");
        rp.setSleeveType("ZAX");

        MesRecipeProductionSite s1 = new MesRecipeProductionSite();
        s1.setSiteNum("030-0");
        s1.setProcessNum(11);
        s1.setNextProcessNum(12);

        MesRecipeProductionSite s2 = new MesRecipeProductionSite();
        s2.setSiteNum("060-0");
        s2.setProcessNum(12);
        s2.setNextProcessNum(null);

        when(prodRepo.findById(1L)).thenReturn(Optional.of(rp));
        when(prodSiteRepo.findByRecipeProductionIdOrderByProcessNumAscIdAsc(1L)).thenReturn(List.of(s1, s2));
        when(prodRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> res = service.processChainCheck(1L);
        assertEquals(false, res.get("passed"));
        assertEquals("0", res.get("processCheck"));
        assertTrue(String.valueOf(res.get("message")).contains("080-0"));
    }

    @Test
    void processChainCheck_validChain_passes() {
        MesRecipeProduction rp = new MesRecipeProduction();
        rp.setId(2L);
        rp.setRecipeName("ZAX-OK");
        rp.setSleeveType("ZAX");

        MesRecipeProductionSite s1 = new MesRecipeProductionSite();
        s1.setSiteNum("030-0");
        s1.setProcessNum(11);
        s1.setNextProcessNum(12);

        MesRecipeProductionSite s2 = new MesRecipeProductionSite();
        s2.setSiteNum("060-0");
        s2.setProcessNum(12);
        s2.setNextProcessNum(13);

        MesRecipeProductionSite s3 = new MesRecipeProductionSite();
        s3.setSiteNum("080-0");
        s3.setProcessNum(13);
        s3.setNextProcessNum(null);

        when(prodRepo.findById(2L)).thenReturn(Optional.of(rp));
        when(prodSiteRepo.findByRecipeProductionIdOrderByProcessNumAscIdAsc(2L)).thenReturn(List.of(s1, s2, s3));
        when(prodRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Map<String, Object> res = service.processChainCheck(2L);
        assertEquals(true, res.get("passed"));
        assertEquals("1", res.get("processCheck"));
    }
}
