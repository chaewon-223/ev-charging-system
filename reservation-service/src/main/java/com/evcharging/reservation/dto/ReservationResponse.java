package com.evcharging.reservation.dto;

import com.evcharging.reservation.domain.Reservation;
import com.evcharging.reservation.domain.ReservationStatus;
import com.evcharging.reservation.service.SlotPolicy;
import java.time.OffsetDateTime;

public record ReservationResponse(
        Integer reservationId,
        Integer userId,
        Integer chargerId,
        OffsetDateTime startTime,
        OffsetDateTime endTime,
        ReservationStatus reservationStatus) {

    public static ReservationResponse of(Reservation r) {
        return new ReservationResponse(r.getReservationId(), r.getUserId(), r.getChargerId(),
                SlotPolicy.kst(r.getStartTime()), SlotPolicy.kst(r.getEndTime()), r.getReservationStatus());
    }
}
