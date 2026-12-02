package com.evcharging.charger.repository;

import com.evcharging.charger.domain.ChargingSession;
import com.evcharging.charger.domain.ChargingStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChargingSessionRepository extends JpaRepository<ChargingSession, Integer> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ChargingSession s where s.sessionId = :id")
    Optional<ChargingSession> findByIdForUpdate(@Param("id") Integer id);

    boolean existsByReservationId(Integer reservationId);

    Optional<ChargingSession> findFirstByChargerIdAndChargingStatusIn(Integer chargerId, Collection<ChargingStatus> statuses);

    Optional<ChargingSession> findFirstByUserIdAndChargingStatusInOrderBySessionIdDesc(
            Integer userId, Collection<ChargingStatus> statuses);

    List<ChargingSession> findTop30ByUserIdOrderBySessionIdDesc(Integer userId);

    List<ChargingSession> findTop50ByOrderBySessionIdDesc();

    @Query("select s.sessionId from ChargingSession s where s.chargingStatus = :status")
    List<Integer> findIdsByStatus(@Param("status") ChargingStatus status);
}
