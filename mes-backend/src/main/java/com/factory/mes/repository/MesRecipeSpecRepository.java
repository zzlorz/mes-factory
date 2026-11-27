package com.factory.mes.repository;

import com.factory.mes.entity.MesRecipeSpec;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesRecipeSpecRepository extends JpaRepository<MesRecipeSpec, Long> {
    List<MesRecipeSpec> findByDelFlagOrderByIdDesc(String delFlag);
    long countByRecipeProductionIdAndDelFlag(Long recipeProductionId, String delFlag);
}
