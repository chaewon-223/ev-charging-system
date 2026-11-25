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

    public Integer getReservationId() { return reservationId; }
    public Integer getUserId() { return userId; }
    public Integer getChargerId() { return chargerId; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public ReservationStatus getReservationStatus() { return reservationStatus; }
}
