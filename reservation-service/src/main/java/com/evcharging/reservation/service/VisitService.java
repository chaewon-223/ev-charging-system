package com.evcharging.reservation.service;

import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.dto.ActiveReservationResponse;
import com.evcharging.reservation.dto.ReservationResponse;
import com.evcharging.reservation.dto.WaitingResponse;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.ReservationRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 방문 확인과 미방문 처리, 충전 서비스가 부르는 예약 상태 변경.
 * CONFIRMED → CHECKED_IN → IN_PROGRESS → COMPLETED,  CONFIRMED → NO_SHOW
 */
@Service
public class VisitService {
    private static final Logger log = LoggerFactory.getLogger(VisitService.class);

    private final ReservationRepository reservations;
    private final WaitingService waitingService;
    private final SlotPolicy slots;
    private final TxRunner tx;
    private final Notifier notifier;
    private final com.evcharging.reservation.client.ChargerClient chargerClient;
    private final Duration checkInEarly;
    private final Duration noShowGrace;

    public VisitService(ReservationRepository reservations, WaitingService waitingService, SlotPolicy slots,
                        TxRunner tx, Notifier notifier, com.evcharging.reservation.client.ChargerClient chargerClient,
                        @Value("${app.check-in-early-seconds}") long checkInEarlySeconds,
                        @Value("${app.no-show-grace-seconds}") long noShowGraceSeconds) {
        this.reservations = reservations;
        this.waitingService = waitingService;
        this.slots = slots;
        this.tx = tx;
        this.notifier = notifier;
        this.chargerClient = chargerClient;
        this.checkInEarly = Duration.ofSeconds(checkInEarlySeconds);
        this.noShowGrace = Duration.ofSeconds(noShowGraceSeconds);
    }

    /** 손님 충전 화면: 지금 처리할 예약 (없으면 null) */
    public ActiveReservationResponse active(Integer userId) {
        List<Reservation> open = reservations.findOpen(userId, ReservationStatus.ACTIVE, slots.now());
        if (open.isEmpty()) {
            return null;
        }
        // 이미 방문했거나 충전 중인 예약이 있으면 그것부터
        Reservation r = open.stream().filter(x -> x.getReservationStatus() != ReservationStatus.CONFIRMED)
                .findFirst().orElse(open.get(0));
        return new ActiveReservationResponse(ReservationResponse.of(r),
                SlotPolicy.kst(r.getStartTime().minus(checkInEarly)), SlotPolicy.kst(r.noShowAt(noShowGrace)));
    }

    public ReservationResponse checkIn(Integer reservationId, Integer userId) {
        return tx.run(() -> {
            Reservation r = lockOwn(reservationId, userId);
            Instant now = slots.now();
            if (r.getReservationStatus() != ReservationStatus.CONFIRMED) {
                throw conflict("INVALID_RESERVATION_STATUS", "확정된 예약만 방문 확인할 수 있습니다.");
            }
            if (now.isBefore(r.getStartTime().minus(checkInEarly))) {
                throw conflict("CHECK_IN_TOO_EARLY",
                        "예약 시작 " + minutes(checkInEarly) + " 전부터 방문 확인할 수 있습니다.");
            }
            if (!now.isBefore(r.noShowAt(noShowGrace))) {
                throw conflict("CHECK_IN_EXPIRED", "방문 확인 시간이 지났습니다.");
            }
            r.checkIn(now);
            return ReservationResponse.of(reservations.saveAndFlush(r));
        });
    }

    /** 5초마다: 방문 확인 없이 유예 시간이 지난 예약은 미방문, 방문만 하고 끝난 예약은 이용 완료 */
    @Scheduled(fixedDelay = 5_000)
    public void sweep() {
        Instant now = slots.now();
        for (Integer id : reservations.findIdsStartedBefore(ReservationStatus.CONFIRMED, now.minus(noShowGrace))) {
            try {
                // 앞 차가 아직 충전기에 있으면 내 잘못이 아니니 미방문 시계를 멈춘다
                Reservation r = reservations.findById(id).orElse(null);
                if (r != null && chargerOccupied(r.getChargerId())) {
                    tx.run(() -> {
                        reservations.findByIdForUpdate(id)
                                .filter(x -> x.getReservationStatus() == ReservationStatus.CONFIRMED)
                                .ifPresent(x -> {
                                    x.holdNoShow(slots.now());
                                    reservations.saveAndFlush(x);
                                });
                        return null;
                    });
                    continue;
                }
                markNoShow(id);
            } catch (RuntimeException e) {
                log.warn("미방문 처리 실패 reservationId={}: {}", id, e.getMessage());
            }
        }
        for (Integer id : reservations.findIdsEndedBefore(ReservationStatus.CHECKED_IN, now)) {
            tx.run(() -> {
                reservations.findByIdForUpdate(id)
                        .filter(r -> r.getReservationStatus() == ReservationStatus.CHECKED_IN)
                        .ifPresent(r -> reservations.saveAndFlush(changed(r, ReservationStatus.COMPLETED)));
                return null;
            });
        }
    }

    private void markNoShow(Integer id) {
        NoShow result = tx.run(() -> {
            Reservation r = reservations.findByIdForUpdate(id).orElse(null);
            if (r == null || r.getReservationStatus() != ReservationStatus.CONFIRMED
                    || r.noShowAt(noShowGrace).isAfter(slots.now())) {
                return null;
            }
            r.changeStatus(ReservationStatus.NO_SHOW);
            reservations.saveAndFlush(r);
            reservations.releaseSlot(id);
            List<WaitingResponse> assigned =
                    waitingService.assignNext(r.getChargerId(), r.getStartTime(), r.getEndTime());
            log.info("미방문 처리 reservationId={} 자동 배정={}건", id, assigned.size());
            return new NoShow(ReservationResponse.of(r), assigned);
        });
        if (result != null) {
            notifier.noShowCancelled(result.reservation());
            result.assigned().forEach(notifier::waitingAssigned);
        }
    }

    // ---- 충전 서비스가 부르는 상태 변경 ----

    public ReservationResponse get(Integer reservationId) {
        return reservations.findById(reservationId).map(ReservationResponse::of).orElseThrow(this::notFound);
    }

    /** 방문 확인한 예약만 충전을 시작할 수 있다. */
    public ReservationResponse startCharging(Integer reservationId, Integer userId) {
        return tx.run(() -> {
            Reservation r = lockOwn(reservationId, userId);
            if (r.getReservationStatus() != ReservationStatus.CHECKED_IN) {
                throw conflict("INVALID_RESERVATION_STATUS", "방문 확인 후 충전을 시작할 수 있습니다.");
            }
            if (slots.now().isBefore(r.getStartTime())) {
                // 방문 확인은 미리 할 수 있지만 충전은 내 예약 시간부터 (앞 시간 예약자 보호)
                throw conflict("CHARGING_TOO_EARLY", "예약 시작 시각부터 충전할 수 있습니다.");
            }
            if (!r.getEndTime().isAfter(slots.now())) {
                throw conflict("INVALID_RESERVATION_STATUS", "예약 시간이 끝났습니다.");
            }
            return ReservationResponse.of(reservations.saveAndFlush(changed(r, ReservationStatus.IN_PROGRESS)));
        });
    }

    /** 충전 시작이 실패했을 때 되돌린다 (보상 처리). */
    public ReservationResponse cancelCharging(Integer reservationId) {
        return tx.run(() -> {
            Reservation r = reservations.findByIdForUpdate(reservationId).orElseThrow(this::notFound);
            if (r.getReservationStatus() == ReservationStatus.IN_PROGRESS) {
                reservations.saveAndFlush(changed(r, ReservationStatus.CHECKED_IN));
            }
            return ReservationResponse.of(r);
        });
    }

    /** 차량 이동까지 끝나면 이용 완료. 여러 번 불러도 같다. */
    public ReservationResponse finish(Integer reservationId) {
        return tx.run(() -> {
            Reservation r = reservations.findByIdForUpdate(reservationId).orElseThrow(this::notFound);
            if (r.getReservationStatus() == ReservationStatus.IN_PROGRESS) {
                reservations.saveAndFlush(changed(r, ReservationStatus.COMPLETED));
            }
            return ReservationResponse.of(r);
        });
    }

    private Reservation lockOwn(Integer reservationId, Integer userId) {
        return reservations.findByIdForUpdate(reservationId)
                .filter(r -> r.getUserId().equals(userId))
                .orElseThrow(this::notFound);
    }

    private static Reservation changed(Reservation r, ReservationStatus status) {
        r.changeStatus(status);
        return r;
    }

    private static String minutes(Duration d) {
        return d.toSeconds() % 60 == 0 ? d.toMinutes() + "분" : d.toSeconds() + "초";
    }

    private ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND", "예약을 찾을 수 없습니다.");
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    /** 충전 중·이동 대기·미이동이면 앞 차가 아직 있는 것. 확인할 수 없으면 비어 있다고 본다. */
    private boolean chargerOccupied(Integer chargerId) {
        try {
            String status = chargerClient.get(chargerId).status();
            return "CHARGING".equals(status) || "COMPLETED".equals(status) || "OVERSTAYED".equals(status);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private record NoShow(ReservationResponse reservation, List<WaitingResponse> assigned) {
    }
}
