package com.factory.mes.repository;

import com.factory.mes.entity.MesPassLog;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MesPassLogRepository extends JpaRepository<MesPassLog, Long> {
    Optional<MesPassLog> findByRequestId(String requestId);
    List<MesPassLog> findBySnOrderByIdDesc(String sn);
    List<MesPassLog> findTop30ByOrderByIdDesc();
}
