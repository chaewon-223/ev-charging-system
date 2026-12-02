package com.evcharging.reservation.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "user_sessions")
public class UserSession {
    @Id
    @Column(columnDefinition = "char(64)")
    private String tokenHash;

    @Column(nullable = false)
    private Integer userId;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant expiresAt;

    protected UserSession() {
    }

    public UserSession(String tokenHash, Integer userId, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.userId = userId;
        this.expiresAt = expiresAt;
    }

    public Integer getUserId() { return userId; }
    public Instant getExpiresAt() { return expiresAt; }
}
