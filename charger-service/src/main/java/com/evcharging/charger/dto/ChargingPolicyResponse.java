package com.evcharging.charger.dto;

/** 이용 안내(FAQ)에 보여 줄 충전 규칙. 값은 모두 환경변수에서 온다. */
public record ChargingPolicyResponse(
        int fastPricePerKwh,
        int slowPricePerKwh,
        int batteryKwh,
        long fastFullChargeSeconds,
        long slowFullChargeSeconds,
        long moveGraceSeconds,
        long nextMoveGraceSeconds) {
}
