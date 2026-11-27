package com.factory.mes.repository;

import com.factory.mes.entity.MesSpecSyncMaterial;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesSpecSyncMaterialRepository extends JpaRepository<MesSpecSyncMaterial, Long> {
    List<MesSpecSyncMaterial> findBySpecificationNumberOrderByProcessNumberAscIdAsc(String specificationNumber);
}
