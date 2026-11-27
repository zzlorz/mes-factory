package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.MesFeedingHopper;
import com.factory.mes.entity.MesFeedingLog;
import com.factory.mes.entity.MesSpecSyncMaterial;
import com.factory.mes.repository.MesFeedingHopperRepository;
import com.factory.mes.repository.MesFeedingLogRepository;
import com.factory.mes.repository.MesSpecSyncMaterialRepository;
import com.factory.mes.repository.MesStationRepository;
import com.factory.mes.util.BarcodeUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class FeedingPokaYokeService {

    private final MesFeedingHopperRepository hopperRepo;
    private final MesFeedingLogRepository logRepo;
    private final MesSpecSyncMaterialRepository syncMaterialRepo;
    private final MesStationRepository stationRepo;
    private final EquipmentHealthAndonService equipmentAndonService;

    public FeedingPokaYokeService(
            MesFeedingHopperRepository hopperRepo,
            MesFeedingLogRepository logRepo,
            MesSpecSyncMaterialRepository syncMaterialRepo,
            MesStationRepository stationRepo,
            EquipmentHealthAndonService equipmentAndonService) {
        this.hopperRepo = hopperRepo;
        this.logRepo = logRepo;
        this.syncMaterialRepo = syncMaterialRepo;
        this.stationRepo = stationRepo;
        this.equipmentAndonService = equipmentAndonService;
    }

    public List<MesFeedingHopper> listHoppers() {
        return hopperRepo.findAllByOrderByLineCodeAscStationCodeAscHopperCodeAsc();
    }

    public List<MesFeedingLog> listRecentLogs() {
        return logRepo.findTop40ByOrderByIdDesc();
    }

    public MesFeedingHopper requireHopper(String hopperCode) {
        return hopperRepo.findByHopperCode(hopperCode)
                .orElseThrow(() -> new MesBizException("HOPPER_NOT_FOUND", "供料料仓不存在: " + hopperCode));
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> verifyAndLoad(
            String hopperCode,
            String scannedMaterialCode,
            String batchNo,
            String supplierCode,
            String specNum,
            LocalDate productionDate,
            int addQty,
            String operatorId) {
        if (scannedMaterialCode == null || scannedMaterialCode.isBlank()) {
            throw new MesBizException("INVALID_MATERIAL", "请扫描或输入物料编号");
        }
        if (addQty < 1 || addQty > 5000) {
            throw new MesBizException("INVALID_QTY", "单次加料数量需在 1 ~ 5000 之间");
        }

        MesFeedingHopper hopper = requireHopper(hopperCode);
        String mat = scannedMaterialCode.trim();
        String verifyResult = "OK";
        String verifyMsg = "上料扫码防错比对通过：料号匹配且批次在有效期内";

        // 1. 料仓工位防错校验 (料仓只能投指定料号)
        if (!hopper.getMaterialCode().equalsIgnoreCase(mat)) {
            verifyResult = "NG";
            verifyMsg = "防错拦截：扫描料号 [" + mat + "] 与料仓 [" + hopperCode + "] 绑定物料 [" + hopper.getMaterialCode() + "] 不一致，禁止混料投料！";
        } else if (specNum != null && !specNum.isBlank()) {
            // 2. Spec 配方物料与保质期防错比对
            String paddedSpec = BarcodeUtil.padLeftZero(specNum.trim(), 4);
            List<MesSpecSyncMaterial> specMats = syncMaterialRepo.findBySpecificationNumberOrderByProcessNumberAscIdAsc(paddedSpec);
            if (!specMats.isEmpty()) {
                MesSpecSyncMaterial matched = specMats.stream()
                        .filter(m -> mat.equalsIgnoreCase(m.getSupplierMaterialNumber())
                                || mat.equalsIgnoreCase(m.getInternalMaterialNumber()))
                        .findFirst()
                        .orElse(null);
                if (matched == null) {
                    verifyResult = "NG";
                    verifyMsg = "Spec 防错拦截：料号 [" + mat + "] 不属于规格 [" + paddedSpec + "] 允许的配方原料！";
                } else if (productionDate != null
                        && productionDate.plusDays(matched.getShelfLifeInDays()).isBefore(LocalDate.now())) {
                    verifyResult = "NG";
                    verifyMsg = "效期防错拦截：该批次原料已超过 Spec 规定保质期 (" + matched.getShelfLifeInDays() + " 天)，严禁上线！";
                } else {
                    verifyMsg = "Spec " + paddedSpec + " 原料及保质期(" + matched.getShelfLifeInDays() + "天)双校验通过";
                }
            }
        }

        MesFeedingLog log = new MesFeedingLog();
        log.setHopperCode(hopper.getHopperCode());
        log.setLineCode(hopper.getLineCode());
        log.setStationCode(hopper.getStationCode());
        log.setSpecNum(specNum != null && !specNum.isBlank() ? specNum.trim() : null);
        log.setMaterialCode(mat);
        log.setScanBatch(batchNo != null && !batchNo.isBlank() ? batchNo.trim() : "LOT-SCAN");
        log.setSupplierCode(supplierCode != null && !supplierCode.isBlank() ? supplierCode.trim() : "SUP-STD");
        log.setOperatorId(operatorId);
        log.setCreatedAt(LocalDateTime.now());

        if ("NG".equals(verifyResult)) {
            log.setActionType("POKA_YOKE_NG");
            log.setQtyDelta(0);
            log.setQtyAfter(hopper.getNowQty());
            log.setVerifyResult("NG");
            log.setVerifyMessage(verifyMsg);
            logRepo.save(log);

            Map<String, Object> ng = new LinkedHashMap<>();
            ng.put("verifyResult", "NG");
            ng.put("message", verifyMsg);
            ng.put("hopper", hopper);
            ng.put("log", log);
            return ng;
        }

        int newQty = Math.min(hopper.getMaxQty(), hopper.getNowQty() + addQty);
        int delta = newQty - hopper.getNowQty();
        hopper.setNowQty(newQty);
        if (batchNo != null && !batchNo.isBlank()) {
            hopper.setCurrentBatch(batchNo.trim());
        }
        if (supplierCode != null && !supplierCode.isBlank()) {
            hopper.setSupplierCode(supplierCode.trim());
        }
        hopper.setStatus(computeStatus(hopper));
        hopper.setUpdatedAt(LocalDateTime.now());
        hopper = hopperRepo.save(hopper);

        log.setActionType("LOAD");
        log.setQtyDelta(delta);
        log.setQtyAfter(newQty);
        log.setVerifyResult("OK");
        log.setVerifyMessage(verifyMsg);
        logRepo.save(log);

        Map<String, Object> ok = new LinkedHashMap<>();
        ok.put("verifyResult", "OK");
        ok.put("message", verifyMsg);
        ok.put("hopper", hopper);
        ok.put("log", log);
        return ok;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesFeedingHopper consume(String hopperCode, int cycles, String operatorId) {
        if (cycles < 1 || cycles > 200) {
            throw new MesBizException("INVALID_CYCLES", "消耗节拍次数需在 1 ~ 200 之间");
        }
        MesFeedingHopper hopper = requireHopper(hopperCode);
        int deduct = Math.min(hopper.getNowQty(), hopper.getUseQty() * cycles);
        int nextQty = hopper.getNowQty() - deduct;
        String prevStatus = hopper.getStatus();
        hopper.setNowQty(nextQty);
        hopper.setStatus(computeStatus(hopper));
        hopper.setUpdatedAt(LocalDateTime.now());
        hopper = hopperRepo.save(hopper);

        MesFeedingLog log = new MesFeedingLog();
        log.setHopperCode(hopper.getHopperCode());
        log.setLineCode(hopper.getLineCode());
        log.setStationCode(hopper.getStationCode());
        log.setActionType("CONSUME");
        log.setMaterialCode(hopper.getMaterialCode());
        log.setScanBatch(hopper.getCurrentBatch());
        log.setSupplierCode(hopper.getSupplierCode());
        log.setQtyDelta(-deduct);
        log.setQtyAfter(nextQty);
        log.setVerifyResult("OK");
        log.setVerifyMessage("产线生产消耗扣减，当前水位状态=" + hopper.getStatus());
        log.setOperatorId(operatorId);
        log.setCreatedAt(LocalDateTime.now());
        logRepo.save(log);

        if ("SHUTDOWN".equals(hopper.getStatus()) && !"SHUTDOWN".equals(prevStatus)) {
            stationRepo.findByStationCode(hopper.getStationCode()).ifPresent(st -> {
                st.setStatus("ALARM");
                st.setUpdatedAt(LocalDateTime.now());
                stationRepo.save(st);
            });
            equipmentAndonService.triggerSystemAndonIfAbsent(
                    hopper.getLineCode(),
                    hopper.getStationCode(),
                    "ALM-101",
                    "MATERIAL",
                    "料仓 [" + hopper.getHopperCode() + "] 余量 (" + nextQty + ") 低于停机阈值 (" + hopper.getShutdownQty() + ")，触发缺料联锁停机",
                    operatorId
            );
        }
        return hopper;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesFeedingHopper clearHopper(String hopperCode, String operatorId) {
        MesFeedingHopper hopper = requireHopper(hopperCode);
        int delta = -hopper.getNowQty();
        hopper.setNowQty(0);
        hopper.setCurrentBatch(null);
        hopper.setStatus(computeStatus(hopper));
        hopper.setUpdatedAt(LocalDateTime.now());
        hopper = hopperRepo.save(hopper);

        MesFeedingLog log = new MesFeedingLog();
        log.setHopperCode(hopper.getHopperCode());
        log.setLineCode(hopper.getLineCode());
        log.setStationCode(hopper.getStationCode());
        log.setActionType("CLEAR");
        log.setMaterialCode(hopper.getMaterialCode());
        log.setQtyDelta(delta);
        log.setQtyAfter(0);
        log.setVerifyResult("OK");
        log.setVerifyMessage("人工执行料仓清料排空");
        log.setOperatorId(operatorId);
        log.setCreatedAt(LocalDateTime.now());
        logRepo.save(log);
        return hopper;
    }

    private String computeStatus(MesFeedingHopper h) {
        int q = h.getNowQty();
        if (q <= h.getShutdownQty()) return "SHUTDOWN";
        if (q <= h.getWarningQty()) return "WARNING";
        if (q <= h.getRemindQty()) return "REMIND";
        return "NORMAL";
    }
}
