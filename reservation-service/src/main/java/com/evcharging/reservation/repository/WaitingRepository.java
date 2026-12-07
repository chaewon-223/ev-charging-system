package com.evcharging.reservation.repository;

import com.evcharging.reservation.domain.Waiting;
import com.evcharging.reservation.domain.WaitingStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WaitingRepository extends JpaRepository<Waiting, Integer> {
    List<Waiting> findByUserIdOrderByWaitingIdDesc(Integer userId);

    List<Waiting> findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTimeAscWaitingIdAsc(
            Instant from, Instant to);

    long countByWaitingStatus(WaitingStatus status);

    List<Waiting> findByStationIdAndChargerTypeAndWaitingStatusAndStartTimeGreaterThanEqual(
            Integer stationId, String chargerType, WaitingStatus status, Instant from);

    /** 먼저 신청한 순서 = waiting_id 순서 */
    long countByStationIdAndChargerTypeAndStartTimeAndWaitingStatusAndWaitingIdLessThanEqual(
            Integer stationId, String chargerType, Instant startTime, WaitingStatus status, Integer waitingId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Waiting w where w.waitingId = :id")
    Optional<Waiting> findByIdForUpdate(@Param("id") Integer id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select w from Waiting w
            where w.stationId = :stationId and w.chargerType = :type
              and w.startTime >= :from and w.startTime < :to
              and w.waitingStatus = com.evcharging.reservation.domain.WaitingStatus.WAITING
            order by w.startTime, w.waitingId
            """)
    List<Waiting> findQueueForUpdate(@Param("stationId") Integer stationId, @Param("type") String type,
                                     @Param("from") Instant from, @Param("to") Instant to);

    /** 예약된 칸을 잠그고 예약자를 읽는다. 취소·자동 배정과 동시에 처리되지 않게 한다. */
    @Query(value = """
            select user_id from reservation_slots
            where charger_id = :chargerId and start_time = :start for update
            """, nativeQuery = true)
    Optional<Integer> lockSlotOwner(@Param("chargerId") Integer chargerId, @Param("start") Instant start);

    @Modifying
    @Query("""
            update Waiting w set w.waitingStatus = com.evcharging.reservation.domain.WaitingStatus.CANCELLED
            where w.userId = :userId and w.stationId = :stationId and w.chargerType = :type and w.startTime = :start
              and w.waitingStatus = com.evcharging.reservation.domain.WaitingStatus.WAITING
            """)
    void cancelOwn(@Param("userId") Integer userId, @Param("stationId") Integer stationId,
                   @Param("type") String type, @Param("start") Instant start);

    @Modifying
    @Query("""
            update Waiting w set w.waitingStatus = com.evcharging.reservation.domain.WaitingStatus.EXPIRED
            where w.waitingStatus = com.evcharging.reservation.domain.WaitingStatus.WAITING and w.endTime <= :now
            """)
    int expire(@Param("now") Instant now);
}
