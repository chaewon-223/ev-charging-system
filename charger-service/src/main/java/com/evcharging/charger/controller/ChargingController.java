package com.evcharging.charger.controller;

import com.evcharging.charger.dto.ApiResponse;
import com.evcharging.charger.dto.ChargingSessionResponse;
import com.evcharging.charger.dto.StartChargingRequest;
import com.evcharging.charger.service.ChargingService;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 사용자는 nginx가 로그인 확인 후 넣어 주는 X-User-Id 로만 정한다. */
@RestController
@RequestMapping("/api/charging-sessions")
public class ChargingController {
    private static final String USER = "X-User-Id";
    private final ChargingService service;

    public ChargingController(ChargingService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<ChargingSessionResponse> start(@RequestHeader(USER) Integer userId,
                                                      @RequestBody StartChargingRequest request) {
        return ApiResponse.ok("충전을 시작했습니다.", service.start(userId, request));
    }

    @GetMapping("/current")
    public ApiResponse<ChargingSessionResponse> current(@RequestHeader(USER) Integer userId) {
        return ApiResponse.ok("현재 충전을 조회했습니다.", service.current(userId));
    }

    @GetMapping
    public ApiResponse<List<ChargingSessionResponse>> history(@RequestHeader(USER) Integer userId) {
        return ApiResponse.ok("충전 기록을 조회했습니다.", service.history(userId));
    }

    @PostMapping("/{sessionId}/stop")
    public ApiResponse<ChargingSessionResponse> stop(@RequestHeader(USER) Integer userId,
                                                     @PathVariable("sessionId") Integer sessionId) {
        return ApiResponse.ok("충전을 종료했습니다. 차량을 이동해 주세요.", service.stop(userId, sessionId));
    }

    @PostMapping("/{sessionId}/extend")
    public ApiResponse<ChargingSessionResponse> extend(@RequestHeader(USER) Integer userId,
                                                       @PathVariable("sessionId") Integer sessionId) {
        return ApiResponse.ok("다음 칸까지 연장했어요.", service.extend(userId, sessionId));
    }

    @PostMapping("/{sessionId}/move")
    public ApiResponse<ChargingSessionResponse> move(@RequestHeader(USER) Integer userId,
                                                     @PathVariable("sessionId") Integer sessionId) {
        return ApiResponse.ok("차량 이동을 확인했습니다. 이용해 주셔서 감사합니다.", service.move(userId, sessionId));
    }
}
