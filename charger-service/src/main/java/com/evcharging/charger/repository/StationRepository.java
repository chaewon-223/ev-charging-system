package com.evcharging.charger.repository;

import com.evcharging.charger.domain.Station;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StationRepository extends JpaRepository<Station, Integer> {
    List<Station> findAllByOrderByStationIdAsc();
}
