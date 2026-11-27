package com.factory.mes.repository;

import com.factory.mes.entity.MesDowntimeAndon;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MesDowntimeAndonRepository extends JpaRepository<MesDowntimeAndon, Long> {
    List<MesDowntimeAndon> findTop50ByOrderByIdDesc();
    List<MesDowntimeAndon> findByStationCodeAndAndonStatusNot(String stationCode, String status);
}
