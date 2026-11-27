package com.factory.mes.repository;

import com.factory.mes.entity.MesFeedingLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MesFeedingLogRepository extends JpaRepository<MesFeedingLog, Long> {
    List<MesFeedingLog> findTop40ByOrderByIdDesc();
}
