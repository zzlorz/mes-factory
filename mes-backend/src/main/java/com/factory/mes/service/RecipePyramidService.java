package com.factory.mes.service;

import com.factory.mes.common.MesBizException;
import com.factory.mes.entity.*;
import com.factory.mes.repository.*;
import com.factory.mes.util.BarcodeUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
public class RecipePyramidService {

    private final MesRecipeProductionRepository prodRepo;
    private final MesRecipeProductionSiteRepository prodSiteRepo;
    private final MesRecipeSpecRepository specRepo;
    private final MesRecipeProjectRepository projectRepo;
    private final MesStationRepository stationRepo;
    private final MesLineRepository lineRepo;
    private final MesSpecSyncParamRepository syncParamRepo;
    private final MesSpecSyncMaterialRepository syncMaterialRepo;
    private final MesWorkOrderRepository workOrderRepo;

    public RecipePyramidService(
            MesRecipeProductionRepository prodRepo,
            MesRecipeProductionSiteRepository prodSiteRepo,
            MesRecipeSpecRepository specRepo,
            MesRecipeProjectRepository projectRepo,
            MesStationRepository stationRepo,
            MesLineRepository lineRepo,
            MesSpecSyncParamRepository syncParamRepo,
            MesSpecSyncMaterialRepository syncMaterialRepo,
            MesWorkOrderRepository workOrderRepo) {
        this.prodRepo = prodRepo;
        this.prodSiteRepo = prodSiteRepo;
        this.specRepo = specRepo;
        this.projectRepo = projectRepo;
        this.stationRepo = stationRepo;
        this.lineRepo = lineRepo;
        this.syncParamRepo = syncParamRepo;
        this.syncMaterialRepo = syncMaterialRepo;
        this.workOrderRepo = workOrderRepo;
    }

    // ==================== 1. Production Recipe (工艺路线) ====================

    public List<Map<String, Object>> listProductionRecipes() {
        List<MesRecipeProduction> list = prodRepo.findByDelFlagOrderByIdDesc("0");
        List<Map<String, Object>> result = new ArrayList<>();
        for (MesRecipeProduction rp : list) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("recipe", rp);
            row.put("sites", prodSiteRepo.findByRecipeProductionIdOrderByProcessNumAscIdAsc(rp.getId()));
            result.add(row);
        }
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesRecipeProduction saveProductionRecipe(Long id, String recipeName, String sleeveType, List<String> stationCodes) {
        MesRecipeProduction rp = id != null
                ? prodRepo.findById(id).orElseThrow(() -> new MesBizException("RP_NOT_FOUND", "生产配方不存在"))
                : new MesRecipeProduction();
        rp.setRecipeName(recipeName.trim());
        rp.setSleeveType(sleeveType.trim().toUpperCase());
        rp.setProcessCheck("0");
        rp.setCheckMessage("站点配置已变更，需重新执行工艺链校验");
        rp.setDelFlag("0");
        rp.setUpdatedAt(LocalDateTime.now());
        rp = prodRepo.save(rp);

        // 保留原有参数映射（如果存在）
        Map<String, MesRecipeProductionSite> oldMap = new HashMap<>();
        for (MesRecipeProductionSite existing : prodSiteRepo.findByRecipeProductionIdOrderByProcessNumAscIdAsc(rp.getId())) {
            oldMap.put(existing.getSiteNum(), existing);
        }
        prodSiteRepo.deleteByRecipeProductionId(rp.getId());

        // 自动包含 LINE-SLV-03 默认必选站点 (default_use = 1) + 用户选择站点
        Set<String> targetCodes = new LinkedHashSet<>();
        for (MesStation st : stationRepo.findAllByOrderByLineCodeAscPosXAsc()) {
            if (Boolean.TRUE.equals(st.getDefaultUse())) {
                targetCodes.add(st.getStationCode());
            }
        }
        if (stationCodes != null) {
            targetCodes.addAll(stationCodes);
        }

        for (String code : targetCodes) {
            MesStation st = stationRepo.findByStationCode(code)
                    .orElseThrow(() -> new MesBizException("STATION_NOT_FOUND", "站点不存在: " + code));
            MesRecipeProductionSite prev = oldMap.get(code);
            MesRecipeProductionSite rps = new MesRecipeProductionSite();
            rps.setRecipeProductionId(rp.getId());
            rps.setSiteId(st.getId());
            rps.setSiteNum(st.getStationCode());
            rps.setSiteName(st.getStationName());
            rps.setProcessNum(st.getProcessNum());
            rps.setNextProcessNum(prev != null ? prev.getNextProcessNum() : st.getNextProcessNum());
            rps.setInspectionInterval(prev != null ? prev.getInspectionInterval() : st.getInspectionInterval());
            rps.setUpdatedAt(LocalDateTime.now());
            prodSiteRepo.save(rps);
        }
        return rp;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesRecipeProductionSite updateProductionSite(Long siteRowId, Integer nextProcessNum, Integer inspectionInterval) {
        MesRecipeProductionSite rps = prodSiteRepo.findById(siteRowId)
                .orElseThrow(() -> new MesBizException("RPS_NOT_FOUND", "工艺站点明细不存在"));
        if (inspectionInterval != null && inspectionInterval < 0) {
            throw new MesBizException("INVALID_INTERVAL", "抽检/清洗间隔必须为非负整数");
        }
        rps.setNextProcessNum(nextProcessNum);
        if (inspectionInterval != null) {
            rps.setInspectionInterval(inspectionInterval);
        }
        rps.setUpdatedAt(LocalDateTime.now());
        prodSiteRepo.save(rps);

        // 修改站点流向后，必须将所属生产配方的 processCheck 重置为 "0"
        prodRepo.findById(rps.getRecipeProductionId()).ifPresent(rp -> {
            rp.setProcessCheck("0");
            rp.setCheckMessage("工艺参数已修改，请重新执行工艺链校验");
            rp.setUpdatedAt(LocalDateTime.now());
            prodRepo.save(rp);
        });
        return rps;
    }

    /**
     * 5 项标准工艺链校验规则：
     * 1. 非末站/非0工序站点必须填写 nextProcessNum
     * 2. ZAX 袖型下 060-0/080-0、061-0/081-0 必须成对选择
     * 3. 每个站点的 nextProcessNum 必须在本配方工艺链中存在
     * 4. 不允许存在孤立终末工序（除最大工序号外，其余工序都必须有后继）
     * 5. 不允许存在无源中间工序（除最小工序号外，其余工序都必须被前置指向）
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> processChainCheck(Long productionId) {
        MesRecipeProduction rp = prodRepo.findById(productionId)
                .orElseThrow(() -> new MesBizException("RP_NOT_FOUND", "生产配方不存在"));
        List<MesRecipeProductionSite> sites = prodSiteRepo.findByRecipeProductionIdOrderByProcessNumAscIdAsc(productionId);

        List<String> errors = new ArrayList<>();
        List<String> siteNums = new ArrayList<>();
        Set<Integer> existingProcNums = new HashSet<>();
        Set<Integer> referencedNextNums = new HashSet<>();
        Set<Integer> outgoingProcNums = new HashSet<>();

        for (MesRecipeProductionSite s : sites) {
            siteNums.add(s.getSiteNum());
            if (s.getProcessNum() != null && s.getProcessNum() != 0) {
                existingProcNums.add(s.getProcessNum());
                if (s.getNextProcessNum() != null && s.getNextProcessNum() != 0) {
                    outgoingProcNums.add(s.getProcessNum());
                    referencedNextNums.add(s.getNextProcessNum());
                }
            }
        }

        int largestProc = existingProcNums.isEmpty() ? 0 : Collections.max(existingProcNums);
        int smallestProc = existingProcNums.isEmpty() ? 0 : Collections.min(existingProcNums);

        // 规则1：非末站/非0工序必填 nextProcessNum
        List<String> missingNextSites = new ArrayList<>();
        for (MesRecipeProductionSite s : sites) {
            if (s.getProcessNum() != null && s.getProcessNum() != 0 && s.getProcessNum() != largestProc) {
                if (s.getNextProcessNum() == null || s.getNextProcessNum() == 0) {
                    missingNextSites.add(s.getSiteNum());
                }
            }
        }
        if (!missingNextSites.isEmpty()) {
            errors.add("未配置下一站工序号: " + String.join(", ", missingNextSites));
        }

        // 规则2：ZAX 袖型成对检查
        if ("ZAX".equalsIgnoreCase(rp.getSleeveType())) {
            List<String> missingPairs = new ArrayList<>();
            if (siteNums.contains("060-0") && !siteNums.contains("080-0")) missingPairs.add("080-0");
            if (!siteNums.contains("060-0") && siteNums.contains("080-0")) missingPairs.add("060-0");
            if (siteNums.contains("061-0") && !siteNums.contains("081-0")) missingPairs.add("081-0");
            if (!siteNums.contains("061-0") && siteNums.contains("081-0")) missingPairs.add("061-0");
            if (!missingPairs.isEmpty()) {
                errors.add("ZAX 袖型必须成对配置站点，缺失: " + String.join(", ", missingPairs));
            }
        }

        // 规则3：nextProcessNum 引用的目标工序必须在当前站点集合中存在
        List<String> missingTargets = new ArrayList<>();
        for (Integer next : referencedNextNums) {
            if (!existingProcNums.contains(next)) {
                missingTargets.add(String.valueOf(next));
            }
        }
        if (!missingTargets.isEmpty()) {
            errors.add("下一站工序号目标不存在于当前路线: " + String.join(", ", missingTargets));
        }

        // 规则4：孤立终末工序检查
        List<String> orphaned = new ArrayList<>();
        for (Integer p : existingProcNums) {
            if (!outgoingProcNums.contains(p) && p != largestProc) {
                orphaned.add(String.valueOf(p));
            }
        }
        if (!orphaned.isEmpty()) {
            errors.add("存在孤立断尾工序(缺少下一站连接): " + String.join(", ", orphaned));
        }

        // 规则5：无源工序检查
        List<String> sourceless = new ArrayList<>();
        for (Integer p : existingProcNums) {
            if (!referencedNextNums.contains(p) && p != smallestProc) {
                sourceless.add(String.valueOf(p));
            }
        }
        if (!sourceless.isEmpty()) {
            errors.add("存在无前置来源的孤立工序: " + String.join(", ", sourceless));
        }

        boolean passed = errors.isEmpty() && !existingProcNums.isEmpty();
        rp.setProcessCheck(passed ? "1" : "0");
        rp.setCheckMessage(passed ? "工艺链校验通过 (OK)" : String.join("；", errors));
        rp.setUpdatedAt(LocalDateTime.now());
        prodRepo.save(rp);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("passed", passed);
        result.put("processCheck", rp.getProcessCheck());
        result.put("message", rp.getCheckMessage());
        result.put("errors", errors);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProductionRecipe(Long id) {
        if (specRepo.countByRecipeProductionIdAndDelFlag(id, "0") > 0) {
            throw new MesBizException("RECIPE_IN_USE", "该生产配方已被 Spec Recipe 引用，禁止删除");
        }
        prodRepo.findById(id).ifPresent(rp -> {
            rp.setDelFlag("1");
            prodRepo.save(rp);
        });
    }

    // ==================== 2. Spec Recipe (规格配方) & 客户SPEC降级 ====================

    public List<MesRecipeSpec> listSpecRecipes() {
        return specRepo.findByDelFlagOrderByIdDesc("0");
    }

    @Transactional(rollbackFor = Exception.class)
    public MesRecipeSpec saveSpecRecipe(
            Long id,
            String specName,
            Long recipeProductionId,
            String specificationNum,
            BigDecimal mandrelDiameter,
            String designMilestone,
            String mode) {
        prodRepo.findById(recipeProductionId)
                .orElseThrow(() -> new MesBizException("RP_NOT_FOUND", "关联的生产配方不存在"));

        MesRecipeSpec spec = id != null
                ? specRepo.findById(id).orElseThrow(() -> new MesBizException("SPEC_NOT_FOUND", "规格配方不存在"))
                : new MesRecipeSpec();
        spec.setSpecName(specName.trim());
        spec.setRecipeProductionId(recipeProductionId);
        // 4 位规格号自动补零
        spec.setSpecificationNum(BarcodeUtil.padLeftZero(specificationNum, 4));
        spec.setMandrelDiameter(mandrelDiameter);
        spec.setDesignMilestone(designMilestone != null && !designMilestone.isBlank() ? designMilestone.trim().substring(0, 1) : "1");
        spec.setMode(mode != null && !mode.isBlank() ? mode : "AUTO");
        spec.setDelFlag("0");
        spec.setUpdatedAt(LocalDateTime.now());
        return specRepo.save(spec);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteSpecRecipe(Long id) {
        if (projectRepo.countByRecipeSpecificationIdAndDelFlag(id, "0") > 0) {
            throw new MesBizException("SPEC_IN_USE", "该规格配方已被 Project Recipe 引用，禁止删除");
        }
        specRepo.findById(id).ifPresent(s -> {
            s.setDelFlag("1");
            specRepo.save(s);
        });
    }

    /**
     * 模拟 VCSpecService：根据产线 customerDbStatus 与 localDbFallback 状态决定读取客户SPEC库或降级本地同步表
     */
    public Map<String, Object> getSpecParametersWithFallback(String specNum, String lineCode) {
        String paddedSpec = BarcodeUtil.padLeftZero(specNum, 4);
        MesLine line = lineRepo.findByLineCode(lineCode != null ? lineCode : "LINE-SLV-03").orElse(null);

        boolean disconnected = line != null && "1".equals(line.getCustomerDbStatus());
        boolean allowFallback = line == null || "1".equals(line.getLocalDbFallback());

        if (disconnected && !allowFallback) {
            throw new MesBizException("CUSTOMER_DB_DISCONNECTED", "客户 SPEC 数据库已断联且未开启本地同步降级，快速失败拦截");
        }

        List<MesSpecSyncParam> params = syncParamRepo.findBySpecificationNumberOrderByProcessNumberAscIdAsc(paddedSpec);
        List<MesSpecSyncMaterial> materials = syncMaterialRepo.findBySpecificationNumberOrderByProcessNumberAscIdAsc(paddedSpec);

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("specificationNum", paddedSpec);
        res.put("source", disconnected ? "LOCAL_SYNC_FALLBACK (本地同步降级表)" : "CUSTOMER_SPEC_DB (客户SPEC库实时读取)");
        res.put("customerDbDisconnected", disconnected);
        res.put("localDbFallback", allowFallback);
        res.put("parameters", params);
        res.put("materials", materials);
        return res;
    }

    @Transactional(rollbackFor = Exception.class)
    public MesLine toggleCustomerDbMode(String lineCode, boolean disconnected, boolean localFallback) {
        MesLine line = lineRepo.findByLineCode(lineCode)
                .orElseThrow(() -> new MesBizException("LINE_NOT_FOUND", "产线不存在: " + lineCode));
        line.setCustomerDbStatus(disconnected ? "1" : "0");
        line.setLocalDbFallback(localFallback ? "1" : "0");
        return lineRepo.save(line);
    }

    // ==================== 3. Project Recipe (项目配方) ====================

    public List<MesRecipeProject> listProjectRecipes() {
        return projectRepo.findByDelFlagOrderByIdDesc("0");
    }

    @Transactional(rollbackFor = Exception.class)
    public MesRecipeProject saveProjectRecipe(
            Long id,
            String projectName,
            Long recipeSpecificationId,
            String projectReference,
            BigDecimal sleeveLength,
            Boolean isSiam) {
        specRepo.findById(recipeSpecificationId)
                .orElseThrow(() -> new MesBizException("SPEC_NOT_FOUND", "关联的规格配方不存在"));

        MesRecipeProject proj = id != null
                ? projectRepo.findById(id).orElseThrow(() -> new MesBizException("PROJ_NOT_FOUND", "项目配方不存在"))
                : new MesRecipeProject();
        proj.setProjectName(projectName.trim());
        proj.setRecipeSpecificationId(recipeSpecificationId);
        // 2 位项目参考号自动补零
        proj.setProjectReference(BarcodeUtil.padLeftZero(projectReference, 2));
        proj.setSleeveLength(sleeveLength != null ? sleeveLength : BigDecimal.valueOf(120));
        proj.setIsSiam(Boolean.TRUE.equals(isSiam));
        proj.setDelFlag("0");
        proj.setUpdatedAt(LocalDateTime.now());
        return projectRepo.save(proj);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteProjectRecipe(Long id) {
        if (workOrderRepo.countByRecipeProjectId(id) > 0) {
            throw new MesBizException("PROJECT_IN_USE", "该项目配方已被生产工单引用，禁止删除");
        }
        projectRepo.findById(id).ifPresent(p -> {
            p.setDelFlag("1");
            projectRepo.save(p);
        });
    }
}
