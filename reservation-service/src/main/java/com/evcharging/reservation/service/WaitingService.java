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
import java.time.Duration;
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
    private final BookingRules rules;

    public WaitingService(UserRepository users, ReservationRepository reservations, WaitingRepository waitings,
                          ChargerClient chargerClient, SlotPolicy slots, TxRunner tx,
                          @Value("${app.max-daily-reservations}") int maxDaily, Notifier notifier,
                          @Value("${app.no-show-grace-seconds}") long noShowGraceSeconds, BookingRules rules) {
        this.users = users;
        this.reservations = reservations;
        this.waitings = waitings;
        this.chargerClient = chargerClient;
        this.slots = slots;
        this.tx = tx;
        this.maxDaily = maxDaily;
        this.notifier = notifier;
        this.noShowGraceSeconds = noShowGraceSeconds;
        this.rules = rules;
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
        ChargerClient.Charger chosen = chargerClient.requireUsable(request.chargerId());
        List<ChargerClient.Charger> group = chargerClient.stationChargers(chosen.stationId()).stream()
                .filter(c -> c.type().equals(chosen.type()) && !c.isMaintenance())
                .sorted(java.util.Comparator.comparing(ChargerClient.Charger::chargerId))
                .toList();
        try {
            Duration length = rules.duration(request.durationMinutes(), chosen.type());
            WaitingResponse saved = tx.run(() -> save(request.userId(), chosen, group, start, length));
            notifier.waitingRegistered(saved);
            return saved;
        } catch (DataIntegrityViolationException e) {
            throw conflict("WAITING_ALREADY_EXISTS", "이미 대기 신청한 시간입니다.");
        }
    }

    /**
     * 같은 충전소의 같은 종류 충전기가 그 시간에 모두 찼을 때만 대기할 수 있다.
     * 그 칸들을 모두 잠가서, 동시에 취소가 일어나도 대기와 자동 배정이 꼬이지 않게 한다.
     */
    private WaitingResponse save(Integer userId, ChargerClient.Charger chosen, List<ChargerClient.Charger> group,
                                 Instant start, Duration length) {
        users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
        if (!slots.isBookable(start)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESERVATION_TIME",
                    "오늘의 예약 가능한 시간이 아닙니다.");
        }
        for (ChargerClient.Charger c : group) {
            Optional<Integer> owner = waitings.lockSlotOwner(c.chargerId(), start);
            if (owner.isEmpty()) {
                throw conflict("SLOT_AVAILABLE_ELSEWHERE",
                        "같은 시간에 " + c.name() + " 충전기가 비어 있어요. 대기하지 말고 바로 예약하세요.");
            }
            if (owner.get().equals(userId)) {
                throw conflict("RESERVATION_CONFLICT", "같은 시간에 내 예약이 있습니다.");
            }
        }
        Instant end = start.plus(length);
        if (reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, start, end)) {
            throw conflict("RESERVATION_CONFLICT", "같은 시간에 내 예약이 있습니다.");
        }
        rules.requireDailyQuota(userId, chosen.type(), length.toMinutes(), true);
        return toResponse(waitings.saveAndFlush(
                new Waiting(userId, chosen.chargerId(), chosen.stationId(), chosen.type(), start, end)));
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
     * 취소·미방문으로 비워진 시간(start~end)에, 같은 충전소·같은 종류를 기다리던 사람을 순서대로 배정한다.
     * 칸을 비운 트랜잭션 안에서 호출해야 한다. 기다린 시간이 충전기에서 통째로 비어 있어야 배정하고,
     * 하루 횟수·시간을 다 썼거나 같은 시간에 예약이 있는 사람은 건너뛴다.
     */
    public List<WaitingResponse> assignNext(Integer chargerId, Instant start, Instant end) {
        List<WaitingResponse> assigned = new java.util.ArrayList<>();
        ChargerClient.Charger freed = chargerClient.fixedInfo(chargerId);
        for (Waiting w : waitings.findQueueForUpdate(freed.stationId(), freed.type(), start, end)) {
            // 배정받은 사람이 도착할 시간(미방문 유예 시간)도 남지 않았으면 배정하지 않는다
            if (!w.getEndTime().isAfter(slots.now().plusSeconds(noShowGraceSeconds))) {
                continue;
            }
            Integer userId = w.getUserId();
            users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
            long minutes = Duration.between(w.getStartTime(), w.getEndTime()).toMinutes();
            boolean busy = !reservations.findChargerOverlaps(chargerId, ReservationStatus.ACTIVE,
                    w.getStartTime(), w.getEndTime()).isEmpty();
            boolean quotaOk;
            try {
                rules.requireDailyQuota(userId, freed.type(), minutes, true);
                quotaOk = true;
            } catch (ApiException e) {
                quotaOk = false;
            }
            if (busy || !quotaOk
                    || reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, w.getStartTime(), w.getEndTime())) {
                continue;
            }
            Reservation saved = reservations.saveAndFlush(new Reservation(userId, chargerId, freed.type(), w.getStartTime(), w.getEndTime()));
            rules.occupy(saved);
            w.assign(saved.getReservationId(), chargerId, slots.now());
            waitings.saveAndFlush(w);
            log.info("대기 자동 배정 waitingId={} reservationId={}", w.getWaitingId(), saved.getReservationId());
            assigned.add(WaitingResponse.of(w, null));
        }
        return assigned;
    }

    @Scheduled(fixedDelay = 10_000)
    public void expireOld() {
        tx.run(() -> waitings.expire(slots.now()));
    }

    private WaitingResponse toResponse(Waiting w) {
        Integer position = w.getWaitingStatus() != WaitingStatus.WAITING ? null
                : (int) waitings.countByStationIdAndChargerTypeAndStartTimeAndWaitingStatusAndWaitingIdLessThanEqual(
                        w.getStationId(), w.getChargerType(), w.getStartTime(), WaitingStatus.WAITING, w.getWaitingId());
        return WaitingResponse.of(w, position);
    }

    private ApiException userNotFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "사용자를 찾을 수 없습니다.");
    }

    private ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
