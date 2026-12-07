package com.evcharging.charger.domain;

import jakarta.persistence.*;
import java.time.Duration;
import java.time.Instant;

/** 충전 시뮬레이션: 시작 시각부터 예상 완료 시각까지 배터리가 일정하게 오른다. */
@Entity
@Table(name = "charging_sessions")
public class ChargingSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer sessionId;

    @Column(nullable = false)
    private Integer reservationId;

    @Column(nullable = false)
    private Integer chargerId;

    @Column(nullable = false)
    private Integer userId;

    @Column(nullable = false)
    private Integer initialBatteryLevel;

    @Column(nullable = false)
    private Integer batteryLevel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    private ChargingStatus chargingStatus;

    @Column(name = "charging_started_at", nullable = false, columnDefinition = "datetime")
    private Instant startedAt;

    @Column(name = "charging_completed_at", columnDefinition = "datetime")
    private Instant completedAt;

    @Column(name = "estimated_completion_at", nullable = false, columnDefinition = "datetime")
    private Instant estimatedCompletionAt;

    @Column(name = "reservation_end_at", nullable = false, columnDefinition = "datetime")
    private Instant reservationEndAt;

    @Column(name = "vehicle_moved_at", columnDefinition = "datetime")
    private Instant movedAt;

    /** 충전을 시작할 때의 단가 (원/kWh). 단가가 바뀌어도 이 충전의 요금은 그대로. */
    private Integer pricePerKwh;

    /** 차량 이동 마감. 바로 뒤에 다음 예약이 있으면 짧아진다. */
    @Column(name = "move_deadline_at", columnDefinition = "datetime")
    private Instant moveDeadlineAt;

    protected ChargingSession() {
    }

    public ChargingSession(Integer reservationId, Integer chargerId, Integer userId, int initialLevel,
                           Instant now, Duration fullCharge, Instant reservationEndAt, int pricePerKwh) {
        this.reservationId = reservationId;
        this.chargerId = chargerId;
        this.userId = userId;
        this.initialBatteryLevel = initialLevel;
        this.batteryLevel = initialLevel;
        this.chargingStatus = ChargingStatus.CHARGING;
        this.startedAt = now;
        // 남은 양에 비례한 시간
        this.estimatedCompletionAt = now.plusMillis(fullCharge.toMillis() * (100 - initialLevel) / 100);
        this.reservationEndAt = reservationEndAt;
        this.pricePerKwh = pricePerKwh;
    }

    /** 지금 배터리 (충전 중이면 시간에 따라 계산) */
    public int levelAt(Instant now) {
        if (chargingStatus != ChargingStatus.CHARGING) {
            return batteryLevel;
        }
        long total = Duration.between(startedAt, estimatedCompletionAt).toMillis();
        long done = Math.max(0, Duration.between(startedAt, now).toMillis());
        if (total <= 0 || done >= total) {
            return 100;
        }
        return (int) Math.min(100, initialBatteryLevel + (100 - initialBatteryLevel) * done / total);
    }

    public int progressAt(Instant now) {
        if (initialBatteryLevel >= 100) {
            return 100;
        }
        return (levelAt(now) - initialBatteryLevel) * 100 / (100 - initialBatteryLevel);
    }

    /** 100%가 됐거나 예약 시간이 끝났으면 충전을 마쳐야 한다. */
    public boolean shouldComplete(Instant now) {
        return chargingStatus == ChargingStatus.CHARGING
                && (!now.isBefore(estimatedCompletionAt) || !now.isBefore(reservationEndAt));
    }

    public void complete(Instant now) {
        this.batteryLevel = levelAt(now);
        this.chargingStatus = ChargingStatus.COMPLETED;
        this.completedAt = now;
    }

    public void setMoveDeadline(Instant deadline) {
        this.moveDeadlineAt = deadline;
    }

    /** 이동 마감 (저장된 값이 없으면 완료 시각 + 기본 유예) */
    public Instant moveDeadline(Duration defaultGrace) {
        if (moveDeadlineAt != null) return moveDeadlineAt;
        return completedAt == null ? null : completedAt.plus(defaultGrace);
    }

    /** 예약을 연장하면 예약 종료 시각을 늦춘다 (그때까지 충전 계속) */
    public void extendReservationEnd(Instant newEnd) {
        this.reservationEndAt = newEnd;
    }

    public void overstay() {
        this.chargingStatus = ChargingStatus.OVERSTAYED;
    }

    public void moved(Instant now) {
        this.chargingStatus = ChargingStatus.FINISHED;
        this.movedAt = now;
    }

    public Integer getSessionId() { return sessionId; }
    public Integer getReservationId() { return reservationId; }
    public Integer getChargerId() { return chargerId; }
    public Integer getUserId() { return userId; }
    public Integer getInitialBatteryLevel() { return initialBatteryLevel; }
    public ChargingStatus getChargingStatus() { return chargingStatus; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getCompletedAt() { return completedAt; }
    public Instant getEstimatedCompletionAt() { return estimatedCompletionAt; }
    public Instant getReservationEndAt() { return reservationEndAt; }
    public Instant getMovedAt() { return movedAt; }
    public Integer getPricePerKwh() { return pricePerKwh; }
}
