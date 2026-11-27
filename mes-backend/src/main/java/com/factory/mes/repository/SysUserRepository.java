package com.factory.mes.repository;

import com.factory.mes.entity.SysUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SysUserRepository extends JpaRepository<SysUser, Long> {
    Optional<SysUser> findByEmpNo(String empNo);
    Optional<SysUser> findByBadgeCode(String badgeCode);
    List<SysUser> findAllByOrderByIdAsc();
}
