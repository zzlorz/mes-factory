package com.factory.mes.repository;

import com.factory.mes.entity.MesRecipeProductionSite;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesRecipeProductionSiteRepository extends JpaRepository<MesRecipeProductionSite, Long> {
    List<MesRecipeProductionSite> findByRecipeProductionIdOrderByProcessNumAscIdAsc(Long recipeProductionId);
    void deleteByRecipeProductionId(Long recipeProductionId);
}
