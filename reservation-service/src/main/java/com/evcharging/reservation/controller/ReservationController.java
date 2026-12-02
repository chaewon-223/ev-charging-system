package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.service.ReservationService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 사용자는 nginx가 로그인 확인 후 넣어 주는 X-User-Id 로만 정한다. */
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {
    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    @GetMapping("/quota")
    public ApiResponse<QuotaResponse> quota(@RequestHeader(AuthController.USER_HEADER) Integer userId) {
        return ApiResponse.ok("남은 예약 횟수를 조회했습니다.", service.getQuota(userId));
    }

    @GetMapping("/availability")
    public ApiResponse<List<SlotResponse>> availability(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                                        @RequestParam("charger_id") Integer chargerId) {
        return ApiResponse.ok("오늘 예약 가능 시간을 조회했습니다.", service.getAvailability(chargerId, userId));
    }

    @GetMapping
    public ApiResponse<List<ReservationResponse>> list(@RequestHeader(AuthController.USER_HEADER) Integer userId) {
        return ApiResponse.ok("예약 내역을 조회했습니다.", service.getUserReservations(userId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReservationResponse> create(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                                   @RequestBody ReservationRequest request) {
        return ApiResponse.ok("예약이 완료되었습니다.",
                service.create(new ReservationRequest(userId, request.chargerId(), request.startTime())));
    }

    @PostMapping("/{reservationId}/cancel")
    public ApiResponse<ReservationResponse> cancel(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                                   @PathVariable("reservationId") Integer reservationId) {
        return ApiResponse.ok("예약을 취소했습니다.", service.cancel(reservationId, userId));
    }
}
