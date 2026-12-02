package com.evcharging.reservation.service;

import com.evcharging.reservation.client.ChargerClient;
import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.domain.Waiting;
import com.evcharging.reservation.domain.WaitingStatus;
import com.evcharging.reservation.dto.ReservationRequest;
import com.evcharging.reservation.dto.WaitingResponse;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.ReservationRepository;
import com.evcharging.reservation.repository.UserRepository;
import com.evcharging.reservation.repository.WaitingRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

@Service
public class WaitingService {
    private static final Logger log = LoggerFactory.getLogger(WaitingService.class);

    private final UserRepository users;
    private final ReservationRepository reservations;
    private final WaitingRepository waitings;
    private final ChargerClient chargerClient;
    private final SlotPolicy slots;
    private final TxRunner tx;
    private final int maxDaily;
    private final Notifier notifier;
    private final long noShowGraceSeconds;

    public WaitingService(UserRepository users, ReservationRepository reservations, WaitingRepository waitings,
                          ChargerClient chargerClient, SlotPolicy slots, TxRunner tx,
                          @Value("${app.max-daily-reservations}") int maxDaily, Notifier notifier,
                          @Value("${app.no-show-grace-seconds}") long noShowGraceSeconds) {
        this.users = users;
        this.reservations = reservations;
        this.waitings = waitings;
        this.chargerClient = chargerClient;
        this.slots = slots;
        this.tx = tx;
        this.maxDaily = maxDaily;
        this.notifier = notifier;
        this.noShowGraceSeconds = noShowGraceSeconds;
    }

    public List<WaitingResponse> getUserWaitings(Integer userId) {
        if (!users.existsById(userId)) {
            throw userNotFound();
        }
        return waitings.findByUserIdOrderByWaitingIdDesc(userId).stream().map(this::toResponse).toList();
    }

    public WaitingResponse register(ReservationRequest request) {
        if (request.userId() == null || request.chargerId() == null || request.startTime() == null) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT",
                    "사용자, 충전기, 시작 시간을 입력하세요.");
        }
        Instant start = request.startTime().toInstant();
        chargerClient.requireUsable(request.chargerId());
        try {
            WaitingResponse saved = tx.run(() -> save(request.userId(), request.chargerId(), start));
            notifier.waitingRegistered(saved);
            return saved;
        } catch (DataIntegrityViolationException e) {
            throw conflict("WAITING_ALREADY_EXISTS", "이미 대기 신청한 시간입니다.");
        }
    }

    private WaitingResponse save(Integer userId, Integer chargerId, Instant start) {
        users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
        if (!slots.isBookable(start)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESERVATION_TIME",
                    "오늘의 예약 가능한 시간이 아닙니다.");
        }
        Integer owner = waitings.lockSlotOwner(chargerId, start).orElseThrow(() ->
                conflict("SLOT_NOT_RESERVED", "대기할 예약이 없습니다. 시간을 다시 확인하세요."));
        Instant end = slots.endOf(start);
        if (owner.equals(userId) || reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, start, end)) {
            throw conflict("RESERVATION_CONFLICT", "같은 시간에 내 예약이 있습니다.");
        }
        if (reservations.countDaily(userId, slots.dayStart(), slots.dayEnd()) >= maxDaily) {
            throw conflict("RESERVATION_LIMIT_EXCEEDED",
                    "하루 예약 가능 횟수(" + maxDaily + "회)를 모두 사용했습니다.");
        }
        return toResponse(waitings.saveAndFlush(new Waiting(userId, chargerId, start, end)));
    }

    public WaitingResponse cancel(Integer waitingId, Integer userId) {
        return tx.run(() -> {
            Waiting w = waitings.findByIdForUpdate(waitingId)
                    .filter(found -> found.getUserId().equals(userId))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "WAITING_NOT_FOUND",
                            "대기 신청을 찾을 수 없습니다."));
            if (w.getWaitingStatus() != WaitingStatus.WAITING) {
                throw conflict("INVALID_WAITING_STATUS", "대기 중인 신청만 취소할 수 있습니다.");
            }
            w.cancel();
            return toResponse(waitings.saveAndFlush(w));
        });
    }

    /**
     * 빈 칸을 대기 1순위부터 확인해 배정한다. 칸을 비운 트랜잭션 안에서 호출해야 한다.
     * 하루 횟수를 다 썼거나 같은 시간에 예약이 있는 사람은 건너뛴다.
     */
    public Optional<WaitingResponse> assignNext(Integer chargerId, Instant start, Instant end) {
        // 배정받은 사람이 도착할 시간(미방문 유예 시간)도 남지 않았으면 배정하지 않는다
        if (!end.isAfter(slots.now().plusSeconds(noShowGraceSeconds))) {
            return Optional.empty();
        }
        for (Waiting w : waitings.findQueueForUpdate(chargerId, start)) {
            Integer userId = w.getUserId();
            users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
            if (reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, start, end)
                    || reservations.countDaily(userId, slots.dayStart(), slots.dayEnd()) >= maxDaily) {
                continue;
            }
            Reservation saved = reservations.saveAndFlush(new Reservation(userId, chargerId, start, end));
            reservations.occupySlot(saved.getReservationId());
            w.assign(saved.getReservationId(), slots.now());
            waitings.saveAndFlush(w);
            log.info("대기 자동 배정 waitingId={} reservationId={}", w.getWaitingId(), saved.getReservationId());
            return Optional.of(WaitingResponse.of(w, null));
        }
        return Optional.empty();
    }

    @Scheduled(fixedDelay = 10_000)
    public void expireOld() {
        tx.run(() -> waitings.expire(slots.now()));
    }

    private WaitingResponse toResponse(Waiting w) {
        Integer position = w.getWaitingStatus() != WaitingStatus.WAITING ? null
                : (int) waitings.countByChargerIdAndStartTimeAndWaitingStatusAndWaitingIdLessThanEqual(
                        w.getChargerId(), w.getStartTime(), WaitingStatus.WAITING, w.getWaitingId());
        return WaitingResponse.of(w, position);
    }

    private ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "사용자를 찾을 수 없습니다.");
    }

    private ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
