package com.factory.mes.repository;

import com.factory.mes.entity.MesReworkTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MesReworkTicketRepository extends JpaRepository<MesReworkTicket, Long> {
    List<MesReworkTicket> findTop50ByOrderByIdDesc();
    Optional<MesReworkTicket> findFirstBySnAndTicketStatusOrderByIdDesc(String sn, String status);
}
