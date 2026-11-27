package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.*;
import com.factory.mes.repository.*;
import com.factory.mes.util.BarcodeUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class LineExecutionService {

    private final MesWorkOrderRepository workOrderRepo;
    private final MesWorkOrderHisRepository workOrderHisRepo;
    private final MesRecipeProjectRepository projectRepo;
    private final MesRecipeSpecRepository specRepo;
    private final MesRecipeProductionRepository prodRepo;
    private final MesRecipeProductionSiteRepository prodSiteRepo;
    private final MesLineRepository lineRepo;
    private final MesStationRepository stationRepo;
    private final MesWipSnRepository wipSnRepo;
    private final MesProcessExecHeaderRepository execHeaderRepo;
    private final MesProcessExecValueRepository execValueRepo;
    private final RecipePyramidService recipePyramidService;

    public LineExecutionService(
            MesWorkOrderRepository workOrderRepo,
            MesWorkOrderHisRepository workOrderHisRepo,
            MesRecipeProjectRepository projectRepo,
            MesRecipeSpecRepository specRepo,
            MesRecipeProductionRepository prodRepo,
            MesRecipeProductionSiteRepository prodSiteRepo,
            MesLineRepository lineRepo,
            MesStationRepository stationRepo,
            MesWipSnRepository wipSnRepo,
            MesProcessExecHeaderRepository execHeaderRepo,
            MesProcessExecValueRepository execValueRepo,
            RecipePyramidService recipePyramidService) {
        this.workOrderRepo = workOrderRepo;
        this.workOrderHisRepo = workOrderHisRepo;
        this.projectRepo = projectRepo;
        this.specRepo = specRepo;
        this.prodRepo = prodRepo;
        this.prodSiteRepo = prodSiteRepo;
        this.lineRepo = lineRepo;
        this.stationRepo = stationRepo;
        this.wipSnRepo = wipSnRepo;
        this.execHeaderRepo = execHeaderRepo;
        this.execValueRepo = execValueRepo;
        this.recipePyramidService = recipePyramidService;
    }

    /**
     * 工单下发全线配方至 SCADA (复刻 WorksheetController.downrecipe + ScadaService.downrecipe)
     */
    @Transactional(rollbackFor = Exception.class)
    @SuppressWarnings("unchecked")
    public Map<String, Object> downrecipeAndActivate(String woNo) {
        MesWorkOrder wo = workOrderRepo.findByWoNo(woNo)
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "工单不存在: " + woNo));
        if (wo.getRecipeProjectId() == null) {
            throw new MesBizException("NO_PROJECT_RECIPE", "该工单未绑定 Project Recipe，无法组装全线配方");
        }

        // 检查同产线是否有其他运行中工单
        List<MesWorkOrder> runningList = workOrderRepo.findByLineCodeAndStatusOrderBySortOrderAscIdAsc(wo.getLineCode(), "RUNNING");
        for (MesWorkOrder r : runningList) {
            if (!r.getWoNo().equals(wo.getWoNo())) {
                throw new MesBizException("LINE_HAS_RUNNING_WO", "产线 " + wo.getLineCode() + " 已有生产中工单: " + r.getWoNo());
            }
        }

        MesRecipeProject project = projectRepo.findById(wo.getRecipeProjectId())
                .orElseThrow(() -> new MesBizException("PROJ_NOT_FOUND", "项目配方不存在"));
        MesRecipeSpec spec = specRepo.findById(project.getRecipeSpecificationId())
                .orElseThrow(() -> new MesBizException("SPEC_NOT_FOUND", "规格配方不存在"));
        MesRecipeProduction production = prodRepo.findById(spec.getRecipeProductionId())
                .orElseThrow(() -> new MesBizException("RP_NOT_FOUND", "生产配方不存在"));

        if (!"1".equals(production.getProcessCheck())) {
            throw new MesBizException("PROCESS_CHECK_NOT_OK",
                    "生产配方 [" + production.getRecipeName() + "] 工艺链校验未通过，禁止下发！");
        }

        List<MesRecipeProductionSite> sites = prodSiteRepo.findByRecipeProductionIdOrderByProcessNumAscIdAsc(production.getId());
        Map<String, Object> syncData = recipePyramidService.getSpecParametersWithFallback(spec.getSpecificationNum(), wo.getLineCode());
        List<MesSpecSyncParam> params = (List<MesSpecSyncParam>) syncData.get("parameters");
        List<MesSpecSyncMaterial> materials = (List<MesSpecSyncMaterial>) syncData.get("materials");

        String formattedMandrel = String.format("%04d", spec.getMandrelDiameter().multiply(BigDecimal.TEN).intValue());

        List<Map<String, Object>> scadaPayload = new ArrayList<>();
        for (MesRecipeProductionSite site : sites) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("projectName", wo.getWoNo());
            item.put("amountOfPieces", wo.getPlanQty());
            item.put("sleeveType", production.getSleeveType());
            item.put("sleeveLength", project.getSleeveLength());
            item.put("projectReference", project.getProjectReference());
            item.put("designMilestone", spec.getDesignMilestone());
            item.put("mandrelDiameter", formattedMandrel);
            item.put("specificationNumber", spec.getSpecificationNum());
            item.put("siteId", site.getSiteId());
            item.put("siteNum", site.getSiteNum());
            item.put("inspectionInterval", site.getInspectionInterval());
            item.put("processNum", site.getProcessNum());
            item.put("nextProcessNum", site.getNextProcessNum());

            String toolingSetUp = "";
            String targetThickness = "";
            for (MesSpecSyncParam p : params) {
                if (Objects.equals(p.getProcessNumber(), site.getProcessNum())) {
                    if (p.getParameterName().toLowerCase().contains("tooling_setup")) {
                        toolingSetUp = p.getParameterValueText() != null ? p.getParameterValueText() : "";
                    }
                    if (p.getParameterName().toLowerCase().contains("targettickness")
                            || p.getParameterName().toLowerCase().contains("cord distance")) {
                        targetThickness = p.getParameterValueDecimal() != null ? p.getParameterValueDecimal().toString() : "";
                    }
                }
            }
            item.put("toolingSetUp", toolingSetUp);
            item.put("targetThickness", targetThickness);

            String materialNumber = "";
            int shelfLifeInDays = 0;
            for (MesSpecSyncMaterial m : materials) {
                if (Objects.equals(m.getProcessNumber(), site.getProcessNum())) {
                    materialNumber = m.getSupplierMaterialNumber() != null ? m.getSupplierMaterialNumber()
                            : (m.getInternalMaterialNumber() != null ? m.getInternalMaterialNumber() : "");
                    shelfLifeInDays = m.getShelfLifeInDays() != null ? m.getShelfLifeInDays() : 0;
                }
            }
            item.put("materialNumber", materialNumber);
            item.put("shelfLifeInDays", shelfLifeInDays);
            scadaPayload.add(item);
        }

        // 若该工单曾经生产过(firstDate != null)，归档历史表 MesWorkOrderHis
        if (wo.getFirstDate() != null) {
            MesWorkOrderHis his = new MesWorkOrderHis();
            his.setWorksheetId(wo.getId());
            his.setWoNo(wo.getWoNo());
            his.setPlanQty(wo.getPlanQty());
            his.setCompletedQty(wo.getCompletedQty());
            his.setNgQty(wo.getNgQty());
            his.setClearFlag(wo.getClearFlag());
            workOrderHisRepo.save(his);
        }

        // 激活当前工单
        wo.setStatus("RUNNING");
        wo.setFirstDate(LocalDateTime.now());
        wo.setCompletedQty(0);
        wo.setNgQty(0);
        wo.setUpdatedAt(LocalDateTime.now());
        workOrderRepo.save(wo);

        // 若工单要求清线(clearFlag=1)，将产线置为待清线确认状态，供完工切单前阻断检查
        lineRepo.findByLineCode(wo.getLineCode()).ifPresent(line -> {
            line.setClearLineConfirmed(!"1".equals(wo.getClearFlag()));
            lineRepo.save(line);
        });

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("workOrder", wo);
        res.put("specSource", syncData.get("source"));
        res.put("scadaEndpoint", "/Recipe/VC_Update_Recipe");
        res.put("sitesArray", scadaPayload);
        return res;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesLine confirmClearLine(String lineCode) {
        MesLine line = lineRepo.findByLineCode(lineCode)
                .orElseThrow(() -> new MesBizException("LINE_NOT_FOUND", "产线不存在: " + lineCode));
        line.setClearLineConfirmed(true);
        return lineRepo.save(line);
    }

    @Transactional(rollbackFor = Exception.class)
    public MesWorkOrder updateScheduleConfig(String woNo, Integer sortOrder, String clearFlag, Long recipeProjectId) {
        MesWorkOrder wo = workOrderRepo.findByWoNo(woNo)
                .orElseThrow(() -> new MesBizException("WO_NOT_FOUND", "工单不存在"));
        if ("RUNNING".equals(wo.getStatus())) {
            throw new MesBizException("WO_RUNNING", "生产中工单不允许修改排产配置");
        }
        if (sortOrder != null) wo.setSortOrder(sortOrder);
        if (clearFlag != null && ("0".equals(clearFlag) || "1".equals(clearFlag))) wo.setClearFlag(clearFlag);
        if (recipeProjectId != null) wo.setRecipeProjectId(recipeProjectId);
        wo.setUpdatedAt(LocalDateTime.now());
        return workOrderRepo.save(wo);
    }

    /**
     * 首站进站 (复刻 ApiController.siteIn)：
     * 1. 若产线无生产中工单，校验上笔工单 clearFlag：需要清线则阻断，无需清线则自动按 sortOrder 下发并激活下一工单
     * 2. 校验旧条码是否可复用(配方相同且无非11工序记录)
     * 3. 生成 20 位工业追溯条码并写入 WIP 产品记录
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> siteIn(String lineCode, String siteNum, String trayId, String proKey) {
        MesLine line = lineRepo.findByLineCode(lineCode)
                .orElseThrow(() -> new MesBizException("LINE_NOT_FOUND", "产线不存在: " + lineCode));

        List<MesWorkOrder> running = workOrderRepo.findByLineCodeAndStatusOrderBySortOrderAscIdAsc(lineCode, "RUNNING");
        MesWorkOrder activeWo = running.isEmpty() ? null : running.get(0);
        boolean autoSwitched = false;

        if (activeWo == null) {
            Optional<MesWorkOrder> latestOpt = workOrderRepo.findTopByLineCodeAndFirstDateIsNotNullOrderByFirstDateDesc(lineCode);
            if (latestOpt.isPresent()) {
                MesWorkOrder latest = latestOpt.get();
                if ("1".equals(latest.getClearFlag()) && !Boolean.TRUE.equals(line.getClearLineConfirmed())) {
                    Map<String, Object> blocked = new LinkedHashMap<>();
                    blocked.put("blocked", true);
                    blocked.put("code", "CLEAR_LINE_REQUIRED");
                    blocked.put("status", "blocked");
                    blocked.put("remark", "上笔工单 [" + latest.getWoNo() + "] 配置了清线标志(clear_flag=1)，请先人工确认清线后再自动切单！");
                    return blocked;
                }
            }
            List<MesWorkOrder> pending = new ArrayList<>();
            pending.addAll(workOrderRepo.findByLineCodeAndStatusOrderBySortOrderAscIdAsc(lineCode, "CREATED"));
            pending.addAll(workOrderRepo.findByLineCodeAndStatusOrderBySortOrderAscIdAsc(lineCode, "RELEASED"));
            pending.sort(Comparator.comparing(w -> w.getSortOrder() == null ? Integer.MAX_VALUE : w.getSortOrder()));
            Optional<MesWorkOrder> nextOpt = pending.stream().filter(w -> w.getRecipeProjectId() != null).findFirst();

            if (nextOpt.isEmpty()) {
                Map<String, Object> blocked = new LinkedHashMap<>();
                blocked.put("blocked", true);
                blocked.put("code", "NO_PENDING_WORKSHEET");
                blocked.put("status", "blocked");
                blocked.put("remark", "产线无待生产工单，请先创建并绑定 Project Recipe");
                return blocked;
            }
            downrecipeAndActivate(nextOpt.get().getWoNo());
            activeWo = workOrderRepo.findByWoNo(nextOpt.get().getWoNo()).orElseThrow();
            autoSwitched = true;
        }

        if (activeWo.getRecipeProjectId() == null) {
            throw new MesBizException("NO_PROJECT_RECIPE", "当前运行工单未绑定 Project Recipe");
        }
        MesRecipeProject project = projectRepo.findById(activeWo.getRecipeProjectId()).orElseThrow();
        MesRecipeSpec spec = specRepo.findById(project.getRecipeSpecificationId()).orElseThrow();

        // 判断旧条码复用条件：同里程碑/工厂/规格/项目参考号，且不存在非11号工序记录
        boolean reused = false;
        String barcode = null;
        if (proKey != null && proKey.length() >= 20) {
            try {
                BarcodeUtil.BarcodeSegments seg = BarcodeUtil.parse(proKey);
                if (!"1".equals(line.getCustomerDbStatus())
                        && spec.getDesignMilestone().equals(seg.designMilestone())
                        && "3".equals(seg.productionLocation())
                        && spec.getSpecificationNum().equals(seg.specNo())
                        && project.getProjectReference().equals(seg.projectReference())) {
                    List<MesProcessExecHeader> hist = execHeaderRepo.findByBarcodeSleeveOrderByIdDesc(proKey);
                    boolean hasNonFirst = hist.stream().anyMatch(h -> !Integer.valueOf(11).equals(h.getProcessStepNum()));
                    if (!hasNonFirst) {
                        barcode = proKey;
                        reused = true;
                    }
                }
            } catch (Exception ignored) {
            }
        }

        if (!reused) {
            int seq = wipSnRepo.findByWoNoOrderByIdDesc(activeWo.getWoNo()).size() + 1;
            barcode = BarcodeUtil.buildBarcode(
                    spec.getDesignMilestone(),
                    "3",
                    spec.getSpecificationNum(),
                    project.getProjectReference(),
                    LocalDate.now(),
                    line.getLineNum(),
                    seq
            );
            // 若同日生成冲突，递增流水
            while (wipSnRepo.findBySn(barcode).isPresent()) {
                seq++;
                barcode = BarcodeUtil.buildBarcode(
                        spec.getDesignMilestone(), "3", spec.getSpecificationNum(),
                        project.getProjectReference(), LocalDate.now(), line.getLineNum(), seq);
            }

            MesWipSn wip = new MesWipSn();
            wip.setSn(barcode);
            wip.setWoNo(activeWo.getWoNo());
            wip.setRouteCode(activeWo.getRouteCode());
            wip.setCurrentStation(siteNum);
            wip.setNextStation("060-0");
            wip.setState("IN_PROCESS");
            wip.setLastResult("PASS");
            wip.setTrayId(trayId);
            wip.setFinishFlag("0");
            wip.setOkFlag("0");
            wip.setUpdatedAt(LocalDateTime.now());
            wipSnRepo.save(wip);

            activeWo.setCompletedQty(activeWo.getCompletedQty() + 1);
            if (activeWo.getCompletedQty() >= activeWo.getPlanQty()) {
                activeWo.setStatus("COMPLETED");
                activeWo.setFinishDate(LocalDateTime.now());
            }
            activeWo.setUpdatedAt(LocalDateTime.now());
            workOrderRepo.save(activeWo);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("blocked", false);
        res.put("status", "ok");
        res.put("barcode", barcode);
        res.put("reused", reused);
        res.put("autoSwitched", autoSwitched);
        res.put("woNo", activeWo.getWoNo());
        res.put("woStatus", activeWo.getStatus());
        res.put("segments", BarcodeUtil.parse(barcode));
        res.put("remark", reused ? "满足配方与工序条件，复用原条码" : "首站进站成功，已生成20位唯一条码");
        return res;
    }

    /**
     * 工位出站上报与分工序路由存储 (复刻 ApiController.siteOut + MesProcessDetailsRouterService)
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> siteOut(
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
            List<Map<String, Object>> stationDatas) {
        BarcodeUtil.BarcodeSegments seg = BarcodeUtil.parse(barcode);
        MesStation site = stationRepo.findByStationCode(siteNum)
                .orElseThrow(() -> new MesBizException("STATION_NOT_FOUND", "站点不存在: " + siteNum));

        String traceBucket = resolveTraceBucket(site.getStationCode(), site.getProcessNum());

        MesProcessExecHeader header = new MesProcessExecHeader();
        header.setTraceBucket(traceBucket);
        header.setBarcodeSleeve(seg.barcodeSleeve());
        header.setSpecNumber(seg.specNo());
        header.setProjectReference(seg.projectReference());
        header.setDesignMilestone(seg.designMilestone());
        header.setStationMachine("010-0".equals(siteNum) && lastStation != null && !lastStation.isBlank() ? lastStation : siteNum);
        header.setProcessStep(site.getStationName());
        header.setProcessStepNum("050-0".equals(siteNum) ? 0 : site.getProcessNum());
        header.setResult("010-0".equals(siteNum) ? 1 : result);
        header.setResultDetail(resultDetail != null && !resultDetail.isBlank() ? resultDetail : (result == 0 ? "OK" : "ERR-GENERIC"));
        header.setCycleTimeSec(cycleTimeSec != null ? cycleTimeSec : BigDecimal.valueOf(8.5));
        header.setProcessingTimeSec(processingTimeSec != null ? processingTimeSec : BigDecimal.valueOf(6.2));
        header.setTrayId(trayId);
        header = execHeaderRepo.save(header);

        if (stationDatas != null) {
            for (Map<String, Object> sd : stationDatas) {
                MesProcessExecValue val = new MesProcessExecValue();
                val.setHeaderId(header.getId());
                val.setParameterName(String.valueOf(sd.getOrDefault("typeName", "Unknown")));
                String vType = String.valueOf(sd.getOrDefault("valueType", "String"));
                val.setParameterType(vType);
                val.setParameterUnit(String.valueOf(sd.getOrDefault("valueUnit", "")));
                val.setValueResult(String.valueOf(sd.getOrDefault("valueResult", "1")));
                Object rawVal = sd.get("valueReal");
                String strVal = rawVal == null ? "" : String.valueOf(rawVal);
                if (!strVal.isBlank()) {
                    if ("Int".equalsIgnoreCase(vType)) {
                        val.setParameterValueNumber(Integer.parseInt(strVal));
                    } else if ("Real".equalsIgnoreCase(vType)) {
                        val.setParameterValueDecimal(new BigDecimal(strVal));
                    } else if ("Boolean".equalsIgnoreCase(vType)) {
                        val.setParameterValueBoolean("1".equals(strVal) || Boolean.parseBoolean(strVal));
                    } else {
                        val.setParameterValueText(strVal);
                    }
                }
                execValueRepo.save(val);
            }
        }

        // 站点与产品状态更新 (复刻 010-0 NOK 站反扣与 type=3 脱模末站下线)
        Optional<MesWipSn> wipOpt = wipSnRepo.findBySn(seg.barcodeSleeve());
        if ("010-0".equals(siteNum)) {
            if (lastStation != null && !lastStation.isBlank()) {
                stationRepo.findByStationCode(lastStation).ifPresent(ls -> {
                    ls.setOkQty(Math.max(0, ls.getOkQty() - 1));
                    ls.setNgQty(ls.getNgQty() + 1);
                    stationRepo.save(ls);
                });
            }
            if (lastProcess != null && lastProcess > 0) {
                for (MesProcessExecHeader prev : execHeaderRepo.findByBarcodeSleeveAndProcessStepNumOrderByIdDesc(seg.barcodeSleeve(), lastProcess)) {
                    prev.setResult(1);
                    prev.setResultDetail(header.getResultDetail());
                    execHeaderRepo.save(prev);
                }
            }
            wipOpt.ifPresent(w -> {
                w.setCurrentStation("010-0");
                w.setState("NG_HOLD");
                w.setOkFlag("1");
                w.setFinishFlag("1");
                w.setLastResult("FAIL");
                w.setUpdatedAt(LocalDateTime.now());
                wipSnRepo.save(w);
                workOrderRepo.findByWoNo(w.getWoNo()).ifPresent(wo -> {
                    wo.setNgQty(wo.getNgQty() + 1);
                    workOrderRepo.save(wo);
                });
            });
        } else {
            if (result == 1) {
                site.setNgQty(site.getNgQty() + 1);
            } else {
                site.setOkQty(site.getOkQty() + 1);
            }
            site.setCycleCount(site.getCycleCount() + 1);
            site.setUpdatedAt(LocalDateTime.now());
            stationRepo.save(site);

            if ("3".equals(site.getSiteCategory())) {
                wipOpt.ifPresent(w -> {
                    w.setCurrentStation(siteNum);
                    w.setNextStation(null);
                    w.setState("DONE");
                    w.setFinishFlag("1");
                    w.setOkFlag("0");
                    w.setLastResult("PASS");
                    w.setUpdatedAt(LocalDateTime.now());
                    wipSnRepo.save(w);
                });
            } else {
                wipOpt.ifPresent(w -> {
                    w.setCurrentStation(siteNum);
                    w.setUpdatedAt(LocalDateTime.now());
                    wipSnRepo.save(w);
                });
            }
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("status", "ok");
        res.put("traceBucket", traceBucket);
        res.put("headerId", header.getId());
        res.put("barcode", seg.barcodeSleeve());
        res.put("stationMachine", header.getStationMachine());
        res.put("result", header.getResult() == 0 ? "OK" : "NG");
        return res;
    }

    /**
     * 加热站(180-0)进站防错校验 (复刻 ApiController.siteInHeater)
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> siteInHeater(String lineCode, String siteNum, String barcode) {
        BarcodeUtil.BarcodeSegments seg = BarcodeUtil.parse(barcode);
        Map<String, Object> syncData = recipePyramidService.getSpecParametersWithFallback(seg.specNo(), lineCode);
        List<MesSpecSyncParam> params = (List<MesSpecSyncParam>) syncData.get("parameters");

        int floorDays = 0;
        for (MesSpecSyncParam p : params) {
            if (Integer.valueOf(18).equals(p.getProcessNumber())
                    && "FloorTimeAfterVulcanization".equalsIgnoreCase(p.getParameterName())
                    && p.getParameterValueNumber() != null) {
                floorDays = p.getParameterValueNumber();
            }
        }

        LocalDate prodDate = seg.productionDateFormatted();
        LocalDate expireDate = prodDate.plusDays(floorDays);
        boolean releaseDate = !expireDate.isBefore(LocalDate.now());

        List<MesProcessExecHeader> heaterHist = execHeaderRepo.findByBarcodeSleeveAndProcessStepNumOrderByIdDesc(seg.barcodeSleeve(), 35);
        boolean releaseConicalHeater = releaseDate && heaterHist.isEmpty();

        List<MesProcessExecHeader> testHist = execHeaderRepo.findByBarcodeSleeveAndProcessStepNumOrderByIdDesc(seg.barcodeSleeve(), 30);
        boolean eolOk = !testHist.isEmpty() && testHist.get(0).getResult() == 0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("barcode", seg.barcodeSleeve());
        res.put("productionDate", prodDate.toString());
        res.put("floorTimeAfterVulcanizationDays", floorDays);
        res.put("expireDate", expireDate.toString());
        res.put("releaseDate", releaseDate);
        res.put("alreadyProcessedHeater", !heaterHist.isEmpty());
        res.put("eolTestingOk", eolOk);
        res.put("releaseConicalHeater", releaseConicalHeater);
        res.put("releaseTestingTable", releaseDate && eolOk);
        res.put("message", !releaseDate
                ? "超期拦截：已超过硫化后停放有效期 (" + expireDate + ")"
                : (!heaterHist.isEmpty()
                ? "重复拦截：该条码已执行过加热工序(35)"
                : (eolOk ? "校验放行：停放期有效且前道 EOL 测试 OK" : "提示：停放期有效，但未检测到前道工序(30) OK 记录")));
        return res;
    }

    /**
     * 全生命周期产品追溯查询 (按条码拆解 + 分工序过程参数聚合)
     */
    public Map<String, Object> traceByBarcode(String barcode) {
        BarcodeUtil.BarcodeSegments seg = BarcodeUtil.parse(barcode.trim());
        List<MesProcessExecHeader> headers = execHeaderRepo.findByBarcodeSleeveOrderByIdDesc(seg.barcodeSleeve());

        List<Map<String, Object>> records = new ArrayList<>();
        for (MesProcessExecHeader h : headers) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("header", h);
            row.put("values", execValueRepo.findByHeaderIdOrderByIdAsc(h.getId()));
            records.add(row);
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("segments", seg);
        res.put("wip", wipSnRepo.findBySn(seg.barcodeSleeve()).orElse(null));
        res.put("records", records);
        return res;
    }

    public List<MesProcessExecHeader> listRecentExecutions() {
        return execHeaderRepo.findTop40ByOrderByIdDesc();
    }

    private String resolveTraceBucket(String stationCode, Integer processNum) {
        if ("010-0".equals(stationCode)) return "NOK";
        if ("050-0".equals(stationCode)) return "SI";
        if (processNum == null) return "MISC";
        return switch (processNum) {
            case 12, 14, 16 -> "EXT";
            case 13, 15 -> "COR";
            case 17 -> "VUL";
            case 18, 35 -> "CON";
            case 30 -> "EOL";
            default -> "MISC";
        };
    }
}
