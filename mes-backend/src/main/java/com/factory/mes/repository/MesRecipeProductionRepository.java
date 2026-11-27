package com.factory.mes.repository;

import com.factory.mes.entity.MesRecipeProduction;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesRecipeProductionRepository extends JpaRepository<MesRecipeProduction, Long> {
    List<MesRecipeProduction> findByDelFlagOrderByIdDesc(String delFlag);
}
