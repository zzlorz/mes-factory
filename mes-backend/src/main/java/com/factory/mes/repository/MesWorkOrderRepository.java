package com.factory.mes.repository;

import com.factory.mes.entity.MesWorkOrder;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MesWorkOrderRepository extends JpaRepository<MesWorkOrder, Long> {
    Optional<MesWorkOrder> findByWoNo(String woNo);
    List<MesWorkOrder> findAllByOrderByIdDesc();
    List<MesWorkOrder> findByLineCodeAndStatusOrderBySortOrderAscIdAsc(String lineCode, String status);
    Optional<MesWorkOrder> findTopByLineCodeAndFirstDateIsNotNullOrderByFirstDateDesc(String lineCode);
    long countByRecipeProjectId(Long recipeProjectId);
}
