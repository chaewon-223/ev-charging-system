package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.service.ReservationService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reservations")
public class ReservationController {
    private final ReservationService service;

    public ReservationController(ReservationService service) {
        this.service = service;
    }

    @GetMapping("/users")
    public ApiResponse<List<UserResponse>> users() {
        return ApiResponse.ok("사용자 목록을 조회했습니다.", service.getUsers());
    }

    @GetMapping("/quota")
    public ApiResponse<QuotaResponse> quota(@RequestParam("user_id") Integer userId) {
        return ApiResponse.ok("남은 예약 횟수를 조회했습니다.", service.getQuota(userId));
    }

    @GetMapping("/availability")
    public ApiResponse<List<SlotResponse>> availability(@RequestParam("charger_id") Integer chargerId,
                                                        @RequestParam("user_id") Integer userId) {
        return ApiResponse.ok("오늘 예약 가능 시간을 조회했습니다.", service.getAvailability(chargerId, userId));
    }

    @GetMapping
    public ApiResponse<List<ReservationResponse>> list(@RequestParam("user_id") Integer userId) {
        return ApiResponse.ok("예약 내역을 조회했습니다.", service.getUserReservations(userId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ReservationResponse> create(@RequestBody ReservationRequest request) {
        return ApiResponse.ok("예약이 완료되었습니다.", service.create(request));
    }

    @PostMapping("/{reservationId}/cancel")
    public ApiResponse<ReservationResponse> cancel(@PathVariable("reservationId") Integer reservationId,
                                                   @RequestBody CancelRequest request) {
        return ApiResponse.ok("예약을 취소했습니다.", service.cancel(reservationId, request.userId()));
    }
}
