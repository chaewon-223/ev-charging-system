package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.ReservationStatus;
import java.time.OffsetDateTime;

public record AdminReservationResponse(
        Integer reservationId,
        Integer userId,
        String username,
        String userName,
        Integer chargerId,
        OffsetDateTime startTime,
        OffsetDateTime endTime,
        ReservationStatus reservationStatus,
        OffsetDateTime checkedInAt) {
}
