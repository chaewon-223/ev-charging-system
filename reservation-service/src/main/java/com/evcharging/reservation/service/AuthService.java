package com.evcharging.reservation.service;

import com.evcharging.reservation.domain.User;
import com.evcharging.reservation.domain.UserSession;
import com.evcharging.reservation.dto.LoginRequest;
import com.evcharging.reservation.dto.MeResponse;
import com.evcharging.reservation.dto.SignupRequest;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.repository.SessionRepository;
import com.evcharging.reservation.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원가입·로그인·세션. 세션 토큰은 쿠키로만 주고 DB에는 해시만 저장한다. */
@Service
public class AuthService implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AuthService.class);
    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9]{4,20}$");
    private static final List<String> DEMO_USERS = List.of("usera", "userb", "userc");

    private final UserRepository users;
    private final SessionRepository sessions;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();
    private final Duration sessionLength;
    private final String demoPassword;
    // 없는 아이디로 로그인해도 같은 시간이 걸리게 비교할 값
    private final String dummyHash;

    public AuthService(UserRepository users, SessionRepository sessions,
                       @Value("${app.session-hours}") int sessionHours,
                       @Value("${app.demo-password}") String demoPassword) {
        this.users = users;
        this.sessions = sessions;
        this.sessionLength = Duration.ofHours(sessionHours);
        this.demoPassword = demoPassword;
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    public Duration sessionLength() { return sessionLength; }

    /** 시연용 계정에 비밀번호가 없으면 넣는다 (기존 A·B·C 예약을 그대로 쓰기 위해). */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (demoPassword == null || demoPassword.isBlank()) {
            return;
        }
        for (User u : users.findByLoginIdInAndPasswordHashIsNull(DEMO_USERS)) {
            u.changePassword(encoder.encode(demoPassword));
            log.info("시연용 계정 비밀번호 설정: {}", u.getLoginId());
        }
    }

    @Transactional
    public Login signup(SignupRequest r) {
        String username = r.username() == null ? "" : r.username().trim().toLowerCase();
        String name = r.userName() == null ? "" : r.userName().trim();
        if (!USERNAME.matcher(username).matches()) {
            throw invalid("아이디는 영어 소문자와 숫자 4~20자로 입력하세요.");
        }
        if (r.password() == null || r.password().length() < 4 || r.password().length() > 64) {
            throw invalid("비밀번호는 4~64자로 입력하세요.");
        }
        if (name.isEmpty() || name.length() > 20) {
            throw invalid("이름은 1~20자로 입력하세요.");
        }
        if (users.existsByLoginId(username)) {
            throw taken();
        }
        try {
            User saved = users.saveAndFlush(new User(username, encoder.encode(r.password()), name));
            return newSession(saved);
        } catch (DataIntegrityViolationException e) {
            throw taken();
        }
    }

    @Transactional
    public Login login(LoginRequest r) {
        String username = r.username() == null ? "" : r.username().trim().toLowerCase();
        String password = r.password() == null ? "" : r.password();
        Optional<User> user = users.findByLoginId(username);
        String hash = user.map(User::getPasswordHash).orElse(dummyHash);
        boolean matches = encoder.matches(password, hash == null ? dummyHash : hash);
        if (user.isEmpty() || hash == null || !matches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_FAILED", "아이디 또는 비밀번호가 맞지 않습니다.");
        }
        return newSession(user.get());
    }

    @Transactional
    public void logout(String token) {
        if (token != null) {
            sessions.deleteById(hash(token));
        }
    }

    /** 유효한 세션이면 사용자 번호. nginx가 로그인 확인용으로 호출한다. */
    @Transactional(readOnly = true)
    public Optional<Integer> verify(String token) {
        if (token == null || token.isBlank() || token.length() > 100) {
            return Optional.empty();
        }
        return sessions.findById(hash(token))
                .filter(s -> s.getExpiresAt().isAfter(Instant.now()))
                .map(UserSession::getUserId);
    }

    @Transactional(readOnly = true)
    public MeResponse me(Integer userId) {
        return users.findById(userId).map(MeResponse::of).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "로그인이 필요합니다."));
    }

    @Scheduled(fixedDelay = 3_600_000)
    @Transactional
    public void deleteExpiredSessions() {
        sessions.deleteExpired(Instant.now());
    }

    private Login newSession(User user) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.save(new UserSession(hash(token), user.getUserId(), Instant.now().plus(sessionLength)));
        return new Login(token, MeResponse.of(user));
    }

    private static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_INPUT", message);
    }

    private static ApiException taken() {
        return new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "이미 사용 중인 아이디입니다.");
    }

    public record Login(String token, MeResponse user) {
    }
}
