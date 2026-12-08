package com.evcharging.charger.controller;

import com.evcharging.charger.dto.ApiResponse;
import com.evcharging.charger.dto.ChargingPolicyResponse;
import com.evcharging.charger.service.Pricing;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** 충전 규칙 조회 (로그인 없이 사용). 손님 화면의 이용 안내가 쓴다. */
@RestController
public class ChargingPolicyController {
    private final Pricing pricing;
    private final long moveGraceSeconds;
    private final long nextMoveGraceSeconds;

    public ChargingPolicyController(Pricing pricing,
                                    @Value("${app.move-grace-seconds}") long moveGraceSeconds,
                                    @Value("${app.next-move-grace-seconds}") long nextMoveGraceSeconds) {
        this.pricing = pricing;
        this.moveGraceSeconds = moveGraceSeconds;
        this.nextMoveGraceSeconds = nextMoveGraceSeconds;
    }

    @GetMapping("/api/chargers/policy")
    public ApiResponse<ChargingPolicyResponse> policy() {
        return ApiResponse.ok("충전 규칙을 조회했습니다.", new ChargingPolicyResponse(
                pricing.fastPerKwh(), pricing.slowPerKwh(), pricing.batteryKwh(),
                pricing.fastFullChargeSeconds(), pricing.slowFullChargeSeconds(),
                moveGraceSeconds, nextMoveGraceSeconds));
    }
}
