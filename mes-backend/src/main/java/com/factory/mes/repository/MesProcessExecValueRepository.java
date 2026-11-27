package com.factory.mes.repository;

import com.factory.mes.entity.MesProcessExecValue;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesProcessExecValueRepository extends JpaRepository<MesProcessExecValue, Long> {
    List<MesProcessExecValue> findByHeaderIdOrderByIdAsc(Long headerId);
}
