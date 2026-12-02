package com.evcharging.reservation.service;

import com.evcharging.reservation.client.ChargerClient;
import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.domain.Waiting;
import com.evcharging.reservation.domain.WaitingStatus;
import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.ReservationRepository;
import com.evcharging.reservation.repository.UserRepository;
import com.evcharging.reservation.repository.WaitingRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class ReservationService {
    private final UserRepository users;
    private final ReservationRepository reservations;
    private final ChargerClient chargerClient;
    private final SlotPolicy slots;
    private final TxRunner tx;
    private final WaitingRepository waitings;
    private final WaitingService waitingService;
    private final Notifier notifier;
    private final int maxDaily;

    public ReservationService(UserRepository users, ReservationRepository reservations, ChargerClient chargerClient,
                              SlotPolicy slots, TxRunner tx,
                              WaitingRepository waitings, WaitingService waitingService, Notifier notifier,
                              @Value("${app.max-daily-reservations}") int maxDaily) {
        this.users = users;
        this.reservations = reservations;
        this.chargerClient = chargerClient;
        this.slots = slots;
        this.tx = tx;
        this.waitings = waitings;
        this.waitingService = waitingService;
        this.notifier = notifier;
        this.maxDaily = maxDaily;
    }

    public QuotaResponse getQuota(Integer userId) {
        requireUser(userId);
        int count = (int) reservations.countDaily(userId, slots.dayStart(), slots.dayEnd());
        return new QuotaResponse(userId, maxDaily, count, Math.max(0, maxDaily - count));
    }

    public List<ReservationResponse> getUserReservations(Integer userId) {
        requireUser(userId);
        return reservations.findByUserIdOrderByReservationIdDesc(userId).stream()
                .map(ReservationResponse::of).toList();
    }

    public List<SlotResponse> getAvailability(Integer chargerId, Integer userId) {
        chargerClient.requireUsable(chargerId);
        List<Reservation> active = reservations.findChargerOverlaps(
                chargerId, ReservationStatus.ACTIVE, slots.now(), slots.dayEnd());
        List<Waiting> queue = waitings.findByChargerIdAndWaitingStatusAndStartTimeGreaterThanEqual(
                chargerId, WaitingStatus.WAITING, slots.now());
        return slots.bookableStarts().stream().map(start -> {
            Instant end = slots.endOf(start);
            String status = active.stream()
                    .filter(r -> r.getStartTime().isBefore(end) && r.getEndTime().isAfter(start))
                    .findFirst()
                    .map(r -> r.getUserId().equals(userId) ? "MINE" : "RESERVED")
                    .orElse("AVAILABLE");
            List<Waiting> waiting = queue.stream().filter(w -> w.getStartTime().equals(start)).toList();
            return new SlotResponse(SlotPolicy.kst(start), SlotPolicy.kst(end), status, waiting.size(),
                    waiting.stream().anyMatch(w -> w.getUserId().equals(userId)));
        }).toList();
    }

    public ReservationResponse create(ReservationRequest request) {
        if (request.userId() == null || request.chargerId() == null || request.startTime() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT",
                    "사용자, 충전기, 시작 시간을 입력하세요.");
        }
        Instant start = request.startTime().toInstant();
        requireBookable(start);
        // 다른 서비스 호출은 DB 잠금을 잡기 전에 끝낸다.
        chargerClient.requireUsable(request.chargerId());
        try {
            ReservationResponse saved = tx.run(() -> save(request.userId(), request.chargerId(), start));
            notifier.reservationConfirmed(saved);
            return saved;
        } catch (DataIntegrityViolationException e) {
            throw conflict("이미 예약된 시간대입니다.");
        }
    }

    private ReservationResponse save(Integer userId, Integer chargerId, Instant start) {
        users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
        requireBookable(start);
        Instant end = slots.endOf(start);
        if (!reservations.findChargerOverlaps(chargerId, ReservationStatus.ACTIVE, start, end).isEmpty()) {
            throw conflict("이미 예약된 시간대입니다.");
        }
        if (reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, start, end)) {
            throw conflict("같은 시간에 다른 예약이 있습니다.");
        }
        if (reservations.countDaily(userId, slots.dayStart(), slots.dayEnd()) >= maxDaily) {
            throw new ApiException(HttpStatus.CONFLICT, "RESERVATION_LIMIT_EXCEEDED",
                    "하루 예약 가능 횟수(" + maxDaily + "회)를 모두 사용했습니다.");
        }
        Reservation saved = reservations.saveAndFlush(new Reservation(userId, chargerId, start, end));
        reservations.occupySlot(saved.getReservationId());
        waitings.cancelOwn(userId, chargerId, start);
        return ReservationResponse.of(saved);
    }

    public ReservationResponse cancel(Integer reservationId, Integer userId) {
        return cancel(reservationId, r -> r.getUserId().equals(userId), false);
    }

    /** 관리자 취소: 시작 전이든 방문 확인 후든, 충전을 시작하기 전이면 취소할 수 있다. */
    public ReservationResponse cancelByAdmin(Integer reservationId) {
        return cancel(reservationId, r -> true, true);
    }

    private ReservationResponse cancel(Integer reservationId, Predicate<Reservation> visible, boolean byAdmin) {
        Cancelled result = tx.run(() -> {
            Reservation r = reservations.findByIdForUpdate(reservationId)
                    .filter(visible)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND",
                            "예약을 찾을 수 없습니다."));
            ReservationStatus status = r.getReservationStatus();
            boolean allowed = byAdmin
                    ? (status == ReservationStatus.CONFIRMED || status == ReservationStatus.CHECKED_IN)
                      && r.getEndTime().isAfter(slots.now())
                    : status == ReservationStatus.CONFIRMED && r.getStartTime().isAfter(slots.now());
            if (!allowed) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_RESERVATION_STATUS", byAdmin
                        ? "충전을 시작하기 전인 예약만 취소할 수 있습니다."
                        : "시작 전인 확정 예약만 취소할 수 있습니다.");
            }
            r.cancel(slots.now());
            reservations.saveAndFlush(r);
            reservations.releaseSlot(reservationId);
            Optional<WaitingResponse> assigned =
                    waitingService.assignNext(r.getChargerId(), r.getStartTime(), r.getEndTime());
            return new Cancelled(ReservationResponse.of(r), assigned);
        });
        if (byAdmin) {
            notifier.reservationCancelledByAdmin(result.reservation());
        } else {
            notifier.reservationCancelled(result.reservation());
        }
        result.assigned().ifPresent(notifier::waitingAssigned);
        return result.reservation();
    }

    private record Cancelled(ReservationResponse reservation, Optional<WaitingResponse> assigned) {
    }

    private void requireBookable(Instant start) {
        if (!slots.isBookable(start)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESERVATION_TIME",
                    "오늘의 예약 가능한 시간이 아닙니다.");
        }
    }

    private void requireUser(Integer userId) {
        if (!users.existsById(userId)) {
            throw userNotFound();
        }
    }

    private ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "사용자를 찾을 수 없습니다.");
    }

    private ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "RESERVATION_CONFLICT", message);
    }
}
