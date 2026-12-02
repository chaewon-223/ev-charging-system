package com.evcharging.charger.repository;

import com.evcharging.charger.domain.Charger;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ChargerRepository extends JpaRepository<Charger, Integer> {
    List<Charger> findByStationIdOrderByChargerIdAsc(Integer stationId);

    /** 같은 충전기에서 두 대가 동시에 충전을 시작하지 못하게 잠근다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Charger c where c.chargerId = :id")
    Optional<Charger> findByIdForUpdate(@Param("id") Integer id);
}
