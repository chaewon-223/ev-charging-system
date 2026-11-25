package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.Waiting;
import com.evcharging.reservation.domain.WaitingStatus;
import com.evcharging.reservation.service.SlotPolicy;
import java.time.OffsetDateTime;

/** waiting_position 은 대기 중일 때만 값이 있다. */
public record WaitingResponse(
        Integer waitingId,
        Integer userId,
        Integer chargerId,
        OffsetDateTime startTime,
        OffsetDateTime endTime,
        WaitingStatus waitingStatus,
        Integer waitingPosition,
        Integer assignedReservationId) {

    public static WaitingResponse of(Waiting w, Integer position) {
        return new WaitingResponse(w.getWaitingId(), w.getUserId(), w.getChargerId(),
                SlotPolicy.kst(w.getStartTime()), SlotPolicy.kst(w.getEndTime()),
                w.getWaitingStatus(), position, w.getAssignedReservationId());
    }
}
