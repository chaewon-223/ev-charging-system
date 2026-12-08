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
    private final com.evcharging.reservation.service.ReservationService reservations;

    public InternalReservationController(VisitService visits,
                                         com.evcharging.reservation.service.ReservationService reservations) {
        this.visits = visits;
        this.reservations = reservations;
    }

    /** 충전 중 연장 (충전 서비스가 부른다) */
    @PostMapping("/{reservationId}/extend")
    public ApiResponse<ReservationResponse> extend(@PathVariable("reservationId") Integer reservationId,
                                                   @RequestBody StatusChangeRequest request) {
        return ApiResponse.ok("예약을 연장했습니다.", reservations.extend(reservationId, request.userId()));
    }

    /** 충전기 점검: 남은 예약을 다른 충전기로 옮기거나 취소한다 (충전 서비스가 부른다) */
    @PostMapping("/chargers/{chargerId}/maintenance")
    public ApiResponse<com.evcharging.reservation.dto.MaintenanceResultResponse> maintenance(
            @PathVariable("chargerId") Integer chargerId) {
        return ApiResponse.ok("점검 충전기의 예약을 처리했습니다.", reservations.handleMaintenance(chargerId));
    }

    /** 이 충전기를 from~(from+within_seconds) 사이에 시작하는 다음 예약 (없으면 data가 null) */
    @GetMapping("/upcoming")
    public ApiResponse<ReservationResponse> upcoming(@RequestParam("charger_id") Integer chargerId,
                                                     @RequestParam("from") java.time.OffsetDateTime from,
                                                     @RequestParam("within_seconds") long withinSeconds) {
        return ApiResponse.ok("다음 예약을 조회했습니다.", reservations.upcoming(chargerId, from.toInstant(),
                from.toInstant().plusSeconds(withinSeconds)).orElse(null));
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
