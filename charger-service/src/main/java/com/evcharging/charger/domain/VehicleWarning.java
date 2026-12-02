package com.evcharging.charger.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "vehicle_warnings")
public class VehicleWarning {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer warningId;

    @Column(nullable = false)
    private Integer sessionId;

    @Column(nullable = false)
    private Integer userId;

    @Column(nullable = false)
    private Integer chargerId;

    @Column(nullable = false)
    private String message;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant createdAt;

    protected VehicleWarning() {
    }

    public VehicleWarning(Integer sessionId, Integer userId, Integer chargerId, String message, Instant createdAt) {
        this.sessionId = sessionId;
        this.userId = userId;
        this.chargerId = chargerId;
        this.message = message;
        this.createdAt = createdAt;
    }

    public Integer getWarningId() { return warningId; }
    public Integer getSessionId() { return sessionId; }
    public Integer getUserId() { return userId; }
    public Integer getChargerId() { return chargerId; }
    public String getMessage() { return message; }
    public Instant getCreatedAt() { return createdAt; }
}
