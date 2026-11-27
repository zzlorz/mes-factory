package com.factory.mes.repository;

import com.factory.mes.entity.MesSpecSyncParam;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesSpecSyncParamRepository extends JpaRepository<MesSpecSyncParam, Long> {
    List<MesSpecSyncParam> findBySpecificationNumberOrderByProcessNumberAscIdAsc(String specificationNumber);
}
