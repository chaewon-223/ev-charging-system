package com.evcharging.reservation.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "waiting_list")
public class Waiting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer waitingId;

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
    private WaitingStatus waitingStatus;

    private Integer assignedReservationId;

    @Column(columnDefinition = "datetime")
    private Instant assignedAt;

    protected Waiting() {
    }

    public Waiting(Integer userId, Integer chargerId, Instant startTime, Instant endTime) {
        this.userId = userId;
        this.chargerId = chargerId;
        this.startTime = startTime;
        this.endTime = endTime;
        this.waitingStatus = WaitingStatus.WAITING;
    }

    public void assign(Integer reservationId, Instant now) {
        this.waitingStatus = WaitingStatus.ASSIGNED;
        this.assignedReservationId = reservationId;
        this.assignedAt = now;
    }

    public void cancel() {
        this.waitingStatus = WaitingStatus.CANCELLED;
    }

    public Integer getWaitingId() { return waitingId; }
    public Integer getUserId() { return userId; }
    public Integer getChargerId() { return chargerId; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public WaitingStatus getWaitingStatus() { return waitingStatus; }
    public Integer getAssignedReservationId() { return assignedReservationId; }
}
