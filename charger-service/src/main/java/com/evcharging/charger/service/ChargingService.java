package com.evcharging.charger.service;

import com.evcharging.charger.client.ReservationClient;
import com.evcharging.charger.domain.*;
import com.evcharging.charger.dto.ChargingSessionResponse;
import com.evcharging.charger.dto.StartChargingRequest;
import com.evcharging.charger.dto.VehicleWarningResponse;
import com.evcharging.charger.exception.ApiException;
import com.evcharging.charger.repository.ChargerRepository;
import com.evcharging.charger.repository.ChargingSessionRepository;
import com.evcharging.charger.repository.VehicleWarningRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * 충전 시뮬레이션과 차량 이동.
 * 충전: CHARGING → COMPLETED → (유예 시간 초과) OVERSTAYED → (차량 이동) FINISHED
 * 충전기: AVAILABLE → CHARGING → COMPLETED/OVERSTAYED → AVAILABLE
 */
@Service
public class ChargingService {
    private static final Logger log = LoggerFactory.getLogger(ChargingService.class);

    private final ChargingSessionRepository sessions;
    private final VehicleWarningRepository warnings;
    private final ChargerRepository chargers;
    private final ReservationClient reservations;
    private final ChargingNotifier notifier;
    private final TxRunner tx;
    private final Pricing pricing;
    private final Duration fullCharge;
    private final Duration moveGrace;
    private final Duration nextMoveGrace;

    public ChargingService(ChargingSessionRepository sessions, VehicleWarningRepository warnings,
                           ChargerRepository chargers, ReservationClient reservations, ChargingNotifier notifier,
                           TxRunner tx, Pricing pricing,
                           @Value("${app.full-charge-seconds}") long fullChargeSeconds,
                           @Value("${app.move-grace-seconds}") long moveGraceSeconds,
                           @Value("${app.next-move-grace-seconds}") long nextMoveGraceSeconds) {
        this.sessions = sessions;
        this.warnings = warnings;
        this.chargers = chargers;
        this.reservations = reservations;
        this.notifier = notifier;
        this.tx = tx;
        this.pricing = pricing;
        this.fullCharge = Duration.ofSeconds(fullChargeSeconds);
        this.moveGrace = Duration.ofSeconds(moveGraceSeconds);
        this.nextMoveGrace = Duration.ofSeconds(nextMoveGraceSeconds);
    }

    public ChargingSessionResponse start(Integer userId, StartChargingRequest request) {
        Integer level = request.initialBatteryLevel();
        if (request.reservationId() == null || level == null || level < 0 || level > 95) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT",
                    "예약과 현재 배터리(0~95%)를 입력하세요.");
        }
        ReservationClient.Reservation r = reservations.get(request.reservationId());
        if (!r.userId().equals(userId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "RESERVATION_NOT_FOUND", "예약을 찾을 수 없습니다.");
        }
        if ("IN_PROGRESS".equals(r.status())) {
            throw conflict("CHARGING_ALREADY_STARTED", "이미 충전을 시작한 예약입니다.");
        }
        if (!"CHECKED_IN".equals(r.status())) {
            throw conflict("INVALID_RESERVATION_STATUS", "방문 확인 후 충전을 시작할 수 있습니다.");
        }
        if (Instant.now().isBefore(r.startTime().toInstant())) {
            throw conflict("CHARGING_TOO_EARLY", "예약 시작 시각부터 충전할 수 있습니다.");
        }

        // 1) 충전기를 잠그고 충전 기록을 만든다
        Integer sessionId;
        try {
            sessionId = tx.run(() -> {
                Charger charger = chargers.findByIdForUpdate(r.chargerId()).orElseThrow(() ->
                        new ApiException(HttpStatus.NOT_FOUND, "CHARGER_NOT_FOUND", "충전기를 찾을 수 없습니다."));
                if (charger.getChargerStatus() == ChargerStatus.MAINTENANCE) {
                    throw conflict("CHARGER_UNAVAILABLE", "점검 중인 충전기입니다.");
                }
                sessions.findFirstByChargerIdAndChargingStatusIn(charger.getChargerId(), ChargingStatus.OCCUPYING)
                        .ifPresent(other -> {
                            throw other.getChargingStatus() == ChargingStatus.CHARGING
                                    ? conflict("CHARGER_IN_USE", "다른 차량이 충전 중입니다.")
                                    : conflict("VEHICLE_NOT_MOVED", "앞 차량이 아직 이동하지 않았습니다. 잠시 후 다시 시도하세요.");
                        });
                if (sessions.existsByReservationId(r.reservationId())) {
                    throw conflict("CHARGING_ALREADY_STARTED", "이미 충전을 시작한 예약입니다.");
                }
                Duration full = charger.isFast() ? fullCharge : fullCharge.multipliedBy(3);
                ChargingSession s = sessions.saveAndFlush(new ChargingSession(r.reservationId(), charger.getChargerId(),
                        userId, level, Instant.now(), full, r.endTime().toInstant(), pricing.pricePerKwh(charger)));
                charger.changeStatus(ChargerStatus.CHARGING);
                return s.getSessionId();
            });
        } catch (DataIntegrityViolationException e) {
            throw conflict("CHARGING_ALREADY_STARTED", "이미 충전을 시작한 예약입니다.");
        }

        // 2) 예약을 '이용 중'으로 바꾼다. 실패하면 1)을 되돌린다 (보상 처리)
        try {
            reservations.startCharging(r.reservationId(), userId);
        } catch (RuntimeException e) {
            tx.run(() -> {
                sessions.findByIdForUpdate(sessionId).ifPresent(s -> {
                    sessions.delete(s);
                    chargers.findByIdForUpdate(s.getChargerId()).ifPresent(c -> c.changeStatus(ChargerStatus.AVAILABLE));
                });
                return null;
            });
            throw e;
        }
        return response(sessions.findById(sessionId).orElseThrow());
    }

    public ChargingSessionResponse stop(Integer userId, Integer sessionId) {
        ChargingSession done = tx.run(() -> {
            ChargingSession s = lockOwn(sessionId, userId);
            if (s.getChargingStatus() != ChargingStatus.CHARGING) {
                throw conflict("INVALID_CHARGING_STATUS", "충전 중일 때만 종료할 수 있습니다.");
            }
            completeLocked(s, Instant.now());
            return s;
        });
        notifyCompleted(done);
        return response(sessions.findById(sessionId).orElse(done));
    }

    /** 충전 중 15분 연장: 예약 서비스가 다음 칸이 비었는지 확인하고 늘려 준다 */
    public ChargingSessionResponse extend(Integer userId, Integer sessionId) {
        ChargingSession s = sessions.findById(sessionId).filter(x -> x.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "충전 기록을 찾을 수 없습니다."));
        if (s.getChargingStatus() != ChargingStatus.CHARGING) {
            throw conflict("INVALID_CHARGING_STATUS", "충전 중일 때만 연장할 수 있어요.");
        }
        ReservationClient.Reservation r = reservations.extend(s.getReservationId(), userId);
        ChargingSession updated = tx.run(() -> {
            ChargingSession locked = sessions.findByIdForUpdate(sessionId).orElseThrow();
            locked.extendReservationEnd(r.endTime().toInstant());
            return sessions.saveAndFlush(locked);
        });
        return response(updated);
    }

    public ChargingSessionResponse move(Integer userId, Integer sessionId) {
        ChargingSession moved = tx.run(() -> {
            ChargingSession s = lockOwn(sessionId, userId);
            if (s.getChargingStatus() == ChargingStatus.CHARGING) {
                throw conflict("INVALID_CHARGING_STATUS", "충전을 종료한 뒤 차량을 이동하세요.");
            }
            if (s.getChargingStatus() == ChargingStatus.FINISHED) {
                throw conflict("INVALID_CHARGING_STATUS", "이미 차량 이동을 완료했습니다.");
            }
            s.moved(Instant.now());
            sessions.saveAndFlush(s);
            chargers.findByIdForUpdate(s.getChargerId()).ifPresent(c -> c.changeStatus(ChargerStatus.AVAILABLE));
            return s;
        });
        try {
            reservations.finish(moved.getReservationId());
        } catch (RuntimeException e) {
            log.warn("예약 이용 완료 처리 실패 reservationId={}: {}", moved.getReservationId(), e.getMessage());
        }
        return response(moved);
    }

    /** 아직 차를 빼지 않은 내 충전 (없으면 null) */
    public ChargingSessionResponse current(Integer userId) {
        return sessions.findFirstByUserIdAndChargingStatusInOrderBySessionIdDesc(userId, ChargingStatus.OCCUPYING)
                .map(this::response).orElse(null);
    }

    public List<ChargingSessionResponse> history(Integer userId) {
        return responses(sessions.findTop30ByUserIdOrderBySessionIdDesc(userId));
    }

    public List<ChargingSessionResponse> recentForAdmin() {
        return responses(sessions.findTop50ByOrderBySessionIdDesc());
    }

    public List<VehicleWarningResponse> warningsForAdmin() {
        Map<Integer, String> names = chargerNames();
        return warnings.findTop50ByOrderByWarningIdDesc().stream()
                .map(w -> VehicleWarningResponse.of(w, names.get(w.getChargerId()))).toList();
    }

    /** 3초마다: 100%가 된 충전은 완료, 이동 시간이 지난 차는 미이동 경고 */
    @Scheduled(fixedDelay = 3_000)
    public void sweep() {
        for (Integer id : sessions.findIdsByStatus(ChargingStatus.CHARGING)) {
            try {
                ChargingSession done = tx.run(() -> sessions.findByIdForUpdate(id)
                        .filter(s -> s.shouldComplete(Instant.now()))
                        .map(s -> {
                            completeLocked(s, Instant.now());
                            return s;
                        }).orElse(null));
                if (done != null) {
                    notifyCompleted(done);
                }
            } catch (RuntimeException e) {
                log.warn("충전 완료 처리 실패 sessionId={}: {}", id, e.getMessage());
            }
        }
        for (Integer id : sessions.findIdsByStatus(ChargingStatus.COMPLETED)) {
            try {
                ChargingSession late = tx.run(() -> sessions.findByIdForUpdate(id)
                        .filter(s -> s.getChargingStatus() == ChargingStatus.COMPLETED
                                && !Instant.now().isBefore(s.moveDeadline(moveGrace)))
                        .map(this::overstayLocked).orElse(null));
                if (late != null) {
                    notifier.overstayed(late, chargerName(late.getChargerId()));
                }
            } catch (RuntimeException e) {
                log.warn("미이동 처리 실패 sessionId={}: {}", id, e.getMessage());
            }
        }
    }

    private void completeLocked(ChargingSession s, Instant now) {
        // 예약이 끝나서 멈춘 경우는 끝난 시각 기준으로 배터리를 계산
        Instant at = now.isAfter(s.getReservationEndAt()) ? s.getReservationEndAt() : now;
        s.complete(at.isAfter(s.getEstimatedCompletionAt()) ? s.getEstimatedCompletionAt() : at);
        sessions.saveAndFlush(s);
        chargers.findByIdForUpdate(s.getChargerId()).ifPresent(c -> c.changeStatus(ChargerStatus.COMPLETED));
    }

    private ChargingSession overstayLocked(ChargingSession s) {
        s.overstay();
        sessions.saveAndFlush(s);
        chargers.findByIdForUpdate(s.getChargerId()).ifPresent(c -> c.changeStatus(ChargerStatus.OVERSTAYED));
        if (!warnings.existsBySessionId(s.getSessionId())) {
            warnings.saveAndFlush(new VehicleWarning(s.getSessionId(), s.getUserId(), s.getChargerId(),
                    "충전 완료 후 " + minutes(moveGrace) + " 안에 차량을 이동하지 않음", Instant.now()));
        }
        return s;
    }

    /**
     * 충전이 끝나면 이동 마감을 정하고 알린다.
     * 바로 뒤에 다음 예약이 있으면 마감을 짧게(next-move-grace) 해서 다음 사람의 시간을 지킨다.
     */
    private void notifyCompleted(ChargingSession s) {
        boolean next = reservations.hasUpcoming(s.getChargerId(), s.getCompletedAt(), moveGrace);
        Instant deadline = s.getCompletedAt().plus(next && nextMoveGrace.compareTo(moveGrace) < 0 ? nextMoveGrace : moveGrace);
        tx.run(() -> {
            sessions.findByIdForUpdate(s.getSessionId()).ifPresent(locked -> {
                locked.setMoveDeadline(deadline);
                sessions.saveAndFlush(locked);
            });
            return null;
        });
        notifier.completed(s, chargerName(s.getChargerId()), deadline);
    }

    private ChargingSession lockOwn(Integer sessionId, Integer userId) {
        return sessions.findByIdForUpdate(sessionId).filter(s -> s.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "충전 기록을 찾을 수 없습니다."));
    }

    private ChargingSessionResponse response(ChargingSession s) {
        return ChargingSessionResponse.of(s, chargerName(s.getChargerId()), Instant.now(), moveGrace,
                warnings.existsBySessionId(s.getSessionId()), pricing);
    }

    private List<ChargingSessionResponse> responses(List<ChargingSession> list) {
        Map<Integer, String> names = chargerNames();
        Set<Integer> warned = warnings.findBySessionIdIn(list.stream().map(ChargingSession::getSessionId).toList())
                .stream().map(VehicleWarning::getSessionId).collect(Collectors.toSet());
        Instant now = Instant.now();
        return list.stream().map(s -> ChargingSessionResponse.of(s, names.get(s.getChargerId()), now, moveGrace,
                warned.contains(s.getSessionId()), pricing)).toList();
    }

    private Map<Integer, String> chargerNames() {
        return chargers.findAll().stream().collect(Collectors.toMap(Charger::getChargerId, Charger::getChargerName));
    }

    private String chargerName(Integer chargerId) {
        return chargers.findById(chargerId).map(c -> c.getChargerName() + " 충전기").orElse(chargerId + "번 충전기");
    }

    private static String minutes(Duration d) {
        return d.toSeconds() % 60 == 0 ? d.toMinutes() + "분" : d.toSeconds() + "초";
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }
}
