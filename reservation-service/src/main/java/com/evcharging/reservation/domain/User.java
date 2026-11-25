package com.evcharging.reservation.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer userId;

    @Column(nullable = false, length = 100)
    private String userName;

    protected User() {
    }

    public Integer getUserId() { return userId; }
    public String getUserName() { return userName; }
}
