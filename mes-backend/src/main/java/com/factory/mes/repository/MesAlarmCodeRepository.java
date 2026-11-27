package com.factory.mes.repository;

import com.factory.mes.entity.MesAlarmCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MesAlarmCodeRepository extends JpaRepository<MesAlarmCode, Long> {
    Optional<MesAlarmCode> findByAlarmCode(String alarmCode);
    List<MesAlarmCode> findAllByOrderByAlarmCodeAsc();
}
