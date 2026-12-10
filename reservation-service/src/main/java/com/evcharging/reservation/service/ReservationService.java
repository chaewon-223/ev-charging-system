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
import java.time.Duration;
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
    private final BookingRules rules;

    public ReservationService(UserRepository users, ReservationRepository reservations, ChargerClient chargerClient,
                              SlotPolicy slots, TxRunner tx,
                              WaitingRepository waitings, WaitingService waitingService, Notifier notifier,
                              @Value("${app.max-daily-reservations}") int maxDaily, BookingRules rules) {
        this.users = users;
        this.reservations = reservations;
        this.chargerClient = chargerClient;
        this.slots = slots;
        this.tx = tx;
        this.waitings = waitings;
        this.waitingService = waitingService;
        this.notifier = notifier;
        this.maxDaily = maxDaily;
        this.rules = rules;
    }

    public QuotaResponse getQuota(Integer userId) {
        requireUser(userId);
        int count = (int) reservations.countDaily(userId, slots.dayStart(), slots.dayEnd());
        long fast = rules.usedMinutes(userId, "FAST");
        long slow = rules.usedMinutes(userId, "SLOW");
        return new QuotaResponse(userId, maxDaily, count, Math.max(0, maxDaily - count),
                Math.max(0, rules.maxDailyMinutes("FAST") - fast), Math.max(0, rules.maxDailyMinutes("SLOW") - slow),
                fast, slow);
    }

    public PolicyResponse policy() {
        return rules.policy();
    }

    public List<ReservationResponse> getUserReservations(Integer userId) {
        requireUser(userId);
        return reservations.findByUserIdOrderByReservationIdDesc(userId).stream()
                .map(ReservationResponse::of).toList();
    }

    public List<SlotResponse> getAvailability(Integer chargerId, Integer userId) {
        ChargerClient.Charger chosen = chargerClient.requireUsable(chargerId);
        // 같은 충전소·같은 종류 충전기 (점검 중은 예약 불가라 빼고 본다)
        List<ChargerClient.Charger> group = chargerClient.stationChargers(chosen.stationId()).stream()
                .filter(c -> c.type().equals(chosen.type()) && !c.isMaintenance())
                .sorted(java.util.Comparator.comparing(ChargerClient.Charger::chargerId))
                .toList();
        List<Integer> ids = group.stream().map(ChargerClient.Charger::chargerId).toList();
        List<Reservation> active = reservations.findOverlapsForChargers(
                ids, ReservationStatus.ACTIVE, slots.now(), slots.dayEnd());
        List<Reservation> mine = reservations.findOpen(userId, ReservationStatus.ACTIVE, slots.now());
        List<Waiting> queue = waitings.findByStationIdAndChargerTypeAndWaitingStatusAndStartTimeGreaterThanEqual(
                chosen.stationId(), chosen.type(), WaitingStatus.WAITING, slots.now());
        return slots.bookableStarts().stream().map(start -> {
            Instant end = slots.endOf(start);
            java.util.function.Predicate<Reservation> overlaps =
                    r -> r.getStartTime().isBefore(end) && r.getEndTime().isAfter(start);
            Optional<Reservation> here = active.stream()
                    .filter(r -> r.getChargerId().equals(chargerId)).filter(overlaps).findFirst();
            String status = here.map(r -> r.getUserId().equals(userId) ? "MINE" : "RESERVED").orElse("AVAILABLE");
            ChargerClient.Charger alternative = null;
            if ("RESERVED".equals(status)) {
                alternative = group.stream()
                        .filter(c -> active.stream().noneMatch(r -> r.getChargerId().equals(c.chargerId()) && overlaps.test(r)))
                        .findFirst().orElse(null);
            }
            boolean myOther = mine.stream().anyMatch(overlaps);
            List<Waiting> waiting = queue.stream().filter(w -> w.getStartTime().equals(start)).toList();
            boolean isWaiting = waiting.stream().anyMatch(w -> w.getUserId().equals(userId));
            boolean canWait = "RESERVED".equals(status) && alternative == null && !myOther && !isWaiting;
            return new SlotResponse(SlotPolicy.kst(start), SlotPolicy.kst(end), status,
                    alternative == null ? null : alternative.chargerId(),
                    alternative == null ? null : alternative.name(),
                    canWait, waiting.size(), isWaiting, myOther);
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
        ChargerClient.Charger charger = chargerClient.requireUsable(request.chargerId());
        Duration length = rules.duration(request.durationMinutes(), charger.type());
        try {
            ReservationResponse saved = tx.run(() -> save(request.userId(), charger, start, length));
            notifier.reservationConfirmed(saved);
            return saved;
        } catch (DataIntegrityViolationException e) {
            throw conflict("이미 예약된 시간대입니다.");
        }
    }

    private ReservationResponse save(Integer userId, ChargerClient.Charger charger, Instant start, Duration length) {
        Integer chargerId = charger.chargerId();
        users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
        requireBookable(start);
        Instant end = start.plus(length);
        if (!reservations.findChargerOverlaps(chargerId, ReservationStatus.ACTIVE, start, end).isEmpty()) {
            throw conflict("이미 예약된 시간대입니다.");
        }
        if (reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, start, end)) {
            throw conflict("같은 시간에 다른 예약이 있습니다.");
        }
        rules.requireDailyQuota(userId, charger.type(), length.toMinutes(), true);
        Reservation saved = reservations.saveAndFlush(new Reservation(userId, chargerId, charger.type(), start, end));
        rules.occupy(saved);
        // 같은 시간에 걸어 둔 내 대기는 필요 없어졌으니 취소
        waitings.cancelOwn(userId, charger.stationId(), charger.type(), start);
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
            List<WaitingResponse> assigned =
                    waitingService.assignNext(r.getChargerId(), r.getStartTime(), r.getEndTime());
            return new Cancelled(ReservationResponse.of(r), assigned);
        });
        if (byAdmin) {
            notifier.reservationCancelledByAdmin(result.reservation());
        } else {
            notifier.reservationCancelled(result.reservation());
        }
        result.assigned().forEach(notifier::waitingAssigned);
        return result.reservation();
    }

    /**
     * 충전 중 연장: 바로 다음 칸이 비어 있을 때만 한 칸(기본 30분) 늘린다.
     * 종류별 최대 시간과 하루 총 이용 시간 안에서만 된다.
     */
    public ReservationResponse extend(Integer reservationId, Integer userId) {
        ReservationResponse current = reservations.findById(reservationId)
                .filter(r -> r.getUserId().equals(userId)).map(ReservationResponse::of)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND", "예약을 찾을 수 없습니다."));
        String type = chargerClient.fixedInfo(current.chargerId()).type();
        try {
            return tx.run(() -> {
                Reservation r = reservations.findByIdForUpdate(reservationId).orElseThrow();
                users.findByIdForUpdate(userId).orElseThrow(this::userNotFound);
                if (r.getReservationStatus() != ReservationStatus.IN_PROGRESS
                        && r.getReservationStatus() != ReservationStatus.CHECKED_IN) {
                    throw new ApiException(HttpStatus.CONFLICT, "INVALID_RESERVATION_STATUS", "이용 중인 예약만 연장할 수 있어요.");
                }
                if (!r.getEndTime().isAfter(slots.now())) {
                    throw new ApiException(HttpStatus.CONFLICT, "INVALID_RESERVATION_STATUS", "예약 시간이 이미 끝났어요.");
                }
                Instant oldEnd = r.getEndTime();
                Instant newEnd = oldEnd.plus(slots.length());
                if (r.minutes() + slots.slotMinutes() > rules.maxMinutes(type)) {
                    throw new ApiException(HttpStatus.CONFLICT, "EXTEND_LIMIT",
                            ("FAST".equals(type) ? "급속" : "완속") + "은 최대 " + rules.maxMinutes(type) + "분까지만 이용할 수 있어요.");
                }
                if (!reservations.findChargerOverlaps(r.getChargerId(), ReservationStatus.ACTIVE, oldEnd, newEnd).isEmpty()) {
                    throw new ApiException(HttpStatus.CONFLICT, "NEXT_SLOT_TAKEN", "바로 다음 시간에 다른 예약이 있어 연장할 수 없어요.");
                }
                if (reservations.existsUserOverlap(userId, ReservationStatus.ACTIVE, oldEnd, newEnd)) {
                    throw conflict("연장하려는 시간에 내 다른 예약이 있어요.");
                }
                rules.requireDailyQuota(userId, type, slots.slotMinutes(), false);
                r.extendTo(newEnd);
                reservations.saveAndFlush(r);
                rules.occupy(r, oldEnd);
                return ReservationResponse.of(r);
            });
        } catch (DataIntegrityViolationException e) {
            throw new ApiException(HttpStatus.CONFLICT, "NEXT_SLOT_TAKEN", "바로 다음 시간에 다른 예약이 있어 연장할 수 없어요.");
        }
    }

    /**
     * 충전기 점검 (충전 서비스가 상태를 MAINTENANCE로 바꾼 뒤 부른다).
     * 아직 충전을 시작하지 않은 남은 예약(확정·방문 확인)을 같은 충전소·같은 종류에서 그 시간이 빈 충전기로 옮긴다.
     * 옮길 곳이 없으면 취소한다(취소라서 하루 횟수는 돌아간다). 점검 중인 충전기라 대기자 자동 배정은 하지 않는다.
     */
    public MaintenanceResultResponse handleMaintenance(Integer chargerId) {
        // 다른 서비스 호출은 DB 잠금을 잡기 전에 끝낸다.
        ChargerClient.Charger target = chargerClient.fixedInfo(chargerId);
        List<Integer> candidates = chargerClient.stationChargers(target.stationId()).stream()
                .filter(c -> c.type().equals(target.type()) && !c.isMaintenance() && !c.chargerId().equals(chargerId))
                .map(ChargerClient.Charger::chargerId)
                .sorted()
                .toList();
        Instant now = slots.now();
        // 완속은 자정을 넘길 수 있어 이틀 뒤까지 본다
        List<Integer> affected = reservations.findChargerOverlaps(chargerId, MOVABLE, now, now.plus(Duration.ofDays(2)))
                .stream()
                .sorted(java.util.Comparator.comparing(Reservation::getStartTime))
                .map(Reservation::getReservationId)
                .toList();
        int moved = 0;
        int cancelled = 0;
        for (Integer id : affected) {
            Optional<Moved> result;
            try {
                result = tx.run(() -> relocate(id, chargerId, candidates, true));
            } catch (DataIntegrityViolationException e) {
                // 옮기려던 칸을 그 사이 다른 사람이 잡았다: 취소로 처리
                result = tx.run(() -> relocate(id, chargerId, candidates, false));
            }
            if (result.isEmpty()) {
                continue;
            }
            if (result.get().moved()) {
                moved++;
                notifier.reservationMovedForMaintenance(result.get().reservation(), chargerId);
            } else {
                cancelled++;
                notifier.reservationCancelledForMaintenance(result.get().reservation());
            }
        }
        return new MaintenanceResultResponse(moved, cancelled);
    }

    private static final java.util.Set<ReservationStatus> MOVABLE =
            java.util.Set.of(ReservationStatus.CONFIRMED, ReservationStatus.CHECKED_IN);

    /** 예약 하나를 빈 충전기로 옮기거나(tryMove) 취소한다. 그 사이 상태가 바뀌었으면 건너뛴다. */
    private Optional<Moved> relocate(Integer reservationId, Integer chargerId, List<Integer> candidates, boolean tryMove) {
        Reservation r = reservations.findByIdForUpdate(reservationId).orElseThrow();
        if (!r.getChargerId().equals(chargerId) || !MOVABLE.contains(r.getReservationStatus())
                || !r.getEndTime().isAfter(slots.now())) {
            return Optional.empty();
        }
        reservations.releaseSlot(reservationId);
        if (tryMove) {
            for (Integer other : candidates) {
                if (reservations.findChargerOverlaps(other, ReservationStatus.ACTIVE, r.getStartTime(), r.getEndTime()).isEmpty()) {
                    r.moveTo(other);
                    reservations.saveAndFlush(r);
                    rules.occupy(r);
                    return Optional.of(new Moved(ReservationResponse.of(r), true));
                }
            }
        }
        r.cancel(slots.now());
        reservations.saveAndFlush(r);
        return Optional.of(new Moved(ReservationResponse.of(r), false));
    }

    private record Moved(ReservationResponse reservation, boolean moved) {
    }

    /** 이 충전기를 곧 쓸 다음 예약이 있는지 (충전 서비스가 차량 이동 시간을 정할 때) */
    public java.util.Optional<ReservationResponse> upcoming(Integer chargerId, Instant from, Instant to) {
        return reservations.findUpcoming(chargerId, from, to).stream().findFirst().map(ReservationResponse::of);
    }

    private record Cancelled(ReservationResponse reservation, List<WaitingResponse> assigned) {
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
