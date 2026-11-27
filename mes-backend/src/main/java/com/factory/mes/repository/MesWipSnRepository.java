package com.factory.mes.repository;

import com.factory.mes.entity.MesWipSn;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface MesWipSnRepository extends JpaRepository<MesWipSn, Long> {
    Optional<MesWipSn> findBySn(String sn);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM MesWipSn w WHERE w.sn = :sn")
    Optional<MesWipSn> findBySnForUpdate(@Param("sn") String sn);

    List<MesWipSn> findByWoNoOrderByIdDesc(String woNo);

    List<MesWipSn> findTop50ByOrderByUpdatedAtDesc();
}
