package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.ApiResponse;
import com.evcharging.reservation.dto.ReservationResponse;
import com.evcharging.reservation.dto.StatusChangeRequest;
import com.evcharging.reservation.service.VisitService;
import org.springframework.web.bind.annotation.*;

/** 서비스끼리만 호출한다 (charger-service). 손님·관리자 nginx에는 연결하지 않는다. */
@RestController
@RequestMapping("/internal/reservations")
public class InternalReservationController {
    private final VisitService visits;

    public InternalReservationController(VisitService visits) {
        this.visits = visits;
    }

    @GetMapping("/{reservationId}")
    public ApiResponse<ReservationResponse> get(@PathVariable("reservationId") Integer reservationId) {
        return ApiResponse.ok("예약을 조회했습니다.", visits.get(reservationId));
    }

    @PostMapping("/{reservationId}/start-charging")
    public ApiResponse<ReservationResponse> startCharging(@PathVariable("reservationId") Integer reservationId,
                                                          @RequestBody StatusChangeRequest request) {
        return ApiResponse.ok("충전 중으로 변경했습니다.", visits.startCharging(reservationId, request.userId()));
    }

    @PostMapping("/{reservationId}/cancel-charging")
    public ApiResponse<ReservationResponse> cancelCharging(@PathVariable("reservationId") Integer reservationId) {
        return ApiResponse.ok("방문 확인 상태로 되돌렸습니다.", visits.cancelCharging(reservationId));
    }

    @PostMapping("/{reservationId}/finish")
    public ApiResponse<ReservationResponse> finish(@PathVariable("reservationId") Integer reservationId) {
        return ApiResponse.ok("이용 완료로 변경했습니다.", visits.finish(reservationId));
    }
}
