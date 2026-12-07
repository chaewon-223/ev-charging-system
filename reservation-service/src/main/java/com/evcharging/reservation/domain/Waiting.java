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

    /** 신청할 때 고른 충전기. 배정되면 실제로 배정된 충전기로 바뀐다. */
    @Column(nullable = false)
    private Integer chargerId;

    /** 대기 단위: 같은 충전소의 같은 종류 충전기 */
    private Integer stationId;

    @Column(length = 30)
    private String chargerType;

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

    public Waiting(Integer userId, Integer chargerId, Integer stationId, String chargerType,
                   Instant startTime, Instant endTime) {
        this.userId = userId;
        this.chargerId = chargerId;
        this.stationId = stationId;
        this.chargerType = chargerType;
        this.startTime = startTime;
        this.endTime = endTime;
        this.waitingStatus = WaitingStatus.WAITING;
    }

    public void assign(Integer reservationId, Integer assignedChargerId, Instant now) {
        this.waitingStatus = WaitingStatus.ASSIGNED;
        this.chargerId = assignedChargerId;
        this.assignedReservationId = reservationId;
        this.assignedAt = now;
    }

    public void cancel() {
        this.waitingStatus = WaitingStatus.CANCELLED;
    }

    public Integer getWaitingId() { return waitingId; }
    public Integer getUserId() { return userId; }
    public Integer getChargerId() { return chargerId; }
    public Integer getStationId() { return stationId; }
    public String getChargerType() { return chargerType; }
    public Instant getStartTime() { return startTime; }
    public Instant getEndTime() { return endTime; }
    public WaitingStatus getWaitingStatus() { return waitingStatus; }
    public Integer getAssignedReservationId() { return assignedReservationId; }
}
