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

    /** DB가 넣는 생성 시각. 자동 배정된 예약은 배정 시각이 된다. */
    @Column(columnDefinition = "datetime", insertable = false, updatable = false)
    private Instant createdAt;

    protected Reservation() {
    }

    public Reservation(Integer userId, Integer chargerId, Instant startTime, Instant endTime) {
        this.userId = userId;
        this.chargerId = chargerId;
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
    public Instant noShowAt(java.time.Duration grace) {
        Instant base = createdAt != null && createdAt.isAfter(startTime) ? createdAt : startTime;
        return base.plus(grace);
    }

    public Integer getReservationId() { return reservationId; }
    public Integer getUserId() { return userId; }
    public Integer getChargerId() { return chargerId; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public ReservationStatus getReservationStatus() { return reservationStatus; }
    public Instant getCheckedInAt() { return checkedInAt; }
    public Instant getCreatedAt() { return createdAt; }
}
