package com.evcharging.reservation.repository;

import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReservationRepository extends JpaRepository<Reservation, Integer> {
    List<Reservation> findByUserIdOrderByReservationIdDesc(Integer userId);

    @Query("select r.reservationId from Reservation r where r.reservationStatus = :status and r.startTime <= :before")
    List<Integer> findIdsStartedBefore(@Param("status") ReservationStatus status, @Param("before") Instant before);

    @Query("select r.reservationId from Reservation r where r.reservationStatus = :status and r.endTime <= :before")
    List<Integer> findIdsEndedBefore(@Param("status") ReservationStatus status, @Param("before") Instant before);

    /** 지금 이용 중이거나 아직 끝나지 않은 내 예약 (가까운 순) */
    @Query("""
            select r from Reservation r
            where r.userId = :userId and r.reservationStatus in :statuses and r.endTime > :now
            order by r.startTime
            """)
    List<Reservation> findOpen(@Param("userId") Integer userId,
                               @Param("statuses") Collection<ReservationStatus> statuses, @Param("now") Instant now);

    List<Reservation> findByStartTimeGreaterThanEqualAndStartTimeLessThanOrderByStartTimeAscChargerIdAsc(
            Instant from, Instant to);

    List<Reservation> findTop50ByReservationStatusOrderByStartTimeDesc(ReservationStatus status);

    /** 사용자별 미방문 횟수 (패널티) */
    @Query("select r.userId, count(r) from Reservation r where r.reservationStatus = :status group by r.userId")
    List<Object[]> countByUser(@Param("status") ReservationStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r where r.reservationId = :id")
    Optional<Reservation> findByIdForUpdate(@Param("id") Integer id);

    /** 취소한 예약은 하루 횟수에서 뺀다. */
    @Query("""
            select count(r) from Reservation r
            where r.userId = :userId and r.startTime >= :from and r.startTime < :to
              and r.reservationStatus <> com.evcharging.reservation.domain.ReservationStatus.CANCELLED
            """)
    long countDaily(@Param("userId") Integer userId, @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select r from Reservation r
            where r.chargerId = :chargerId and r.reservationStatus in :statuses
              and r.startTime < :to and r.endTime > :from
            """)
    List<Reservation> findChargerOverlaps(@Param("chargerId") Integer chargerId,
            @Param("statuses") Collection<ReservationStatus> statuses,
            @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select r from Reservation r
            where r.chargerId in :chargerIds and r.reservationStatus in :statuses
              and r.startTime < :to and r.endTime > :from
            """)
    List<Reservation> findOverlapsForChargers(@Param("chargerIds") Collection<Integer> chargerIds,
            @Param("statuses") Collection<ReservationStatus> statuses,
            @Param("from") Instant from, @Param("to") Instant to);

    @Query("""
            select count(r) > 0 from Reservation r
            where r.userId = :userId and r.reservationStatus in :statuses
              and r.startTime < :to and r.endTime > :from
            """)
    boolean existsUserOverlap(@Param("userId") Integer userId,
            @Param("statuses") Collection<ReservationStatus> statuses,
            @Param("from") Instant from, @Param("to") Instant to);

    /** 같은 충전기·시간이 이미 있으면 DB 제약조건 오류가 난다. */
    @Modifying
    @Query(value = """
            insert into reservation_slots (charger_id, start_time, reservation_id, user_id)
            select charger_id, start_time, reservation_id, user_id
            from reservations where reservation_id = :id
            """, nativeQuery = true)
    void occupySlot(@Param("id") Integer id);

    @Modifying
    @Query(value = "delete from reservation_slots where reservation_id = :id", nativeQuery = true)
    void releaseSlot(@Param("id") Integer id);
}
