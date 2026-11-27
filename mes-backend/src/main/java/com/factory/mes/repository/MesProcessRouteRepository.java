package com.factory.mes.repository;

import com.factory.mes.entity.MesProcessRoute;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

public interface MesProcessRouteRepository extends JpaRepository<MesProcessRoute, Long> {
    Optional<MesProcessRoute> findByRouteCode(String routeCode);
}
