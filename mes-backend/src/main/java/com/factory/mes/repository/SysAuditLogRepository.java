package com.factory.mes.repository;

import com.factory.mes.entity.SysAuditLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysAuditLogRepository extends JpaRepository<SysAuditLog, Long> {
    List<SysAuditLog> findTop100ByOrderByIdDesc();
}
