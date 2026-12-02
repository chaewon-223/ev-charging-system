package com.evcharging.reservation.domain;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "admin_sessions")
public class AdminSession {
    @Id
    @Column(columnDefinition = "char(64)")
    private String tokenHash;

    @Column(nullable = false, length = 30)
    private String adminName;

    @Column(nullable = false, columnDefinition = "datetime")
    private Instant expiresAt;

    protected AdminSession() {
    }

    public AdminSession(String tokenHash, String adminName, Instant expiresAt) {
        this.tokenHash = tokenHash;
        this.adminName = adminName;
        this.expiresAt = expiresAt;
    }

    public String getAdminName() { return adminName; }
    public Instant getExpiresAt() { return expiresAt; }
}
