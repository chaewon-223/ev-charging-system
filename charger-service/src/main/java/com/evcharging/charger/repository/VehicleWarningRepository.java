package com.evcharging.charger.repository;

import com.evcharging.charger.domain.VehicleWarning;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface VehicleWarningRepository extends JpaRepository<VehicleWarning, Integer> {
    boolean existsBySessionId(Integer sessionId);

    List<VehicleWarning> findBySessionIdIn(Collection<Integer> sessionIds);

    List<VehicleWarning> findTop50ByOrderByWarningIdDesc();
}
