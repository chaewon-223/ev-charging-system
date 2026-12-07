package com.evcharging.reservation.dto;

/** 오늘 남은 횟수와 종류별 남은 이용 시간(분) */
public record QuotaResponse(
        Integer userId,
        int maxDailyReservations,
        int dailyReservationCount,
        int remainingReservations,
        long remainingFastMinutes,
        long remainingSlowMinutes,
        long usedFastMinutes,
        long usedSlowMinutes) {
}
