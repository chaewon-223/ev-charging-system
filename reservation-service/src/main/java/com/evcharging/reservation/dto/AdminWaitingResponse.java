package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.WaitingStatus;
import java.time.OffsetDateTime;

public record AdminWaitingResponse(
        Integer waitingId,
        Integer userId,
        String userName,
        Integer chargerId,
        OffsetDateTime startTime,
        WaitingStatus waitingStatus,
        Integer waitingPosition,
        Integer assignedReservationId) {
}
