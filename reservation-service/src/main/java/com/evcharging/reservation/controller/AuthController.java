package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.ApiResponse;
import com.evcharging.reservation.dto.LoginRequest;
import com.evcharging.reservation.dto.MeResponse;
import com.evcharging.reservation.dto.SignupRequest;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.service.AuthService;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public static final String COOKIE = "EV_SESSION";
    /** nginx가 다른 서비스에 넘겨주는 로그인 사용자 번호 */
    public static final String USER_HEADER = "X-User-Id";

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/signup")
    public ResponseEntity<ApiResponse<MeResponse>> signup(@RequestBody SignupRequest request) {
        return withCookie(HttpStatus.CREATED, "회원가입이 완료되었습니다.", auth.signup(request));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<MeResponse>> login(@RequestBody LoginRequest request) {
        return withCookie(HttpStatus.OK, "로그인되었습니다.", auth.login(request));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@CookieValue(name = COOKIE, required = false) String token) {
        auth.logout(token);
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO))
                .body(ApiResponse.ok("로그아웃되었습니다.", null));
    }

    @GetMapping("/me")
    public ApiResponse<MeResponse> me(@CookieValue(name = COOKIE, required = false) String token) {
        Integer userId = auth.verify(token).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "로그인이 필요합니다."));
        return ApiResponse.ok("로그인 정보를 조회했습니다.", auth.me(userId));
    }

    /** nginx auth_request 전용: 로그인했으면 200과 사용자 번호, 아니면 401 */
    @GetMapping("/verify")
    public ResponseEntity<Void> verify(@CookieValue(name = COOKIE, required = false) String token) {
        return auth.verify(token)
                .map(id -> ResponseEntity.ok().header(USER_HEADER, String.valueOf(id)).<Void>build())
                .orElseGet(() -> ResponseEntity.status(HttpStatus.UNAUTHORIZED).build());
    }

    private ResponseEntity<ApiResponse<MeResponse>> withCookie(HttpStatus status, String message, AuthService.Login login) {
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookie(login.token(), auth.sessionLength()))
                .body(ApiResponse.ok(message, login.user()));
    }

    private static String cookie(String value, Duration maxAge) {
        // HttpOnly: 화면 스크립트가 읽을 수 없음, SameSite=Lax: 다른 사이트에서 보낸 요청에는 붙지 않음
        return ResponseCookie.from(COOKIE, value).httpOnly(true).sameSite("Lax").path("/").maxAge(maxAge)
                .build().toString();
    }
}
