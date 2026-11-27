package com.factory.mes.repository;

import com.factory.mes.entity.MesFeedingHopper;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MesFeedingHopperRepository extends JpaRepository<MesFeedingHopper, Long> {
    Optional<MesFeedingHopper> findByHopperCode(String hopperCode);
    List<MesFeedingHopper> findAllByOrderByLineCodeAscStationCodeAscHopperCodeAsc();
}
