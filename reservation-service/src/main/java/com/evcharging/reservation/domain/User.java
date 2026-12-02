package com.evcharging.reservation.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer userId;

    /** 화면에 보이는 이름. 아이디(username)와 헷갈리지 않게 DB 칸 이름을 직접 적는다. */
    @Column(name = "user_name", nullable = false, length = 100)
    private String userName;

    /** 로그인 아이디 (DB 칸 이름은 username) */
    @Column(name = "username", length = 30)
    private String loginId;

    @Column(length = 100)
    private String passwordHash;

    protected User() {
    }

    public User(String loginId, String passwordHash, String userName) {
        this.loginId = loginId;
        this.passwordHash = passwordHash;
        this.userName = userName;
    }

    public void changePassword(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Integer getUserId() { return userId; }
    public String getUserName() { return userName; }
    public String getLoginId() { return loginId; }
    public String getPasswordHash() { return passwordHash; }
}
