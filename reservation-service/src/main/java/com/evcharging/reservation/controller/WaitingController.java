package com.evcharging.reservation.controller;

import com.evcharging.reservation.dto.*;
import com.evcharging.reservation.service.WaitingService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/reservations/waiting-list")
public class WaitingController {
    private final WaitingService service;

    public WaitingController(WaitingService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<WaitingResponse>> list(@RequestHeader(AuthController.USER_HEADER) Integer userId) {
        return ApiResponse.ok("대기 내역을 조회했습니다.", service.getUserWaitings(userId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<WaitingResponse> register(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                                 @RequestBody ReservationRequest request) {
        return ApiResponse.ok("대기 신청이 완료되었습니다.",
                service.register(new ReservationRequest(userId, request.chargerId(), request.startTime())));
    }

    @PostMapping("/{waitingId}/cancel")
    public ApiResponse<WaitingResponse> cancel(@RequestHeader(AuthController.USER_HEADER) Integer userId,
                                               @PathVariable("waitingId") Integer waitingId) {
        return ApiResponse.ok("대기 신청을 취소했습니다.", service.cancel(waitingId, userId));
    }
}
