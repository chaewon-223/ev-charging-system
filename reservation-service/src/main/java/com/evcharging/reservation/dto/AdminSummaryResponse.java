package com.evcharging.reservation.dto;

public record AdminSummaryResponse(
        long todayReservations,
        long activeWaitings,
        long todayNoShows,
        long checkedIn) {
}
