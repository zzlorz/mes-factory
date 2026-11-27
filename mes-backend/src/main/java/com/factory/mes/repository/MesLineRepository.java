package com.factory.mes.repository;

import com.factory.mes.entity.MesLine;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface MesLineRepository extends JpaRepository<MesLine, Long> {
    Optional<MesLine> findByLineCode(String lineCode);
}
