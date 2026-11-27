package com.factory.mes.repository;

import com.factory.mes.entity.MesRecipeProject;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesRecipeProjectRepository extends JpaRepository<MesRecipeProject, Long> {
    List<MesRecipeProject> findByDelFlagOrderByIdDesc(String delFlag);
    long countByRecipeSpecificationIdAndDelFlag(Long recipeSpecificationId, String delFlag);
}
