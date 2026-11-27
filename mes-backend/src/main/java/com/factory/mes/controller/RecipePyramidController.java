package com.factory.mes.controller;

import com.factory.mes.common.ApiResponse;
import com.factory.mes.entity.MesLine;
import com.factory.mes.entity.MesRecipeProduction;
import com.factory.mes.entity.MesRecipeProductionSite;
import com.factory.mes.entity.MesRecipeProject;
import com.factory.mes.entity.MesRecipeSpec;
import com.factory.mes.security.RequirePermission;
import com.factory.mes.service.AuditService;
import com.factory.mes.service.RecipePyramidService;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/recipe-pyramid")
public class RecipePyramidController {

    private final RecipePyramidService service;
    private final AuditService auditService;

    public RecipePyramidController(RecipePyramidService service, AuditService auditService) {
        this.service = service;
        this.auditService = auditService;
    }

    // ---- 1. Production Recipe ----

    @GetMapping("/production")
    @RequirePermission({"view:pyramid", "view:workorder"})
    public ApiResponse<List<Map<String, Object>>> listProduction() {
        return ApiResponse.ok(service.listProductionRecipes());
    }

    public record ProductionRecipeReq(Long id, String recipeName, String sleeveType, List<String> stationCodes) {}

    @PostMapping("/production")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<MesRecipeProduction> saveProduction(@RequestBody ProductionRecipeReq req) {
        MesRecipeProduction saved = service.saveProductionRecipe(req.id(), req.recipeName(), req.sleeveType(), req.stationCodes());
        auditService.record("三级配方与工艺链", "保存生产配方", saved.getRecipeName(),
                "袖型=" + saved.getSleeveType() + ", 站点数=" + (req.stationCodes() == null ? 0 : req.stationCodes().size()));
        return ApiResponse.ok("生产配方保存成功", saved);
    }

    public record SiteConfigReq(Integer nextProcessNum, Integer inspectionInterval) {}

    @PutMapping("/production/site/{siteRowId}")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<MesRecipeProductionSite> updateSite(
            @PathVariable Long siteRowId,
            @RequestBody SiteConfigReq req) {
        MesRecipeProductionSite saved = service.updateProductionSite(siteRowId, req.nextProcessNum(), req.inspectionInterval());
        auditService.record("三级配方与工艺链", "修改站点工艺链", saved.getSiteNum(),
                "下一工序号=" + req.nextProcessNum() + ", 抽检间隔=" + req.inspectionInterval());
        return ApiResponse.ok("站点工艺链配置已更新", saved);
    }

    @PostMapping("/production/{id}/check")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<Map<String, Object>> checkChain(@PathVariable Long id) {
        Map<String, Object> res = service.processChainCheck(id);
        auditService.record("三级配方与工艺链", "执行5大规则校验", String.valueOf(id), String.valueOf(res.get("message")));
        return ApiResponse.ok(String.valueOf(res.get("message")), res);
    }

    @DeleteMapping("/production/{id}")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<Void> deleteProduction(@PathVariable Long id) {
        service.deleteProductionRecipe(id);
        auditService.record("三级配方与工艺链", "删除生产配方", String.valueOf(id), "删除 Tier-1 生产配方 ID=" + id);
        return ApiResponse.ok("删除成功", null);
    }

    // ---- 2. Spec Recipe & 客户 SPEC 降级 ----

    @GetMapping("/spec")
    @RequirePermission({"view:pyramid", "view:workorder"})
    public ApiResponse<List<MesRecipeSpec>> listSpec() {
        return ApiResponse.ok(service.listSpecRecipes());
    }

    public record SpecRecipeReq(
            Long id,
            String specName,
            Long recipeProductionId,
            String specificationNum,
            BigDecimal mandrelDiameter,
            String designMilestone,
            String mode) {}

    @PostMapping("/spec")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<MesRecipeSpec> saveSpec(@RequestBody SpecRecipeReq req) {
        MesRecipeSpec saved = service.saveSpecRecipe(req.id(), req.specName(), req.recipeProductionId(),
                req.specificationNum(), req.mandrelDiameter(), req.designMilestone(), req.mode());
        auditService.record("三级配方与工艺链", "保存规格配方", saved.getSpecName(),
                "规格号=" + saved.getSpecificationNum() + ", 芯轴=" + saved.getMandrelDiameter());
        return ApiResponse.ok("规格配方保存成功(规格号已自动4位补零)", saved);
    }

    @DeleteMapping("/spec/{id}")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<Void> deleteSpec(@PathVariable Long id) {
        service.deleteSpecRecipe(id);
        auditService.record("三级配方与工艺链", "删除规格配方", String.valueOf(id), "删除 Tier-2 规格配方 ID=" + id);
        return ApiResponse.ok("删除成功", null);
    }

    @GetMapping("/spec/{specNum}/sync-params")
    @RequirePermission({"view:pyramid", "view:workorder"})
    public ApiResponse<Map<String, Object>> getSpecParams(
            @PathVariable String specNum,
            @RequestParam(defaultValue = "LINE-SLV-03") String lineCode) {
        return ApiResponse.ok(service.getSpecParametersWithFallback(specNum, lineCode));
    }

    @PostMapping("/customer-db/mode")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<MesLine> toggleCustomerDb(
            @RequestParam(defaultValue = "LINE-SLV-03") String lineCode,
            @RequestParam boolean disconnected,
            @RequestParam(defaultValue = "true") boolean localFallback) {
        MesLine line = service.toggleCustomerDbMode(lineCode, disconnected, localFallback);
        auditService.record("三级配方与工艺链", "切换客户SPEC通道模式", lineCode,
                "断联=" + disconnected + ", 允许降级=" + localFallback);
        return ApiResponse.ok(
                disconnected ? "已模拟客户SPEC库断联" : "客户SPEC库连接已恢复",
                line
        );
    }

    // ---- 3. Project Recipe ----

    @GetMapping("/project")
    @RequirePermission({"view:pyramid", "view:workorder"})
    public ApiResponse<List<MesRecipeProject>> listProject() {
        return ApiResponse.ok(service.listProjectRecipes());
    }

    public record ProjectRecipeReq(
            Long id,
            String projectName,
            Long recipeSpecificationId,
            String projectReference,
            BigDecimal sleeveLength,
            Boolean isSiam) {}

    @PostMapping("/project")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<MesRecipeProject> saveProject(@RequestBody ProjectRecipeReq req) {
        MesRecipeProject saved = service.saveProjectRecipe(req.id(), req.projectName(), req.recipeSpecificationId(),
                req.projectReference(), req.sleeveLength(), req.isSiam());
        auditService.record("三级配方与工艺链", "保存项目配方", saved.getProjectName(),
                "参考号=" + saved.getProjectReference() + ", 袖长=" + saved.getSleeveLength() + ", 双胞胎=" + saved.getIsSiam());
        return ApiResponse.ok("项目配方保存成功(参考号已自动2位补零)", saved);
    }

    @DeleteMapping("/project/{id}")
    @RequirePermission("action:recipe:edit")
    public ApiResponse<Void> deleteProject(@PathVariable Long id) {
        service.deleteProjectRecipe(id);
        auditService.record("三级配方与工艺链", "删除项目配方", String.valueOf(id), "删除 Tier-3 项目配方 ID=" + id);
        return ApiResponse.ok("删除成功", null);
    }
}
