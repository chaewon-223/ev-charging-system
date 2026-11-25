package com.evcharging.reservation.dto;

import java.time.OffsetDateTime;

/** slot_status: AVAILABLE(예약 가능) / RESERVED(다른 사람 예약) / MINE(내 예약) */
public record SlotResponse(
        OffsetDateTime startTime,
        OffsetDateTime endTime,
        String slotStatus,
        long waitingCount,
        boolean isWaiting) {
}
