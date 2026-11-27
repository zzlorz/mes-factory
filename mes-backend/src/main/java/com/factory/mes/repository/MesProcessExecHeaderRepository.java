package com.factory.mes.repository;

import com.factory.mes.entity.MesProcessExecHeader;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MesProcessExecHeaderRepository extends JpaRepository<MesProcessExecHeader, Long> {
    List<MesProcessExecHeader> findByBarcodeSleeveOrderByIdDesc(String barcodeSleeve);
    List<MesProcessExecHeader> findByBarcodeSleeveAndProcessStepNumOrderByIdDesc(String barcodeSleeve, Integer processStepNum);
    List<MesProcessExecHeader> findTop40ByOrderByIdDesc();
}
