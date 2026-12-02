package com.evcharging.reservation.service;

import com.evcharging.reservation.domain.AdminSession;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.AdminSessionRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 관리자 로그인. 관리자 계정은 환경변수 하나로 둔다 (손님 회원과 섞지 않음). */
@Service
public class AdminAuthService {
    private final AdminSessionRepository sessions;
    private final String username;
    private final String password;
    private final Duration sessionLength;
    private final SecureRandom random = new SecureRandom();

    public AdminAuthService(AdminSessionRepository sessions,
                            @Value("${app.admin-username}") String username,
                            @Value("${app.admin-password}") String password,
                            @Value("${app.session-hours}") int sessionHours) {
        this.sessions = sessions;
        this.username = username;
        this.password = password;
        this.sessionLength = Duration.ofHours(sessionHours);
    }

    public Duration sessionLength() { return sessionLength; }

    @Transactional
    public String login(String name, String pw) {
        boolean ok = equal(name == null ? "" : name.trim(), username) & equal(pw == null ? "" : pw, password);
        if (!ok || password.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "관리자 아이디 또는 비밀번호가 맞지 않습니다.");
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.save(new AdminSession(hash(token), username, Instant.now().plus(sessionLength)));
        return token;
    }

    @Transactional
    public void logout(String token) {
        if (token != null) {
            sessions.deleteById(hash(token));
        }
    }

    @Transactional(readOnly = true)
    public Optional<String> verify(String token) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return Optional.empty();
        }
        return sessions.findById(hash(token))
                .filter(s -> s.getExpiresAt().isAfter(Instant.now()))
                .map(AdminSession::getAdminName);
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void deleteExpired() {
        sessions.deleteExpired(Instant.now());
    }

    // 글자 수와 상관없이 비교 시간이 같도록
    private static boolean equal(String a, String b) {
        return MessageDigest.isEqual(hash(a).getBytes(StandardCharsets.UTF_8), hash(b).getBytes(StandardCharsets.UTF_8));
    }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
