package com.evcharging.charger.repository;

import com.evcharging.charger.domain.Charger;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChargerRepository extends JpaRepository<Charger, Integer> {
    List<Charger> findByStationIdOrderByChargerIdAsc(Integer stationId);
}
