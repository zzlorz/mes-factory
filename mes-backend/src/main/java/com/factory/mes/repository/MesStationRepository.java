package com.factory.mes.repository;

import com.factory.mes.entity.MesStation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MesStationRepository extends JpaRepository<MesStation, Long> {
    Optional<MesStation> findByStationCode(String stationCode);
    List<MesStation> findByLineCodeOrderByPosXAsc(String lineCode);
    List<MesStation> findAllByOrderByLineCodeAscPosXAsc();
}
