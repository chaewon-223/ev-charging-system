package com.evcharging.reservation.dto;

public record QuotaResponse(
        Integer userId,
        int maxDailyReservations,
        int dailyReservationCount,
        int remainingReservations,
        int maxDailyMinutes,
        long usedMinutes,
        long remainingMinutes) {
}
