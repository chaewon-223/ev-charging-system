package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.ApiResponse;
import com.evcharging.reservation.dto.LoginRequest;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.service.AdminAuthService;
import java.time.Duration;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/auth")
public class AdminAuthController {
    public static final String COOKIE = "EV_ADMIN_SESSION";
    /** 관리자 nginx가 다른 서비스에 넘겨주는 관리자 아이디 */
    public static final String ADMIN_HEADER = "X-Admin";

    private final AdminAuthService auth;

    public AdminAuthController(AdminAuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Map<String, String>>> login(@RequestBody LoginRequest request) {
        String token = auth.login(request.username(), request.password());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(token, auth.sessionLength()))
                .body(ApiResponse.ok("관리자로 로그인되었습니다.", Map.of("admin", request.username().trim())));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@CookieValue(name = COOKIE, required = false) String token) {
        auth.logout(token);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .body(ApiResponse.ok("로그아웃되었습니다.", null));
    }

    @GetMapping("/me")
    public ApiResponse<Map<String, String>> me(@CookieValue(name = COOKIE, required = false) String token) {
        String admin = auth.verify(token).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "ADMIN_LOGIN_REQUIRED", "관리자 로그인이 필요합니다."));
        return ApiResponse.ok("관리자 정보를 조회했습니다.", Map.of("admin", admin));
    }

    /** 관리자 nginx auth_request 전용 */
    @GetMapping("/verify")
    public ResponseEntity<Void> verify(@CookieValue(name = COOKIE, required = false) String token) {
        return auth.verify(token)
                .map(name -> ResponseEntity.ok().header(ADMIN_HEADER, name).<Void>build())
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    private static String cookie(String value, Duration maxAge) {
        return ResponseCookie.from(COOKIE, value).httpOnly(true).sameSite("Strict").path("/").maxAge(maxAge)
                .build().toString();
    }
}
