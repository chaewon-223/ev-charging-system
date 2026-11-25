package com.evcharging.reservation.service;

import com.evcharging.reservation.client.ChargerClient;
import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.ReservationRepository;
import com.evcharging.reservation.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ReservationService {
    private final UserRepository users;
    private final ReservationRepository reservations;
    private final ChargerClient chargerClient;
    private final SlotPolicy slots;
    private final TransactionTemplate tx;
    private final int maxDaily;

    public ReservationService(UserRepository users, ReservationRepository reservations, ChargerClient chargerClient,
                              SlotPolicy slots, TransactionTemplate tx,
                              @Value("${app.max-daily-reservations}") int maxDaily) {
        this.users = users;
        this.reservations = reservations;
        this.chargerClient = chargerClient;
        this.slots = slots;
        this.tx = tx;
        this.maxDaily = maxDaily;
    }

    public List<UserResponse> getUsers() {
        return users.findAllByOrderByUserIdAsc().stream().map(UserResponse::of).toList();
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
        return slots.bookableStarts().stream().map(start -> {
            Instant end = slots.endOf(start);
            String status = active.stream()
                    .filter(r -> r.getStartTime().isBefore(end) && r.getEndTime().isAfter(start))
                    .findFirst()
                    .map(r -> r.getUserId().equals(userId) ? "MINE" : "RESERVED")
                    .orElse("AVAILABLE");
            return new SlotResponse(SlotPolicy.kst(start), SlotPolicy.kst(end), status);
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
            return tx.execute(status -> save(request.userId(), request.chargerId(), start));
        } catch (DataIntegrityViolationException | ConcurrencyFailureException e) {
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
        return ReservationResponse.of(saved);
    }

    public ReservationResponse cancel(Integer reservationId, Integer userId) {
        return tx.execute(status -> {
            Reservation r = reservations.findByIdForUpdate(reservationId)
                    .filter(found -> found.getUserId().equals(userId))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND",
                            "예약을 찾을 수 없습니다."));
            if (r.getReservationStatus() != ReservationStatus.CONFIRMED || !r.getStartTime().isAfter(slots.now())) {
                throw new ApiException(HttpStatus.CONFLICT, "INVALID_RESERVATION_STATUS",
                        "시작 전인 확정 예약만 취소할 수 있습니다.");
            }
            r.cancel(slots.now());
            reservations.saveAndFlush(r);
            reservations.releaseSlot(reservationId);
            return ReservationResponse.of(r);
        });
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
