package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.exception.ApiException;
import com.evcharging.reservation.service.AdminQueryService;
import com.evcharging.reservation.service.ReservationService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 관리자 API. 관리자 nginx가 로그인 확인 후 넣어 주는 X-Admin 헤더가 있어야 한다. */
@RestController
@RequestMapping("/api/admin")
public class AdminController {
    private final AdminQueryService query;
    private final ReservationService reservations;

    public AdminController(AdminQueryService query, ReservationService reservations) {
        this.query = query;
        this.reservations = reservations;
    }

    @GetMapping("/summary")
    public ApiResponse<AdminSummaryResponse> summary(@RequestHeader(value = AdminAuthController.ADMIN_HEADER, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("오늘 현황을 조회했습니다.", query.summary());
    }

    @GetMapping("/users")
    public ApiResponse<List<AdminUserResponse>> users(@RequestHeader(value = AdminAuthController.ADMIN_HEADER, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("회원 목록을 조회했습니다.", query.users());
    }

    @GetMapping("/reservations")
    public ApiResponse<List<AdminReservationResponse>> reservations(@RequestHeader(value = AdminAuthController.ADMIN_HEADER, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("오늘 예약을 조회했습니다.", query.todayReservations());
    }

    @GetMapping("/waiting-list")
    public ApiResponse<List<AdminWaitingResponse>> waitings(@RequestHeader(value = AdminAuthController.ADMIN_HEADER, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("오늘 대기를 조회했습니다.", query.todayWaitings());
    }

    @GetMapping("/no-shows")
    public ApiResponse<List<AdminReservationResponse>> noShows(@RequestHeader(value = AdminAuthController.ADMIN_HEADER, required = false) String admin) {
        requireAdmin(admin);
        return ApiResponse.ok("미방문 기록을 조회했습니다.", query.noShows());
    }

    @PostMapping("/reservations/{reservationId}/cancel")
    public ApiResponse<ReservationResponse> cancel(@RequestHeader(value = AdminAuthController.ADMIN_HEADER, required = false) String admin,
                                                   @PathVariable("reservationId") Integer reservationId) {
        requireAdmin(admin);
        return ApiResponse.ok("관리자가 예약을 취소했습니다.", reservations.cancelByAdmin(reservationId));
    }

    private static void requireAdmin(String admin) {
        if (admin == null || admin.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "ADMIN_LOGIN_REQUIRED", "관리자 로그인이 필요합니다.");
        }
    }
}
