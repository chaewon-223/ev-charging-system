package com.evcharging.reservation.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "reservations")
public class Reservation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer reservationId;

    @Column(nullable = false)
    private Integer userId;

    @Column(nullable = false)
    private Integer chargerId;

    /** FAST / SLOW (종류별 하루 이용 시간 계산) */
    @Column(length = 30)
    private String chargerType;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant startTime;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "varchar(30)")
    private ReservationStatus reservationStatus;

    @Column(columnDefinition = "datetime")
    private Instant cancelledAt;

    @Column(columnDefinition = "datetime")
    private Instant checkedInAt;

    /** 앞 차가 아직 충전기에 있어 미방문 판정을 늦춘 기준 시각 */
    @Column(columnDefinition = "datetime")
    private Instant noShowBaseAt;

    /** DB가 넣는 생성 시각. 자동 배정된 예약은 배정 시각이 된다. */
    @Column(columnDefinition = "datetime", insertable = false, updatable = false)
    private Instant createdAt;

    protected Reservation() {
    }

    public Reservation(Integer userId, Integer chargerId, String chargerType, Instant startTime, Instant endTime) {
        this.userId = userId;
        this.chargerId = chargerId;
        this.chargerType = chargerType;
        this.startTime = startTime;
        this.endTime = endTime;
        this.reservationStatus = ReservationStatus.CONFIRMED;
    }

    public void cancel(Instant now) {
        this.reservationStatus = ReservationStatus.CANCELLED;
        this.cancelledAt = now;
    }

    public void checkIn(Instant now) {
        this.reservationStatus = ReservationStatus.CHECKED_IN;
        this.checkedInAt = now;
    }

    public void changeStatus(ReservationStatus status) {
        this.reservationStatus = status;
    }

    /** 미방문 기준 시각 = (예약 시작, 예약을 받은 시각) 중 늦은 쪽 + 유예 시간 */
    /** 미방문 기준 시각 = (예약 시작, 예약을 받은 시각, 앞 차가 빠진 시각) 중 가장 늦은 것 + 유예 시간 */
    public Instant noShowAt(java.time.Duration grace) {
        Instant base = startTime;
        if (createdAt != null && createdAt.isAfter(base)) base = createdAt;
        if (noShowBaseAt != null && noShowBaseAt.isAfter(base)) base = noShowBaseAt;
        return base.plus(grace);
    }

    /** 앞 차가 아직 있으면 미방문 시계를 멈춘다 (매번 지금 시각으로 밀어 둠) */
    public void holdNoShow(Instant now) {
        this.noShowBaseAt = now;
    }

    /** 충전기 점검으로 같은 충전소·같은 종류의 다른 충전기로 옮긴다 (시간은 그대로) */
    public void moveTo(Integer newChargerId) {
        this.chargerId = newChargerId;
    }

    public void extendTo(Instant newEnd) {
        this.endTime = newEnd;
    }

    public long minutes() {
        return java.time.Duration.between(startTime, endTime).toMinutes();
    }

    public Integer getReservationId() { return reservationId; }
    public Integer getUserId() { return userId; }
    public Integer getChargerId() { return chargerId; }
    public String getChargerType() { return chargerType; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public ReservationStatus getReservationStatus() { return reservationStatus; }
    public Instant getCheckedInAt() { return checkedInAt; }
    public Instant getCreatedAt() { return createdAt; }
}
