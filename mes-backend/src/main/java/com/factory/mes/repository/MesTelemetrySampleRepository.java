package com.factory.mes.repository;

import com.factory.mes.entity.MesTelemetrySample;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesTelemetrySampleRepository extends JpaRepository<MesTelemetrySample, Long> {
    List<MesTelemetrySample> findTop100ByStationCodeOrderByIdDesc(String stationCode);
}
